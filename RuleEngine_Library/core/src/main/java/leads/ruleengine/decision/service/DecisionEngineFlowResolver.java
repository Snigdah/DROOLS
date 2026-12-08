package leads.ruleengine.decision.service;

import jakarta.annotation.PostConstruct;
import leads.ruleengine.decision.exception.FlowNotConfiguredException;
import leads.ruleengine.decision.model.DecisionFlow;
import leads.ruleengine.decision.model.DecisionFlowResult;
import leads.ruleengine.decision.model.DecisionGroup;
import leads.ruleengine.decision.repository.DecisionFlowRepository;
import leads.ruleengine.decision.repository.DecisionFlowResultRepository;
import leads.ruleengine.decision.repository.DecisionGroupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Resolves "which flow, and which agenda groups in what order" for a given request class,
 * from the database - so routing is configuration, not code.
 *
 * <p><b>Active/inactive is enforced here.</b> Only ACTIVE flows and ACTIVE groups contribute to
 * the firing order: an inactive group is skipped, and an inactive flow contributes no groups at
 * all (so a business request mapped to an inactive flow runs nothing and simply passes through -
 * it is not an error). Inactive individual rules are dropped separately, in {@code DecisionBaseProvider}.</p>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class DecisionEngineFlowResolver {

    private static final Logger log = LoggerFactory.getLogger(DecisionEngineFlowResolver.class);

    private final DecisionFlowRepository flowRepository;
    private final DecisionGroupRepository groupRepository;
    private final DecisionRequiredDataResolver requiredDataResolver;
    private final DecisionFlowResultRepository resultRepository;

    /** request class -> flow id (every flow, so an inactive flow is "known" and passes through) */
    private volatile Map<String, Long> requestToFlow = Map.of();
    /** flow id -> ordered ACTIVE agenda-group codes (active shared first, then the flow's own) */
    private volatile Map<Long, List<String>> flowToGroups = Map.of();
    private volatile Map<Long, List<String>> flowToResultKeys = Map.of();

    public DecisionEngineFlowResolver(DecisionFlowRepository flowRepository,
                                DecisionGroupRepository groupRepository,
                                DecisionRequiredDataResolver requiredDataResolver,
                                DecisionFlowResultRepository resultRepository) {
        this.flowRepository = flowRepository;
        this.groupRepository = groupRepository;
        this.requiredDataResolver = requiredDataResolver;
        this.resultRepository = resultRepository;
    }

    @PostConstruct
    public void init() {
        reload();
    }

    /** Rebuild both caches from the DB. Called at startup and after every admin change. */
    public synchronized void reload() {
        List<DecisionFlow> flows = flowRepository.findAll();

        Map<String, Long> freshRequestToFlow = new HashMap<>();
        for (DecisionFlow f : flows) {
            if (f.getRequestClass() != null && !f.getRequestClass().isBlank()) {
                freshRequestToFlow.put(f.getRequestClass(), f.getId());
            }
        }

        List<DecisionGroup> allGroups = groupRepository.findAll();

        // active shared groups (flow_id NULL) run first, in their own order
        List<String> sharedCodes = allGroups.stream()
                .filter(g -> g.isShared() && g.isActive())
                .sorted(Comparator.comparingInt(DecisionGroup::getOrderNo))
                .map(DecisionGroup::getGroupCode)
                .collect(Collectors.toList());

        // a flow's own ACTIVE groups, by flow id
        Map<Long, List<DecisionGroup>> ownByFlow = allGroups.stream()
                .filter(g -> g.getFlow() != null && g.isActive())
                .collect(Collectors.groupingBy(g -> g.getFlow().getId()));

        Map<Long, List<String>> freshFlowToGroups = new HashMap<>();
        for (DecisionFlow f : flows) {
            if (!f.isActive()) {
                continue;   // inactive flow -> no groups -> business hit runs nothing
            }
            List<String> ordered = new ArrayList<>(sharedCodes);
            ownByFlow.getOrDefault(f.getId(), List.of()).stream()
                    .sorted(Comparator.comparingInt(DecisionGroup::getOrderNo))
                    .forEach(g -> ordered.add(g.getGroupCode()));
            freshFlowToGroups.put(f.getId(), ordered);
        }

        // 4.5.0: each flow's result keys (META_DECISION_FLOW_RESULT), in id order
        Map<Long, List<String>> freshResultKeys = new HashMap<>();
        resultRepository.findAll().stream()
                .sorted(Comparator.comparing(DecisionFlowResult::getId))
                .forEach(r -> freshResultKeys.computeIfAbsent(r.getFlow().getId(), k -> new ArrayList<>())
                        .add(r.getResultKey()));

        // data first, routing second (activating a group/flow can add rules to a flow)
        requiredDataResolver.reload();

        this.requestToFlow = freshRequestToFlow;
        this.flowToGroups = freshFlowToGroups;
        this.flowToResultKeys = freshResultKeys;
        log.info("Flow routing reloaded: {} request mapping(s), {} active flow(s) with groups, {} shared group(s).",
                freshRequestToFlow.size(), freshFlowToGroups.size(), sharedCodes.size());
    }

    /** Flow id for a request class, or fail clearly if the request class is not registered at all. */
    public Long flowFor(String requestClass) {
        Long flowId = requestToFlow.get(requestClass);
        if (flowId == null) {
            throw new FlowNotConfiguredException(
                    "No flow mapped for request class '" + requestClass + "'. Seed a META_DECISION_FLOW row with this "
                            + "request_class (or POST /admin/decision/flows with requestClass set).");
        }
        return flowId;
    }

    /**
     * Ordered ACTIVE agenda-group codes for a flow id. Empty when the flow is inactive, or has no
     * active groups - the caller then focuses nothing and the request passes through. Never throws:
     * "inactive" is a deliberate state, not a misconfiguration.
     */
    public List<String> groupsFor(Long flowId) {
        return flowToGroups.getOrDefault(flowId, List.of());
    }

    /** 4.5.0: the flow's result keys (META_DECISION_FLOW_RESULT), in id order; empty when it declares none. */
    public List<String> resultKeysFor(Long flowId) {
        return flowToResultKeys.getOrDefault(flowId, List.of());
    }
}
