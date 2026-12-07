package leads.ruleengine.decision.service;

import com.leads.model.ActionType;
import jakarta.transaction.Transactional;
import leads.ruleengine.decision.approval.ApprovalSubmission;
import leads.ruleengine.decision.approval.DecisionChangeApprovalSubmitter;
import leads.ruleengine.decision.dto.BuilderRuleSpec;
import leads.ruleengine.decision.dto.FieldRequest;
import leads.ruleengine.decision.dto.DecisionDefinitionRequest;
import leads.ruleengine.decision.dto.RulePreviewResponse;
import leads.ruleengine.decision.dto.RuleView;
import leads.ruleengine.decision.exception.ResultKeyInUseException;
import leads.ruleengine.decision.exception.RuleCompilationException;
import leads.ruleengine.decision.lookup.DecisionLookupRegistry;
import leads.ruleengine.decision.model.DecisionDefinition;
import leads.ruleengine.decision.model.DecisionFieldCatalog;
import leads.ruleengine.decision.model.DecisionFlow;
import leads.ruleengine.decision.model.DecisionFlowResult;
import leads.ruleengine.decision.model.DecisionGroup;
import leads.ruleengine.decision.repository.DecisionDefinitionRepository;
import leads.ruleengine.decision.repository.DecisionFieldCatalogRepository;
import leads.ruleengine.decision.repository.DecisionFlowRepository;
import leads.ruleengine.decision.repository.DecisionGroupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Manages stored rules ({@code DECISION_DEFINITION}): save/replace into a group, update by id,
 * deactivate, list, preview.
 *
 * <p><b>A rule lives in a group ROW.</b> A BUILDER rule's DRL is generated with context resolved
 * from that group: the key types from the lookup registry of the group's flow, the agenda-group from the group's code,
 * and a unique-name qualifier ({@code FLOW.GROUP}) so two groups may hold the same display name.
 * Builder rules therefore need a flow group; the shared COMMON group takes hand-written DRL only.</p>
 *
 * <p><b>Validate-before-swap:</b> on save the candidate rule is compiled together with the other
 * active rules FIRST. Only if the whole set compiles is the row saved and the rule base reloaded.</p>
 *
 * <p><b>Approval:</b> when {@code decision-engine.approval.enabled=true} the controller calls the
 * {@code submit*} methods instead. They run the same checks, build a detached copy of the rule
 * with the change applied and hand it to changeboard - the managed row is never modified, so the
 * rule table and the live rule base only change after final approval.</p>
 *
 * @author K M Farhat Snigdah
 */
@Service
public class DecisionRuleAdminService {

    private static final Logger log = LoggerFactory.getLogger(DecisionRuleAdminService.class);

    private final DecisionDefinitionRepository ruleRepository;
    private final DecisionGroupRepository groupRepository;
    private final DecisionFlowRepository flowRepository;
    private final DecisionFieldCatalogRepository catalogRepository;
    private final DecisionBaseProvider ruleBaseProvider;
    private final DecisionDrlGenerator drlGenerator;
    private final DecisionRequiredDataResolver requiredDataResolver;
    private final DecisionLookupRegistry lookupRegistry;
    private final ObjectProvider<DecisionChangeApprovalSubmitter> approvals;

    public DecisionRuleAdminService(DecisionDefinitionRepository ruleRepository,
                            DecisionGroupRepository groupRepository,
                            DecisionFlowRepository flowRepository,
                            DecisionFieldCatalogRepository catalogRepository,
                            DecisionBaseProvider ruleBaseProvider,
                            DecisionDrlGenerator drlGenerator,
                            DecisionRequiredDataResolver requiredDataResolver,
                            DecisionLookupRegistry lookupRegistry,
                            ObjectProvider<DecisionChangeApprovalSubmitter> approvals) {
        this.ruleRepository = ruleRepository;
        this.groupRepository = groupRepository;
        this.flowRepository = flowRepository;
        this.catalogRepository = catalogRepository;
        this.ruleBaseProvider = ruleBaseProvider;
        this.drlGenerator = drlGenerator;
        this.requiredDataResolver = requiredDataResolver;
        this.lookupRegistry = lookupRegistry;
        this.approvals = approvals;
    }

