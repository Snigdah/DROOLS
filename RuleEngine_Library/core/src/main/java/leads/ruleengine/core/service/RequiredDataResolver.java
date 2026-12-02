package leads.ruleengine.core.service;

import leads.ruleengine.core.dto.RequiredData;
import leads.ruleengine.core.lookup.LookupRegistry;
import leads.ruleengine.core.model.RuleDefinition;
import leads.ruleengine.core.model.RuleFieldCatalog;
import leads.ruleengine.core.model.RuleFlow;
import leads.ruleengine.core.model.RuleGroup;
import leads.ruleengine.core.repository.RuleDefinitionRepository;
import leads.ruleengine.core.repository.RuleFieldCatalogRepository;
import leads.ruleengine.core.repository.RuleFlowRepository;
import leads.ruleengine.core.repository.RuleGroupRepository;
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
 * served from memory. Internal since 4.0.0: {@link RuleExecutionService} uses it to skip lookups no active
 * rule reads; services no longer call it.
 *
 * <p>The firing set mirrors what {@link DecisionFlowResolver} focuses at runtime: active shared groups plus
 * the flow's own active groups, and inside them only active rules. An inactive flow fires nothing, so it
 * needs nothing. A rule whose SOURCE_JSON cannot be read makes the flow "run every lookup".</p>
 *
 * <p>Never breaks a reload: any error while analysing keeps the previous answers.</p>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class RequiredDataResolver {

    private static final Logger log = LoggerFactory.getLogger(RequiredDataResolver.class);

    private final RuleFlowRepository flowRepository;
    private final RuleGroupRepository groupRepository;
    private final RuleDefinitionRepository ruleRepository;
    private final RuleFieldCatalogRepository catalogRepository;
    private final FieldUsageAnalyzer analyzer;
    private final LookupRegistry lookupRegistry;

    /** flow id -> answer. Swapped atomically. */
    private volatile Map<Long, RequiredData> byFlowId = Map.of();
    /** flow code -> answer (admin endpoint). */
    private volatile Map<String, RequiredData> byFlowCode = Map.of();

    public RequiredDataResolver(RuleFlowRepository flowRepository,
                                RuleGroupRepository groupRepository,
                                RuleDefinitionRepository ruleRepository,
                                RuleFieldCatalogRepository catalogRepository,
                                FieldUsageAnalyzer analyzer,
                                LookupRegistry lookupRegistry) {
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
    public Optional<RuleDefinition> activeRuleReading(Long flowId, String root) {
        Map<String, String> pathByKey = pathsForFlow(flowId);
        for (RuleDefinition rule : ruleRepository.findByActiveTrue()) {
            RuleGroup g = rule.getGroup();
            boolean inFlow = g != null && (g.isShared() || g.getFlow().getId().equals(flowId));
            if (!inFlow || !RuleDefinition.SOURCE_BUILDER.equals(rule.getSourceType())) {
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
        List<RuleFieldCatalog> catalog = catalogRepository.findAll();
        Map<Long, List<RuleDefinition>> rulesByGroup = ruleRepository.findByActiveTrue().stream()
                .filter(r -> r.getGroup() != null)
                .collect(Collectors.groupingBy(r -> r.getGroup().getId()));

        List<RuleGroup> groups = groupRepository.findAll();
        List<RuleGroup> sharedActive = groups.stream()
                .filter(g -> g.isShared() && g.isActive())
                .collect(Collectors.toList());

        Map<Long, RequiredData> freshById = new HashMap<>();
        Map<String, RequiredData> freshByCode = new HashMap<>();

        for (RuleFlow flow : flowRepository.findAll()) {
            Set<String> known = new TreeSet<>(lookupRegistry.typesFor(flow.getId()).keySet());
            Map<String, String> pathByKey = paths(catalog, flow.getId());
            RequiredData data;
            if (!flow.isActive()) {
                data = RequiredData.nothing(flow.getFlowCode(), known);
            } else {
                List<RuleGroup> firing = new ArrayList<>(sharedActive);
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

    private RequiredData analyse(String flowCode, List<RuleGroup> firing,
                                 Map<Long, List<RuleDefinition>> rulesByGroup,
                                 Map<String, String> pathByKey, Set<String> known) {
        Set<String> fields = new TreeSet<>();
        for (RuleGroup group : firing) {
            for (RuleDefinition rule : rulesByGroup.getOrDefault(group.getId(), List.of())) {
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
    private static Map<String, String> paths(List<RuleFieldCatalog> catalog, Long flowId) {
        Map<String, String> out = new HashMap<>();
        for (RuleFieldCatalog c : catalog) {
            if (c.getFlow() == null) {
                out.putIfAbsent(c.getFieldKey(), c.getDrlPath());
            }
        }
        for (RuleFieldCatalog c : catalog) {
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
