package leads.ruleengine.decision.service;

import com.leads.model.ActionType;
import com.leads.model.ApprovalStatus;
import jakarta.transaction.Transactional;
import leads.ruleengine.decision.approval.ApprovalSubmission;
import leads.ruleengine.decision.approval.DecisionChangeApprovalSubmitter;
import leads.ruleengine.decision.dto.FlowDefinitionRequest;
import leads.ruleengine.decision.dto.FlowView;
import leads.ruleengine.decision.dto.GroupView;
import leads.ruleengine.decision.dto.ResultView;
import leads.ruleengine.decision.exception.FlowNotConfiguredException;
import leads.ruleengine.decision.exception.GroupInUseException;
import leads.ruleengine.decision.lookup.DecisionLookupRegistry;
import leads.ruleengine.decision.model.DecisionDefinition;
import leads.ruleengine.decision.model.DecisionFlow;
import leads.ruleengine.decision.model.DecisionFlowResult;
import leads.ruleengine.decision.model.DecisionGroup;
import leads.ruleengine.decision.repository.DecisionDefinitionRepository;
import leads.ruleengine.decision.repository.DecisionFieldCatalogRepository;
import leads.ruleengine.decision.repository.DecisionFlowLookupRepository;
import leads.ruleengine.decision.repository.DecisionFlowProvidedRepository;
import leads.ruleengine.decision.repository.DecisionFlowRepository;
import leads.ruleengine.decision.repository.DecisionFlowResultRepository;
import leads.ruleengine.decision.repository.DecisionGroupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * CRUD for routing: the flow master ({@code DECISION_FLOW}) and its agenda groups ({@code DECISION_GROUP}).
 *
 * <p><b>Two independent operations</b> on a flow or a group (and on a rule, in {@link DecisionRuleAdminService}):
 * <ul>
 *   <li><b>delete</b> - permanently removes the row (force cascades to children);</li>
 *   <li><b>activate/deactivate</b> - flips the {@code active} flag only. An inactive flow or group
 *       is skipped at runtime (its rules are not evaluated), but the row and its rules stay.</li>
 * </ul>
 *
 * Every write reloads {@link DecisionEngineFlowResolver} (and the rule base when rules are removed) so
 * changes take effect immediately - no restart.</p>
 *
 * <p><b>Approval:</b> when {@code decision-engine.approval.enabled=true} group create, rename,
 * activate/deactivate and delete go through the {@code submit*} methods (maker-checker via
 * changeboard). Flows and group reorder are never gated.</p>
 *
 * @author K M Farhat Snigdah
 */
@Service
public class DecisionFlowAdminService {

    private static final Logger log = LoggerFactory.getLogger(DecisionFlowAdminService.class);

    private final DecisionFlowRepository flowRepository;
    private final DecisionGroupRepository groupRepository;
    private final DecisionDefinitionRepository ruleRepository;
    private final DecisionFieldCatalogRepository catalogRepository;
    private final DecisionEngineFlowResolver flowResolver;
    private final DecisionBaseProvider ruleBaseProvider;
    private final DecisionDrlGenerator drlGenerator;
    private final DecisionFlowLookupRepository lookupRepository;
    private final DecisionFlowProvidedRepository providedRepository;
    private final DecisionFlowResultRepository resultRepository;
    private final DecisionLookupRegistry lookupRegistry;
    private final DecisionBuilderDrlUpgrader builderDrlUpgrader;
    private final DecisionRequiredDataResolver requiredDataResolver;
    private final ObjectProvider<DecisionChangeApprovalSubmitter> approvals;