    /** True when rule writes go through maker-checker approval ({@code decision-engine.approval.enabled}). */
    public boolean approvalEnabled() {
        return approvals.getIfAvailable() != null;
    }

    /** Create or replace a rule by (group, name). */
    @Transactional
    public RuleView saveInGroup(Long groupId, DecisionDefinitionRequest request) {
        DecisionGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("No group with id " + groupId + "."));
        DecisionDefinition entity = ruleRepository.findByGroup_IdAndRuleName(groupId, request.ruleName())
                .orElseGet(DecisionDefinition::new);
        apply(entity, group, request);
        return persist(entity);
    }

    /** Update an existing rule by id. Its group does not change. */
    @Transactional
    public RuleView update(Long id, DecisionDefinitionRequest request) {
        DecisionDefinition entity = ruleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No rule with id " + id + "."));
        DecisionGroup group = entity.getGroup();
        // renaming must not collide with another rule in the same group
        ruleRepository.findByGroup_IdAndRuleName(group.getId(), request.ruleName()).ifPresent(other -> {
            if (!other.getId().equals(entity.getId())) {
                throw new IllegalArgumentException("Group already has a rule named '" + request.ruleName() + "'.");
            }
        });
        apply(entity, group, request);
        return persist(entity);
    }

    /** Permanently delete a rule (hard delete) and reload the rule base. */
    @Transactional
    public void delete(Long id) {
        ruleRepository.findById(id).ifPresent(rule -> {
            ruleRepository.delete(rule);
            ruleBaseProvider.reload();
            log.info("Rule {} ('{}') deleted; rule base reloaded.", id, rule.getRuleName());
        });
    }

    /** Activate or deactivate a rule (the on/off toggle). An inactive rule is not compiled/evaluated. */
    @Transactional
    public RuleView setActive(Long id, boolean active) {
        DecisionDefinition rule = ruleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No rule with id " + id + "."));
        if (active) {
            checkNoOtherActiveRule(rule);   // 4.5.2: one active rule per result key
            refreshBuilderDrl(rule);    // DRL_TEXT may be stale (lookups changed while the rule was off)
            ruleBaseProvider.validate(candidateActiveSet(rule));
        }
        rule.setActive(active);
        rule.setStatus(active ? "ACTIVE" : "INACTIVE");
        rule.setUpdatedAt(LocalDateTime.now());
        DecisionDefinition saved = ruleRepository.save(rule);
        ruleBaseProvider.reload();
        log.info("Rule {} ('{}') set active={}; rule base reloaded.", id, saved.getRuleName(), active);
        return toView(saved);
    }

    /** Recompile the live rule base from the table (e.g. after a change was auto-approved). */
    public void reloadRuleBase() {
        ruleBaseProvider.reload();
    }

    // ---- approval (decision-engine.approval.enabled=true) ------------------------------------

    /** Approval version of {@link #saveInGroup}: create (new name) or new version (existing name). */
    @Transactional
    public ApprovalSubmission submitSaveInGroup(Long groupId, DecisionDefinitionRequest request) {
        DecisionChangeApprovalSubmitter submitter = submitter();
        DecisionGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("No group with id " + groupId + "."));
        submitter.assertNotPending(DecisionChangeApprovalSubmitter.GROUP_TABLE, List.of(groupId));
        Optional<DecisionDefinition> existing = ruleRepository.findByGroup_IdAndRuleName(groupId, request.ruleName());
        existing.ifPresent(r -> submitter.assertNotPending(DecisionChangeApprovalSubmitter.RULE_TABLE, List.of(r.getId())));

        DecisionDefinition candidate = existing.map(DecisionRuleAdminService::copyOf).orElseGet(DecisionDefinition::new);
        return submitCandidate(submitter, candidate, group, request, existing.isPresent());
    }

    /** Approval version of {@link #update}: a new version of an existing rule. */
    @Transactional
    public ApprovalSubmission submitUpdate(Long id, DecisionDefinitionRequest request) {
        DecisionChangeApprovalSubmitter submitter = submitter();
        DecisionDefinition current = ruleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No rule with id " + id + "."));
        DecisionGroup group = current.getGroup();
        ruleRepository.findByGroup_IdAndRuleName(group.getId(), request.ruleName()).ifPresent(other -> {
            if (!other.getId().equals(current.getId())) {
                throw new IllegalArgumentException("Group already has a rule named '" + request.ruleName() + "'.");
            }
        });
        submitter.assertNotPending(DecisionChangeApprovalSubmitter.RULE_TABLE, List.of(id));
        submitter.assertNotPending(DecisionChangeApprovalSubmitter.GROUP_TABLE, List.of(group.getId()));
        return submitCandidate(submitter, copyOf(current), group, request, true);
    }

    /** Approval version of {@link #delete}. */
    @Transactional
    public ApprovalSubmission submitDelete(Long id) {
        DecisionChangeApprovalSubmitter submitter = submitter();
        DecisionDefinition current = ruleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No rule with id " + id + "."));
        submitter.assertNotPending(DecisionChangeApprovalSubmitter.RULE_TABLE, List.of(id));
        submitter.assertNotPending(DecisionChangeApprovalSubmitter.GROUP_TABLE, List.of(current.getGroup().getId()));
        return submitter.submit(copyOf(current), ActionType.DELETE, "RULE", id,
                "Delete rule '" + current.getRuleName() + "' from group " + current.getGroup().getGroupCode());
    }

    /** Approval version of {@link #setActive}. Activation is compile-checked like a save. */
    @Transactional
    public ApprovalSubmission submitSetActive(Long id, boolean active) {
        DecisionChangeApprovalSubmitter submitter = submitter();
        DecisionDefinition current = ruleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No rule with id " + id + "."));
        submitter.assertNotPending(DecisionChangeApprovalSubmitter.RULE_TABLE, List.of(id));
        submitter.assertNotPending(DecisionChangeApprovalSubmitter.GROUP_TABLE, List.of(current.getGroup().getId()));
        if (current.isActive() == active) {
            throw new IllegalArgumentException("Rule " + id + " is already " + (active ? "active" : "inactive") + ".");
        }
        DecisionDefinition candidate = copyOf(current);
        candidate.setActive(active);
        candidate.setStatus(active ? "ACTIVE" : "INACTIVE");
        candidate.setUpdatedAt(LocalDateTime.now());
        if (active) {
            checkNoOtherActiveRule(candidate);   // 4.5.2: one active rule per result key (re-checked on approval)
            refreshBuilderDrl(candidate);
            ruleBaseProvider.validate(candidateActiveSet(candidate));
        }
        return submitter.submit(candidate, ActionType.UPDATE, "RULE", id,
                (active ? "Activate" : "Deactivate") + " rule '" + current.getRuleName() + "'");
    }

    /** Apply the request to the detached candidate, compile-check it, and submit it. */
    private ApprovalSubmission submitCandidate(DecisionChangeApprovalSubmitter submitter, DecisionDefinition candidate,
                                               DecisionGroup group, DecisionDefinitionRequest request, boolean exists) {
        apply(candidate, group, request);
        candidate.setCreatedBy(submitter.currentUser());
        ruleBaseProvider.validate(candidateActiveSet(candidate));
        ActionType action = exists ? ActionType.UPDATE : ActionType.CREATE;
        String summary = exists
                ? "Update rule '" + candidate.getRuleName() + "' to version " + candidate.getVersion()
                : "Create rule '" + candidate.getRuleName() + "'";
        return submitter.submit(candidate, action, "RULE", candidate.getId(),
                summary + " in group " + group.getGroupCode());
    }

    private DecisionChangeApprovalSubmitter submitter() {
        DecisionChangeApprovalSubmitter submitter = approvals.getIfAvailable();
        if (submitter == null) {
            throw new IllegalStateException("Approval is not enabled (decision-engine.approval.enabled=false).");
        }
        return submitter;
    }

    /**
     * A detached copy of a rule (every column, same id and group). Changes are made on the copy so
     * the managed row is never dirtied - Hibernate would otherwise save it at commit and skip approval.
     */
    public static DecisionDefinition copyOf(DecisionDefinition r) {
        DecisionDefinition c = new DecisionDefinition();
        c.setId(r.getId());
        c.setGroup(r.getGroup());
        c.setRuleName(r.getRuleName());
        c.setSourceType(r.getSourceType());
        c.setSourceJson(r.getSourceJson());
        c.setDrlText(r.getDrlText());
        c.setVersion(r.getVersion());
        c.setStatus(r.getStatus());
        c.setActive(r.isActive());
        c.setResultId(r.getResultId());
        c.setCreatedBy(r.getCreatedBy());
        c.setUpdatedAt(r.getUpdatedAt());
        return c;
    }

    /** All rules in one exact group (active and inactive, so the UI can show/flip the toggle). */
    @Transactional
    public List<RuleView> listByGroup(Long groupId) {
        return ruleRepository.findByGroup_IdOrderByRuleNameAsc(groupId).stream()
                .map(DecisionRuleAdminService::toView).toList();
    }

    /** One rule by id. */
    @Transactional
    public RuleView get(Long id) {
        return ruleRepository.findById(id).map(DecisionRuleAdminService::toView)
                .orElseThrow(() -> new IllegalArgumentException("No rule with id " + id + "."));
    }

    /** Fields the builder offers for a flow (the flow's own fields plus shared fields). */
    public List<DecisionFieldCatalog> fields(String flowCode) {
        DecisionFlow flow = flowRepository.findByFlowCode(flowCode)
                .orElseThrow(() -> new IllegalArgumentException("No flow with code '" + flowCode + "'."));
        return catalogRepository.findForFlow(flow.getId());
    }

    /** Add a catalog field. Blank {@code flowCode} = a shared field shown in every flow. */
    @Transactional
    public DecisionFieldCatalog addField(FieldRequest req) {
        DecisionFieldCatalog c = new DecisionFieldCatalog();
        if (req.flowCode() != null && !req.flowCode().isBlank()) {
            DecisionFlow flow = flowRepository.findByFlowCode(req.flowCode())
                    .orElseThrow(() -> new IllegalArgumentException("No flow with code '" + req.flowCode() + "'."));
            c.setFlow(flow);
        }
        c.setFieldKey(req.fieldKey());
        c.setLabel(req.label());
        c.setDataType(req.dataType().trim().toUpperCase());
        c.setDrlPath(req.drlPath());
        c.setAllowedOps(req.allowedOps());
        c.setAllowedValues(req.allowedValues());
        DecisionFieldCatalog saved = catalogRepository.save(c);
        requiredDataResolver.reload();   // known roots may have changed
        log.info("Catalog field '{}' added (flow={}).", saved.getFieldKey(),
                saved.getFlow() == null ? "shared" : saved.getFlow().getFlowCode());
        return saved;
    }

    /** Permanently delete a catalog field. */
    @Transactional
    public void deleteField(Long id) {
        catalogRepository.deleteById(id);
        requiredDataResolver.reload();   // known roots may have changed
        log.info("Catalog field {} deleted.", id);
    }

    /**
     * Preview: generate the DRL for a builder spec WITHOUT saving, and compile-check it. The spec
     * carries {@code flow} + {@code agendaGroup}; the fact type is resolved from the flow. The live
     * engine is never touched.
     */
    public RulePreviewResponse preview(BuilderRuleSpec spec) {
        String drl;
        try {
            DecisionFlow flow = resolveFlow(spec.flow);
            String qualifier = flow.getFlowCode() + "." + (isBlank(spec.agendaGroup) ? "PREVIEW" : spec.agendaGroup);
            String agendaGroup = isBlank(spec.agendaGroup) ? "PREVIEW" : spec.agendaGroup;
            drl = drlGenerator.generate(spec, flow.getId(), flow.getFlowCode(),
                    lookupRegistry.typesFor(flow.getId()), agendaGroup, qualifier);
        } catch (RuntimeException e) {
            return new RulePreviewResponse(null, false, e.getMessage());
        }
        try {
            DecisionDefinition probe = new DecisionDefinition();
            probe.setRuleName(isBlank(spec.ruleName) ? "preview" : spec.ruleName);
            probe.setSourceType(DecisionDefinition.SOURCE_BUILDER);
            probe.setDrlText(drl);
            ruleBaseProvider.validate(List.of(probe));
            return new RulePreviewResponse(drl, true, null);
        } catch (RuleCompilationException e) {
            return new RulePreviewResponse(drl, false, e.getMessage());
        }
    }

    // ---- internals -----------------------------------------------------------------------

    /** Set all fields on the entity from the request, generating DRL for BUILDER rules. */
    private void apply(DecisionDefinition entity, DecisionGroup group, DecisionDefinitionRequest request) {
        entity.setGroup(group);
        entity.setRuleName(request.ruleName());

        String sourceType = request.sourceType() == null
                ? DecisionDefinition.SOURCE_DRL
                : request.sourceType().trim().toUpperCase();
        entity.setSourceType(sourceType);

        if (DecisionDefinition.SOURCE_BUILDER.equals(sourceType)) {
            if (group.getFlow() == null) {
                throw new IllegalArgumentException(
                        "Builder rules must live in a flow group (the shared COMMON group takes DRL only).");
            }
            if (isBlank(request.sourceJson())) {
                throw new IllegalArgumentException("sourceJson is required when sourceType is BUILDER.");
            }
            DecisionFlow flow = group.getFlow();
            String agendaGroup = group.getGroupCode();
            String qualifier = flow.getFlowCode() + "." + group.getGroupCode();
            BuilderRuleSpec spec = drlGenerator.parse(request.sourceJson());
            DecisionFlowResult key = drlGenerator.resultKeyOf(spec, flow.getId(), flow.getFlowCode());
            entity.setResultId(key.getId());
            if (entity.getId() == null || entity.isActive()) {
                checkNoOtherActiveRule(entity);     // 4.5.2: only one ACTIVE rule per result key
            }
            entity.setSourceJson(request.sourceJson());
            entity.setDrlText(drlGenerator.generate(spec, flow.getId(), flow.getFlowCode(),
                    lookupRegistry.typesFor(flow.getId()), agendaGroup, qualifier));
        } else {
            // hand-written DRL is out of scope in 4.0.0: it is stored and compiled, but matches a context class
            // that is never inserted, so it never fires (logged at startup)
            if (isBlank(request.drl())) {
                throw new IllegalArgumentException("drl is required when sourceType is DRL.");
            }
            entity.setSourceJson(null);
            entity.setResultId(null);
            entity.setDrlText(request.drl());
        }

        // 4.5.2: a new rule starts active; saving an existing rule keeps its on/off state, so an inactive rule (an
        // older version, an alternative for its key) can be edited without switching it on
        if (entity.getId() == null) {
            entity.setActive(true);
            entity.setStatus("ACTIVE");
        }
        entity.setVersion(entity.getVersion() == null ? 1 : entity.getVersion() + 1);
        entity.setCreatedBy(request.createdBy());
        entity.setUpdatedAt(LocalDateTime.now());
    }

    /**
     * 4.5.2: a result key may have several rules, but only one ACTIVE rule. Rejects {@code rule} (about to be saved
     * as active, or switched on) when another active rule already computes its key. The same check runs again on the
     * final approval of a change set and at startup ({@link DecisionResultKeys}).
     */
    private void checkNoOtherActiveRule(DecisionDefinition rule) {
        if (rule.getResultId() == null) {
            return;
        }
        for (DecisionDefinition other : ruleRepository.findByResultIdAndActiveTrue(rule.getResultId())) {
            if (rule.getId() == null || !other.getId().equals(rule.getId())) {
                String where = other.getGroup() == null ? "" : ", group " + other.getGroup().getGroupCode();
                throw new ResultKeyInUseException("Rule '" + rule.getRuleName() + "' computes the same result key as the "
                        + "active rule '" + other.getRuleName() + "' (id " + other.getId() + where + "). Only one rule per "
                        + "key may be active: switch '" + other.getRuleName() + "' off first.");
            }
        }
    }

    /**
     * Regenerate a builder rule's DRL from its SOURCE_JSON against the current lookup registry. Used when a rule
     * is switched on: while it was off, a lookup row may have been deleted or now returns another type, and the
     * stored DRL would then never match or fail with a ClassCastException. Throws RuleCompilationException
     * when the rule reads a root the flow no longer has.
     */
    private void refreshBuilderDrl(DecisionDefinition rule) {
        DecisionGroup group = rule.getGroup();
        if (!DecisionDefinition.SOURCE_BUILDER.equals(rule.getSourceType()) || group == null || group.getFlow() == null
                || isBlank(rule.getSourceJson())) {
            return;
        }
        DecisionFlow flow = group.getFlow();
        rule.setDrlText(drlGenerator.fromJson(rule.getSourceJson(), flow.getId(), flow.getFlowCode(),
                lookupRegistry.typesFor(flow.getId()), group.getGroupCode(),
                flow.getFlowCode() + "." + group.getGroupCode()));
    }

    /** Validate the candidate against the live set, save, reload, and return the view. */
    private RuleView persist(DecisionDefinition entity) {
        ruleBaseProvider.validate(candidateActiveSet(entity));
        DecisionDefinition saved = ruleRepository.save(entity);
        ruleBaseProvider.reload();
        log.info("Rule '{}' saved in group {} (type {}, version {}); rule base reloaded.",
                saved.getRuleName(), saved.getGroup().getId(), saved.getSourceType(), saved.getVersion());
        return toView(saved);
    }

    private DecisionFlow resolveFlow(String flowCode) {
        if (isBlank(flowCode)) {
            throw new RuleCompilationException("Builder spec has no flow.");
        }
        return flowRepository.findByFlowCode(flowCode)
                .orElseThrow(() -> new RuleCompilationException("No flow '" + flowCode + "'."));
    }

    /**
     * The active set as it WOULD look with the candidate applied: all currently-active rules, with
     * the candidate replacing the same row (matched by id) or added if new.
     */
    private List<DecisionDefinition> candidateActiveSet(DecisionDefinition candidate) {
        List<DecisionDefinition> set = new ArrayList<>();
        for (DecisionDefinition existing : ruleRepository.findByActiveTrue()) {
            if (candidate.getId() == null || !candidate.getId().equals(existing.getId())) {
                set.add(existing);
            }
        }
        set.add(candidate);
        return set;
    }

    private static RuleView toView(DecisionDefinition r) {
        DecisionGroup g = r.getGroup();
        DecisionFlow f = g.getFlow();
        return new RuleView(r.getId(), g.getId(), g.getGroupCode(), f == null ? null : f.getFlowCode(),
                r.getRuleName(), r.getSourceType(), r.isActive(), r.getVersion(), r.getSourceJson(), r.getDrlText(),
                r.getResultId());
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
