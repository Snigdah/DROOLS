package leads.ruleengine.core.service;

import leads.ruleengine.core.config.RuleEngineProperties;
import leads.ruleengine.core.context.RuleResult;
import leads.ruleengine.core.dto.RequiredData;
import leads.ruleengine.core.lookup.ContextBuilder;
import leads.ruleengine.core.lookup.LookupEntry;
import leads.ruleengine.core.lookup.LookupRegistry;
import leads.ruleengine.core.lookup.ProvidedValidator;
import org.kie.api.runtime.KieSession;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The method a consuming service calls to run rules. Since 4.0.0 the library builds the rule context
 * itself; the service passes only the request (and, optionally, values it already holds).
 *
 * <pre>
 *   RuleResult r = ruleEngine.execute(request);                                   // everything looked up
 *   RuleResult r = ruleEngine.execute(request, Map.of("fxQuote", quote));         // + provided values
 *   if (!r.isValid()) { ... r.getMessage() ... }
 * </pre>
 *
 * <p>Per call:</p>
 * <ol>
 *   <li>route - {@code request.getClass().getName()} selects the flow ({@code META_RULE_FLOW.REQUEST_CLASS})
 *       and its active agenda groups; an inactive flow returns a passing result without any lookup;</li>
 *   <li>check the {@code provided} map against the flow's provided rows;</li>
 *   <li>plan - the flow's lookup rows whose key an active rule reads
 *       ({@code rule-engine.lookups.skip-unused}, default true);</li>
 *   <li>build the context map - provided values plus every planned lookup, in parallel, fail-fast;</li>
 *   <li>fire - a new session, the {@code result} global, the map as the only fact, groups focused in order.</li>
 * </ol>
 *
 * <p>Each call returns a fresh {@link RuleResult}. A new {@link KieSession} is created per call and disposed.</p>
 *
 * @author K M Farhat Snigdah
 */
@Service
public class RuleExecutionService {

    private final RuleBaseProvider ruleBaseProvider;
    private final DecisionFlowResolver flowResolver;
    private final RequiredDataResolver requiredDataResolver;
    private final LookupRegistry lookupRegistry;
    private final ProvidedValidator providedValidator;
    private final ContextBuilder contextBuilder;
    private final RuleEngineProperties properties;

    public RuleExecutionService(RuleBaseProvider ruleBaseProvider,
                                DecisionFlowResolver flowResolver,
                                RequiredDataResolver requiredDataResolver,
                                LookupRegistry lookupRegistry,
                                ProvidedValidator providedValidator,
                                ContextBuilder contextBuilder,
                                RuleEngineProperties properties) {
        this.ruleBaseProvider = ruleBaseProvider;
        this.flowResolver = flowResolver;
        this.requiredDataResolver = requiredDataResolver;
        this.lookupRegistry = lookupRegistry;
        this.providedValidator = providedValidator;
        this.contextBuilder = contextBuilder;
        this.properties = properties;
    }

    /** Run the flow routed from the request's class; every value comes from the flow's lookup rows. */
    public RuleResult execute(Object request) {
        return execute(request, Map.of());
    }

    /**
     * Run the flow routed from the request's class, with values the caller already holds.
     *
     * @param request  the request object; its class selects the flow
     * @param provided values keyed by the TARGET_NAME of the flow's provided rows; never looked up
     * @throws leads.ruleengine.core.exception.FlowNotConfiguredException when no flow has this request class
     * @throws IllegalArgumentException when {@code provided} holds an undeclared key, a lookup key or a value
     *                                  of the wrong type
     */
    public RuleResult execute(Object request, Map<String, ?> provided) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(provided, "provided");

        Long flowId = flowResolver.flowFor(request.getClass().getName());
        List<String> groups = flowResolver.groupsFor(flowId);

        RuleResult result = new RuleResult();
        if (groups.isEmpty()) {
            return result;      // inactive flow (or no active groups): no lookups, no rules, request passes
        }

        RequiredData need = requiredDataResolver.forFlow(flowId);
        providedValidator.check(flowId, need.flowCode(), provided);

        List<LookupEntry> plan = plan(flowId, need);
        Map<String, Object> context = contextBuilder.build(request, plan, provided);
        // reserved key: generated rules only fire when it equals their own flow id (see RuleDrlGenerator.FLOW_KEY)
        context.put(RuleDrlGenerator.FLOW_KEY, String.valueOf(flowId));

        KieSession session = ruleBaseProvider.getContainer().newKieSession();
        try {
            try {
                session.setGlobal("result", result);
            } catch (RuntimeException ignored) {
                // no compiled rule declares the result global (e.g. empty rule base) - nothing to inject
            }
            session.insert(context);
            for (int i = groups.size() - 1; i >= 0; i--) {
                session.getAgenda().getAgendaGroup(groups.get(i)).setFocus();
            }
            session.fireAllRules();
        } finally {
            session.dispose();
        }
        return result;
    }

    /** The flow's lookup entries that must run: those whose key an active rule reads (or all). */
    private List<LookupEntry> plan(Long flowId, RequiredData need) {
        List<LookupEntry> all = lookupRegistry.forFlow(flowId).lookups();
        if (!properties.getLookups().isSkipUnused() || !need.complete()) {
            return all;
        }
        return all.stream().filter(e -> need.roots().contains(e.root())).toList();
    }
}