    public DecisionFlowAdminService(DecisionFlowRepository flowRepository,
                            DecisionGroupRepository groupRepository,
                            DecisionDefinitionRepository ruleRepository,
                            DecisionFieldCatalogRepository catalogRepository,
                            DecisionEngineFlowResolver flowResolver,
                            DecisionBaseProvider ruleBaseProvider,
                            DecisionDrlGenerator drlGenerator,
                            DecisionFlowLookupRepository lookupRepository,
                            DecisionFlowProvidedRepository providedRepository,
                            DecisionFlowResultRepository resultRepository,
                            DecisionLookupRegistry lookupRegistry,
                            DecisionBuilderDrlUpgrader builderDrlUpgrader,
                            DecisionRequiredDataResolver requiredDataResolver,
                            ObjectProvider<DecisionChangeApprovalSubmitter> approvals) {
        this.flowRepository = flowRepository;
        this.groupRepository = groupRepository;
        this.ruleRepository = ruleRepository;
        this.catalogRepository = catalogRepository;
        this.flowResolver = flowResolver;
        this.ruleBaseProvider = ruleBaseProvider;
        this.drlGenerator = drlGenerator;
        this.lookupRepository = lookupRepository;
        this.providedRepository = providedRepository;
        this.resultRepository = resultRepository;
        this.lookupRegistry = lookupRegistry;
        this.builderDrlUpgrader = builderDrlUpgrader;
        this.requiredDataResolver = requiredDataResolver;
        this.approvals = approvals;
    }

    /** True when group writes go through maker-checker approval ({@code decision-engine.approval.enabled}). */
    public boolean approvalEnabled() {
        return approvals.getIfAvailable() != null;
    }

    // ---- Flows ---------------------------------------------------------------------------

    /** Every flow with the groups it runs (shared groups first, then its own, in order). */
    public List<FlowView> listFlows() {
        List<GroupView> shared = groupRepository.findByFlowIsNullOrderByOrderNoAsc().stream()
                .map(DecisionFlowAdminService::toView).toList();
        List<FlowView> out = new ArrayList<>();
        for (DecisionFlow f : flowRepository.findAll()) {
            List<GroupView> groups = new ArrayList<>(shared);
            groupRepository.findByFlow_IdOrderByOrderNoAsc(f.getId())
                    .forEach(g -> groups.add(toView(g)));
            out.add(toView(f, groups));
        }
        return out;
    }

    /** Create or update a flow master row. Any {@code groups} listed are ensured to exist (append-only). */
    @Transactional
    public FlowView upsertFlow(FlowDefinitionRequest req) {
        DecisionFlow flow = flowRepository.findByFlowCode(req.flowCode()).orElseGet(DecisionFlow::new);
        boolean isNew = flow.getId() == null;
        flow.setFlowCode(req.flowCode());
        flow.setRequestClass(blankToNull(req.requestClass()));
        flow.setFactType(req.factType());
        flow.setLabel(req.label());
        if (isNew) {
            flow.setActive(true);   // new flows start active; an existing flow keeps its flag
        }
        DecisionFlow saved = flowRepository.save(flow);

        if (req.groups() != null) {
            int next = nextOrder(saved.getId());
            for (String code : req.groups()) {
                if (code == null || code.isBlank()) {
                    continue;
                }
                if (groupRepository.findByFlow_IdAndGroupCode(saved.getId(), code).isEmpty()) {
                    DecisionGroup g = new DecisionGroup();
                    g.setFlow(saved);
                    g.setGroupCode(code);
                    g.setOrderNo(next++);
                    g.setActive(true);
                    groupRepository.save(g);
                }
            }
        }
        lookupRegistry.reload();        // REQUEST_CLASS may have changed: argument plans depend on it
        flowResolver.reload();
        log.info("Flow '{}' upserted; lookups and routing reloaded.", saved.getFlowCode());
        return toView(saved, groupsOfFlow(saved.getFlowCode()));
    }

    /** Activate or deactivate a flow. An inactive flow runs no rules when its request hits. */
    @Transactional
    public FlowView setFlowActive(String flowCode, boolean active) {
        DecisionFlow flow = requireFlow(flowCode);
        flow.setActive(active);
        DecisionFlow saved = flowRepository.save(flow);
        flowResolver.reload();
        log.info("Flow '{}' set active={}; routing reloaded.", flowCode, active);
        return toView(saved, groupsOfFlow(flowCode));
    }

