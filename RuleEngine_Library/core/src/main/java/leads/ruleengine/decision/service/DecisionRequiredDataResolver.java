package leads.ruleengine.decision.service;

import leads.ruleengine.decision.dto.RequiredData;
import leads.ruleengine.decision.lookup.DecisionLookupRegistry;
import leads.ruleengine.decision.model.DecisionDefinition;
import leads.ruleengine.decision.model.DecisionFieldCatalog;
import leads.ruleengine.decision.model.DecisionFlow;
import leads.ruleengine.decision.model.DecisionGroup;
import leads.ruleengine.decision.repository.DecisionDefinitionRepository;
import leads.ruleengine.decision.repository.DecisionFieldCatalogRepository;
import leads.ruleengine.decision.repository.DecisionFlowRepository;
import leads.ruleengine.decision.repository.DecisionGroupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Computes, for every flow, which context keys (roots) its active builder rules read - once per reload,
 * served from memory. Internal since 4.0.0: {@link DecisionExecutionService} uses it to skip lookups no active
 * rule reads; services no longer call it.
 *
 * <p>The firing set mirrors what {@link DecisionEngineFlowResolver} focuses at runtime: active shared groups plus
 * the flow's own active groups, and inside them only active rules. An inactive flow fires nothing, so it
 * needs nothing. A rule whose SOURCE_JSON cannot be read makes the flow "run every lookup".</p>
 *
 * <p>Never breaks a reload: any error while analysing keeps the previous answers.</p>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class DecisionRequiredDataResolver {

    private static final Logger log = LoggerFactory.getLogger(DecisionRequiredDataResolver.class);

    private final DecisionFlowRepository flowRepository;
    private final DecisionGroupRepository groupRepository;
    private final DecisionDefinitionRepository ruleRepository;
    private final DecisionFieldCatalogRepository catalogRepository;
    private final DecisionFieldUsageAnalyzer analyzer;
    private final DecisionLookupRegistry lookupRegistry;

    /** flow id -> answer. Swapped atomically. */
    private volatile Map<Long, RequiredData> byFlowId = Map.of();
    /** flow code -> answer (admin endpoint). */
    private volatile Map<String, RequiredData> byFlowCode = Map.of();

    public DecisionRequiredDataResolver(DecisionFlowRepository flowRepository,
                                DecisionGroupRepository groupRepository,
                                DecisionDefinitionRepository ruleRepository,
                                DecisionFieldCatalogRepository catalogRepository,
                                DecisionFieldUsageAnalyzer analyzer,
                                DecisionLookupRegistry lookupRegistry) {
        this.flowRepository = flowRepository;
        this.groupRepository = groupRepository;
        this.ruleRepository = ruleRepository;
        this.catalogRepository = catalogRepository;
        this.analyzer = analyzer;
        this.lookupRegistry = lookupRegistry;
    }

    /** Per-request call: a map read, no I/O. Unknown flow -> run every lookup. */
    public RequiredData forFlow(Long flowId) {
        RequiredData data = byFlowId.get(flowId);
        return data != null ? data : RequiredData.everything(String.valueOf(flowId), Set.of());
    }

    /** For the admin endpoint. Empty when no flow has this code. */
    public Optional<RequiredData> forFlowCode(String flowCode) {
        return Optional.ofNullable(byFlowCode.get(flowCode));
    }

    /** Recompute every flow's answer from the DB and swap it in. */
    @Transactional(readOnly = true)
    public synchronized void reload() {
        try {
            doReload();
        } catch (RuntimeException e) {
            log.error("RequiredData reload failed - keeping previous answers.", e);
        }
    }

    /**
     * The first ACTIVE builder rule of the flow (in any of its own or shared groups, whether the group is
     * active or not) that reads {@code root} - used to refuse deleting a lookup row that is still in use.
     */
    @Transactional(readOnly = true)
    public Optional<DecisionDefinition> activeRuleReading(Long flowId, String root) {
        Map<String, String> pathByKey = pathsForFlow(flowId);
        for (DecisionDefinition rule : ruleRepository.findByActiveTrue()) {
            DecisionGroup g = rule.getGroup();
            boolean inFlow = g != null && (g.isShared() || g.getFlow().getId().equals(flowId));
            if (!inFlow || !DecisionDefinition.SOURCE_BUILDER.equals(rule.getSourceType())) {
                continue;
            }
            Optional<Set<String>> used = analyzer.fieldsOf(rule);
            if (used.isPresent() && used.get().stream().anyMatch(f -> rootOf(f, pathByKey).equals(root))) {
                return Optional.of(rule);
            }
        }
        return Optional.empty();
    }

    private void doReload() {
        List<DecisionFieldCatalog> catalog = catalogRepository.findAll();
        Map<Long, List<DecisionDefinition>> rulesByGroup = ruleRepository.findByActiveTrue().stream()
                .filter(r -> r.getGroup() != null)
                .collect(Collectors.groupingBy(r -> r.getGroup().getId()));

        List<DecisionGroup> groups = groupRepository.findAll();
        List<DecisionGroup> sharedActive = groups.stream()
                .filter(g -> g.isShared() && g.isActive())
                .collect(Collectors.toList());

        Map<Long, RequiredData> freshById = new HashMap<>();
        Map<String, RequiredData> freshByCode = new HashMap<>();

        for (DecisionFlow flow : flowRepository.findAll()) {
            Set<String> known = new TreeSet<>(lookupRegistry.typesFor(flow.getId()).keySet());
            Map<String, String> pathByKey = paths(catalog, flow.getId());
            RequiredData data;
            if (!flow.isActive()) {
                data = RequiredData.nothing(flow.getFlowCode(), known);
            } else {
                List<DecisionGroup> firing = new ArrayList<>(sharedActive);
                groups.stream()
                        .filter(g -> !g.isShared() && g.isActive() && g.getFlow().getId().equals(flow.getId()))
                        .forEach(firing::add);
                data = analyse(flow.getFlowCode(), firing, rulesByGroup, pathByKey, known);
            }
            freshById.put(flow.getId(), data);
            freshByCode.put(flow.getFlowCode(), data);
            log.info("RequiredData {}: complete={} roots={} known={}",
                    data.flowCode(), data.complete(), data.roots(), data.knownRoots());
        }

        this.byFlowId = Map.copyOf(freshById);
        this.byFlowCode = Map.copyOf(freshByCode);
    }

    private RequiredData analyse(String flowCode, List<DecisionGroup> firing,
                                 Map<Long, List<DecisionDefinition>> rulesByGroup,
                                 Map<String, String> pathByKey, Set<String> known) {
        Set<String> fields = new TreeSet<>();
        for (DecisionGroup group : firing) {
            for (DecisionDefinition rule : rulesByGroup.getOrDefault(group.getId(), List.of())) {
                Optional<Set<String>> used = analyzer.fieldsOf(rule);
                if (used.isEmpty()) {
                    log.info("RequiredData {}: rule '{}' cannot be analysed -> every lookup runs.", flowCode, rule.getRuleName());
                    return RequiredData.everything(flowCode, known);
                }
                fields.addAll(used.get());
            }
        }
        Set<String> roots = fields.stream()
                .map(f -> rootOf(f, pathByKey))
                .collect(Collectors.toCollection(TreeSet::new));
        return new RequiredData(flowCode, roots, fields, known, true);
    }

    private Map<String, String> pathsForFlow(Long flowId) {
        return paths(catalogRepository.findForFlow(flowId), flowId);
    }

    /** field key -> drlPath for one flow: its own rows win over shared rows with the same key. */
    private static Map<String, String> paths(List<DecisionFieldCatalog> catalog, Long flowId) {
        Map<String, String> out = new HashMap<>();
        for (DecisionFieldCatalog c : catalog) {
            if (c.getFlow() == null) {
                out.putIfAbsent(c.getFieldKey(), c.getDrlPath());
            }
        }
        for (DecisionFieldCatalog c : catalog) {
            if (c.getFlow() != null && c.getFlow().getId().equals(flowId)) {
                out.put(c.getFieldKey(), c.getDrlPath());
            }
        }
        return out;
    }

    /** {@code "userLimit.limit"} -> catalog path {@code "userLimit!.limit"} -> root {@code "userLimit"}. */
    static String rootOf(String fieldKey, Map<String, String> pathByKey) {
        String path = pathByKey.getOrDefault(fieldKey, fieldKey);
        if (path == null || path.isBlank()) {
            path = fieldKey;
        }
        path = path.replace("!", "").trim();
        int dot = path.indexOf('.');
        return dot < 0 ? path : path.substring(0, dot);
    }
}