    /**
     * Permanently delete a flow. 409 if it still has groups, fields, lookup, provided or result rows, unless
     * {@code force}.
     */
    @Transactional
    public void deleteFlow(String flowCode, boolean force) {
        DecisionFlow flow = requireFlow(flowCode);
        List<DecisionGroup> groups = groupRepository.findByFlow_IdOrderByOrderNoAsc(flow.getId());
        long fields = catalogRepository.countByFlow_Id(flow.getId());
        long lookups = lookupRepository.countByFlow_Id(flow.getId());
        long provided = providedRepository.countByFlow_Id(flow.getId());
        long results = resultRepository.countByFlow_Id(flow.getId());
        if ((!groups.isEmpty() || fields > 0 || lookups > 0 || provided > 0 || results > 0) && !force) {
            throw new GroupInUseException("Flow '" + flowCode + "' still has " + groups.size() + " group(s), "
                    + fields + " field(s), " + lookups + " lookup row(s), " + provided
                    + " provided row(s) and " + results
                    + " result key(s). Delete them first, or call again with ?force=true.");
        }
        boolean removedRules = false;
        for (DecisionGroup g : groups) {
            if (ruleRepository.countByGroup_Id(g.getId()) > 0) {
                ruleRepository.deleteByGroup_Id(g.getId());
                removedRules = true;
            }
            groupRepository.delete(g);
        }
        if (fields > 0) {
            catalogRepository.deleteByFlow_Id(flow.getId());
        }
        if (lookups > 0) {
            lookupRepository.deleteByFlow_Id(flow.getId());
        }
        if (provided > 0) {
            providedRepository.deleteByFlow_Id(flow.getId());
        }
        if (results > 0) {
            resultRepository.deleteByFlow_Id(flow.getId());
        }
        flowRepository.delete(flow);
        lookupRegistry.reload();
        flowResolver.reload();
        if (removedRules) {
            ruleBaseProvider.reload();
        }
        log.info("Flow '{}' deleted (force={}, {} group(s)); reloaded.", flowCode, force, groups.size());
    }

    /**
     * The result keys a flow declares ({@code DECISION_FLOW_RESULT}), in id order, each with the ACTIVE rule that
     * computes it (4.5.0; {@code ruleId} null = no active rule - the key is free for a new rule, what the Decision
     * Builder offers) and, since 4.5.2, the switched-off rules of the key. Read-only: the rows are seeded by the
     * developer.
     */
    public List<ResultView> listResults(String flowCode) {
        DecisionFlow flow = requireFlow(flowCode);
        Map<Long, List<DecisionDefinition>> byKey = ruleRepository.findByResultIdIsNotNull().stream()
                .sorted(Comparator.comparing(DecisionDefinition::getId))
                .collect(Collectors.groupingBy(DecisionDefinition::getResultId));
        return resultRepository.findByFlow_IdOrderByIdAsc(flow.getId()).stream()
                .map(r -> {
                    Class<?> type = r.javaType();
                    List<DecisionDefinition> rules = byKey.getOrDefault(r.getId(), List.of());
                    DecisionDefinition active = rules.stream().filter(DecisionDefinition::isActive).findFirst().orElse(null);
                    List<ResultView.RuleRef> inactive = rules.stream().filter(d -> !d.isActive())
                            .map(d -> new ResultView.RuleRef(d.getId(), d.getRuleName())).toList();
                    return new ResultView(r.getId(), flow.getFlowCode(), r.getResultKey(), r.getDataType(),
                            type == null ? null : type.getName(),
                            active == null ? null : active.getId(), active == null ? null : active.getRuleName(),
                            inactive);
                })
                .toList();
    }

    /**
     * Full refresh after direct database changes: lookup registry, builder DRL (regenerated against the
     * registry, saved only when changed), routing and the rule base, in that order.
     */
    @Transactional
    public void reloadAll() {
        lookupRegistry.reload();
        builderDrlUpgrader.regenerateAll();
        requiredDataResolver.reload();
        flowResolver.reload();
        ruleBaseProvider.reload();
        log.info("Lookups, builder DRL, routing and rule base reloaded.");
    }

    // ---- Groups --------------------------------------------------------------------------

    /** Groups a flow runs: shared groups first, then the flow's own, in order (active and inactive). */
    public List<GroupView> groupsOfFlow(String flowCode) {
        DecisionFlow flow = requireFlow(flowCode);
        List<GroupView> out = new ArrayList<>();
        groupRepository.findByFlowIsNullOrderByOrderNoAsc().forEach(g -> out.add(toView(g)));
        groupRepository.findByFlow_IdOrderByOrderNoAsc(flow.getId()).forEach(g -> out.add(toView(g)));
        return out;
    }

    /** Add a group to a flow. Appends after existing groups when {@code orderNo} is omitted. */
    @Transactional
    public GroupView addGroup(String flowCode, String groupCode, Integer orderNo) {
        DecisionFlow flow = requireFlow(flowCode);
        if (groupRepository.findByFlow_IdAndGroupCode(flow.getId(), groupCode).isPresent()) {
            throw new IllegalArgumentException("Flow '" + flowCode + "' already has a group '" + groupCode + "'.");
        }
        DecisionGroup g = new DecisionGroup();
        g.setFlow(flow);
        g.setGroupCode(groupCode);
        g.setOrderNo(orderNo != null ? orderNo : nextOrder(flow.getId()));
        g.setActive(true);
        DecisionGroup saved = groupRepository.save(g);
        flowResolver.reload();
        log.info("Group '{}' added to flow '{}'; routing reloaded.", groupCode, flowCode);
        return toView(saved);
    }

    /** Add a SHARED group (flow_id NULL, e.g. COMMON) that every flow runs first. */
    @Transactional
    public GroupView addSharedGroup(String groupCode, Integer orderNo) {
        if (groupRepository.findByFlowIsNullAndGroupCode(groupCode).isPresent()) {
            throw new IllegalArgumentException("A shared group '" + groupCode + "' already exists.");
        }
        DecisionGroup g = new DecisionGroup();
        g.setFlow(null);
        g.setGroupCode(groupCode);
        g.setOrderNo(orderNo != null ? orderNo : 1);
        g.setActive(true);
        DecisionGroup saved = groupRepository.save(g);
        flowResolver.reload();
        log.info("Shared group '{}' added; routing reloaded.", groupCode);
        return toView(saved);
    }

    /** Activate or deactivate a group. An inactive group is skipped; its rules are not evaluated. */
    @Transactional
    public GroupView setGroupActive(Long groupId, boolean active) {
        DecisionGroup g = groupRepository.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("No group with id " + groupId + "."));
        g.setActive(active);
        DecisionGroup saved = groupRepository.save(g);
        flowResolver.reload();
        log.info("Group {} ('{}') set active={}; routing reloaded.", groupId, g.getGroupCode(), active);
        return toView(saved);
    }

    /** Rewrite the firing order of a flow's own groups from the given id order. */
    @Transactional
    public void reorder(String flowCode, List<Long> groupIds) {
        DecisionFlow flow = requireFlow(flowCode);
        int order = groupRepository.findByFlowIsNullOrderByOrderNoAsc().size() + 1;
        for (Long id : groupIds) {
            DecisionGroup g = groupRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("No group with id " + id + "."));
            if (g.getFlow() == null || !g.getFlow().getId().equals(flow.getId())) {
                throw new IllegalArgumentException("Group " + id + " does not belong to flow '" + flowCode + "'.");
            }
            g.setOrderNo(order++);
            groupRepository.save(g);
        }
        flowResolver.reload();
        log.info("Flow '{}' groups reordered; routing reloaded.", flowCode);
    }

    /** Permanently delete a group. 409 if it still has rules, unless {@code force} - then its rules go too. */
    @Transactional
    public void deleteGroup(Long groupId, boolean force) {
        DecisionGroup g = groupRepository.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("No group with id " + groupId + "."));
        long rules = ruleRepository.countByGroup_Id(groupId);
        if (rules > 0 && !force) {
            throw new GroupInUseException("Group " + groupId + " ('" + g.getGroupCode() + "') has " + rules
                    + " rule(s). Delete them first, or call again with ?force=true.");
        }
        boolean hadRules = rules > 0;
        if (hadRules) {
            ruleRepository.deleteByGroup_Id(groupId);
        }
        groupRepository.delete(g);
        flowResolver.reload();
        if (hadRules) {
            ruleBaseProvider.reload();
        }
        log.info("Group {} ('{}') deleted (force={}, {} rule(s) removed); reloaded.",
                groupId, g.getGroupCode(), force, rules);
    }

    /**
     * Rename a group (its {@code groupCode} = the Drools agenda-group). The group's BUILDER rules are
     * regenerated under the new name; hand-written DRL rules are left exactly as they are (their
     * DRL still names the old agenda-group - edit them separately if they should follow).
     */
    @Transactional
    public GroupView renameGroup(Long groupId, String newCode) {
        DecisionGroup g = requireGroup(groupId);
        List<DecisionDefinition> regenerated = prepareRename(g, newCode);
        g.setGroupCode(newCode.trim());
        DecisionGroup saved = groupRepository.save(g);
        for (DecisionDefinition candidate : regenerated) {
            DecisionDefinition rule = ruleRepository.findById(candidate.getId()).orElseThrow();
            rule.setDrlText(candidate.getDrlText());
            rule.setVersion(candidate.getVersion());
            rule.setUpdatedAt(candidate.getUpdatedAt());
            ruleRepository.save(rule);
        }
        flowResolver.reload();
        ruleBaseProvider.reload();
        log.info("Group {} renamed to '{}' ({} builder rule(s) regenerated); reloaded.",
                groupId, saved.getGroupCode(), regenerated.size());
        return toView(saved);
    }

    // ---- approval (decision-engine.approval.enabled=true) ------------------------------------

    /** Approval version of {@link #addGroup}. */
    @Transactional
    public ApprovalSubmission submitAddGroup(String flowCode, String groupCode, Integer orderNo) {
        DecisionChangeApprovalSubmitter submitter = submitter();
        DecisionFlow flow = requireFlow(flowCode);
        if (groupRepository.findByFlow_IdAndGroupCode(flow.getId(), groupCode).isPresent()) {
            throw new IllegalArgumentException("Flow '" + flowCode + "' already has a group '" + groupCode + "'.");
        }
        DecisionGroup g = new DecisionGroup();
        g.setFlow(flow);
        g.setGroupCode(groupCode);
        g.setOrderNo(orderNo != null ? orderNo : nextOrder(flow.getId()));
        g.setActive(true);
        return submitter.submit(g, ActionType.CREATE, "GROUP", null,
                "Create group '" + groupCode + "' in flow " + flowCode);
    }

    /** Approval version of {@link #addSharedGroup}. */
    @Transactional
    public ApprovalSubmission submitAddSharedGroup(String groupCode, Integer orderNo) {
        DecisionChangeApprovalSubmitter submitter = submitter();
        if (groupRepository.findByFlowIsNullAndGroupCode(groupCode).isPresent()) {
            throw new IllegalArgumentException("A shared group '" + groupCode + "' already exists.");
        }
        DecisionGroup g = new DecisionGroup();
        g.setFlow(null);
        g.setGroupCode(groupCode);
        g.setOrderNo(orderNo != null ? orderNo : 1);
        g.setActive(true);
        return submitter.submit(g, ActionType.CREATE, "GROUP", null, "Create shared group '" + groupCode + "'");
    }

    /**
     * Approval version of {@link #renameGroup}: the group and its regenerated builder rules are
     * submitted as ONE approval set, so the rename and the new DRL are approved (or not) together.
     */
    @Transactional
    public ApprovalSubmission submitRenameGroup(Long groupId, String newCode) {
        DecisionChangeApprovalSubmitter submitter = submitter();
        DecisionGroup g = requireGroup(groupId);
        assertGroupNotPending(submitter, g);
        List<DecisionDefinition> regenerated = prepareRename(g, newCode);

        DecisionGroup candidate = copyOf(g);
        candidate.setGroupCode(newCode.trim());
        for (DecisionDefinition child : regenerated) {
            child.setGroup(candidate);
            child.setActionType(ActionType.UPDATE);
            child.setApproveFlag(ApprovalStatus.PENDING);
            child.setRecordUserId(submitter.currentUser());
            child.setRecordDt(LocalDateTime.now());
        }
        candidate.setRules(new ArrayList<>(regenerated));
        return submitter.submit(candidate, ActionType.UPDATE, "GROUP", groupId,
                "Rename group '" + g.getGroupCode() + "' to '" + candidate.getGroupCode() + "' ("
                        + regenerated.size() + " builder rule(s) regenerated)");
    }

    /** Approval version of {@link #setGroupActive}. */
    @Transactional
    public ApprovalSubmission submitSetGroupActive(Long groupId, boolean active) {
        DecisionChangeApprovalSubmitter submitter = submitter();
        DecisionGroup g = requireGroup(groupId);
        if (g.isActive() == active) {
            throw new IllegalArgumentException("Group " + groupId + " is already " + (active ? "active" : "inactive") + ".");
        }
        assertGroupNotPending(submitter, g);
        DecisionGroup candidate = copyOf(g);
        candidate.setActive(active);
        return submitter.submit(candidate, ActionType.UPDATE, "GROUP", groupId,
                (active ? "Activate" : "Deactivate") + " group '" + g.getGroupCode() + "'");
    }

    /** Approval version of {@link #deleteGroup}. With {@code force} the group's rules are deleted with it. */
    @Transactional
    public ApprovalSubmission submitDeleteGroup(Long groupId, boolean force) {
        DecisionChangeApprovalSubmitter submitter = submitter();
        DecisionGroup g = requireGroup(groupId);
        long rules = ruleRepository.countByGroup_Id(groupId);
        if (rules > 0 && !force) {
            throw new GroupInUseException("Group " + groupId + " ('" + g.getGroupCode() + "') has " + rules
                    + " rule(s). Delete them first, or call again with ?force=true.");
        }
        assertGroupNotPending(submitter, g);
        // changeboard loads the group's rules from the DB and deletes them with it on approval
        return submitter.submit(copyOf(g), ActionType.DELETE, "GROUP", groupId,
                "Delete group '" + g.getGroupCode() + "'" + (rules > 0 ? " and its " + rules + " rule(s)" : ""));
    }

    // ---- helpers -------------------------------------------------------------------------

    private DecisionGroup requireGroup(Long groupId) {
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("No group with id " + groupId + "."));
    }

    private DecisionChangeApprovalSubmitter submitter() {
        DecisionChangeApprovalSubmitter submitter = approvals.getIfAvailable();
        if (submitter == null) {
            throw new IllegalStateException("Approval is not enabled (decision-engine.approval.enabled=false).");
        }
        return submitter;
    }

    /** A group change waits while the group or any of its rules already has a change pending. */
    private void assertGroupNotPending(DecisionChangeApprovalSubmitter submitter, DecisionGroup g) {
        submitter.assertNotPending(DecisionChangeApprovalSubmitter.GROUP_TABLE, List.of(g.getId()));
        submitter.assertNotPending(DecisionChangeApprovalSubmitter.RULE_TABLE,
                ruleRepository.findByGroup_IdOrderByRuleNameAsc(g.getId()).stream().map(DecisionDefinition::getId).toList());
    }

    /**
     * Validate a rename and return detached copies of the group's BUILDER rules with DRL regenerated
     * for the new agenda-group. The whole active set is compile-checked with those copies in place.
     */
    private List<DecisionDefinition> prepareRename(DecisionGroup g, String newCode) {
        if (newCode == null || newCode.isBlank()) {
            throw new IllegalArgumentException("The new group code must not be blank.");
        }
        String code = newCode.trim();
        if (code.equals(g.getGroupCode())) {
            throw new IllegalArgumentException("Group " + g.getId() + " is already named '" + code + "'.");
        }
        boolean taken = g.isShared()
                ? groupRepository.findByFlowIsNullAndGroupCode(code).isPresent()
                : groupRepository.findByFlow_IdAndGroupCode(g.getFlow().getId(), code).isPresent();
        if (taken) {
            throw new IllegalArgumentException("A group named '" + code + "' already exists"
                    + (g.isShared() ? " among the shared groups." : " in flow '" + g.getFlow().getFlowCode() + "'."));
        }

        List<DecisionDefinition> regenerated = new ArrayList<>();
        for (DecisionDefinition rule : ruleRepository.findByGroup_IdOrderByRuleNameAsc(g.getId())) {
            if (!DecisionDefinition.SOURCE_BUILDER.equals(rule.getSourceType()) || g.getFlow() == null) {
                continue;   // hand-written DRL is left untouched
            }
            DecisionDefinition copy = DecisionRuleAdminService.copyOf(rule);
            // only the agenda group changes: an older rule that breaks the 4.5.6 type rules keeps working (no check)
            copy.setDrlText(drlGenerator.fromJson(rule.getSourceJson(), g.getFlow().getId(), g.getFlow().getFlowCode(),
                    lookupRegistry.typesFor(g.getFlow().getId()), code, g.getFlow().getFlowCode() + "." + code, false));
            copy.setVersion(rule.getVersion() == null ? 1 : rule.getVersion() + 1);
            copy.setUpdatedAt(LocalDateTime.now());
            regenerated.add(copy);
        }

        Map<Long, DecisionDefinition> byId = regenerated.stream()
                .collect(Collectors.toMap(DecisionDefinition::getId, Function.identity()));
        List<DecisionDefinition> candidateSet = ruleRepository.findByActiveTrue().stream()
                .map(r -> byId.getOrDefault(r.getId(), r)).toList();
        ruleBaseProvider.validate(candidateSet);
        return regenerated;
    }

    /** A detached copy of a group (same id, flow, code, order, flag; no rules). Never dirties the managed row. */
    private static DecisionGroup copyOf(DecisionGroup g) {
        DecisionGroup c = new DecisionGroup();
        c.setId(g.getId());
        c.setFlow(g.getFlow());
        c.setGroupCode(g.getGroupCode());
        c.setOrderNo(g.getOrderNo());
        c.setActive(g.isActive());
        c.setRules(new ArrayList<>());
        return c;
    }

    private DecisionFlow requireFlow(String flowCode) {
        return flowRepository.findByFlowCode(flowCode)
                .orElseThrow(() -> new FlowNotConfiguredException("No flow with code '" + flowCode + "'."));
    }

    /** Next order_no for a flow's own groups: after shared groups and after existing own groups. */
    private int nextOrder(Long flowId) {
        int sharedCount = groupRepository.findByFlowIsNullOrderByOrderNoAsc().size();
        int ownMax = groupRepository.findByFlow_IdOrderByOrderNoAsc(flowId).stream()
                .mapToInt(DecisionGroup::getOrderNo).max().orElse(sharedCount);
        return Math.max(sharedCount, ownMax) + 1;
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    private static GroupView toView(DecisionGroup g) {
        return new GroupView(g.getId(), g.getGroupCode(), g.getOrderNo(), g.isShared(), g.isActive());
    }

    private static FlowView toView(DecisionFlow f, List<GroupView> groups) {
        return new FlowView(f.getId(), f.getFlowCode(), f.getRequestClass(), f.getFactType(),
                f.getLabel(), f.isActive(), groups);
    }
}
