package leads.ruleengine.decision.service;

import leads.ruleengine.decision.config.DecisionEngineProperties;
import leads.ruleengine.decision.context.DecisionOutput;
import leads.ruleengine.decision.dto.RequiredData;
import leads.ruleengine.decision.lookup.DecisionContextBuilder;
import leads.ruleengine.decision.lookup.LookupEntry;
import leads.ruleengine.decision.lookup.DecisionLookupRegistry;
import leads.ruleengine.decision.lookup.DecisionProvidedValidator;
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
 *   Map&lt;String, Object&gt; r = decisionEngine.execute(request);                            // everything looked up
 *   Map&lt;String, Object&gt; r = decisionEngine.execute(request, Map.of("vault", position));  // + provided values
 *   BigDecimal limit = (BigDecimal) r.get("approvedLimit");                              // NUMBER key
 * </pre>
 *
 * <p>Per call:</p>
 * <ol>
 *   <li>route - {@code request.getClass().getName()} selects the flow ({@code META_DECISION_FLOW.REQUEST_CLASS})
 *       and its active agenda groups; an inactive flow returns every result key as {@code null} without any
 *       lookup;</li>
 *   <li>check the {@code provided} map against the flow's provided rows;</li>
 *   <li>plan - the flow's lookup rows whose key an active rule reads
 *       ({@code decision-engine.lookups.skip-unused}, default true);</li>
 *   <li>build the context map - provided values plus every planned lookup, in parallel, fail-fast;</li>
 *   <li>fire - a new session, the {@code result} global ({@link DecisionOutput}, every result key null), the map
 *       as the only fact, groups focused in order; each rule sets the one key it computes.</li>
 * </ol>
 *
 * <p><b>4.5.0:</b> the result is a read-only {@code Map<String, Object>} with exactly the flow's result keys
 * ({@code META_DECISION_FLOW_RESULT}, in id order), each value of the Java type of its DATA_TYPE (NUMBER
 * {@code BigDecimal}, INTEGER {@code Integer}, LONG {@code Long}, DOUBLE {@code Double}, STRING {@code String},
 * BOOLEAN {@code Boolean}) or {@code null} when no rule gave one. There is no block/allow any more.
 * A new {@link KieSession} is created per call and disposed.</p>
 *
 * @author K M Farhat Snigdah
 */
@Service
public class DecisionExecutionService {

    private final DecisionBaseProvider ruleBaseProvider;
    private final DecisionEngineFlowResolver flowResolver;
    private final DecisionRequiredDataResolver requiredDataResolver;
    private final DecisionLookupRegistry lookupRegistry;
    private final DecisionProvidedValidator providedValidator;
    private final DecisionContextBuilder contextBuilder;
    private final DecisionEngineProperties properties;

    public DecisionExecutionService(DecisionBaseProvider ruleBaseProvider,
                                DecisionEngineFlowResolver flowResolver,
                                DecisionRequiredDataResolver requiredDataResolver,
                                DecisionLookupRegistry lookupRegistry,
                                DecisionProvidedValidator providedValidator,
                                DecisionContextBuilder contextBuilder,
                                DecisionEngineProperties properties) {
        this.ruleBaseProvider = ruleBaseProvider;
        this.flowResolver = flowResolver;
        this.requiredDataResolver = requiredDataResolver;
        this.lookupRegistry = lookupRegistry;
        this.providedValidator = providedValidator;
        this.contextBuilder = contextBuilder;
        this.properties = properties;
    }

    /** Run the flow routed from the request's class; every value comes from the flow's lookup rows. */
    public Map<String, Object> execute(Object request) {
        return execute(request, Map.of());
    }

    /**
     * Run the flow routed from the request's class, with values the caller already holds.
     *
     * @param request  the request object; its class selects the flow
     * @param provided values keyed by the TARGET_NAME of the flow's provided rows; never looked up
     * @throws leads.ruleengine.decision.exception.FlowNotConfiguredException when no flow has this request class
     * @return every result key of the flow with its value ({@code null} when no rule gave one); read-only
     * @throws IllegalArgumentException when {@code provided} holds an undeclared key, a lookup key or a value
     *                                  of the wrong type
     */
    public Map<String, Object> execute(Object request, Map<String, ?> provided) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(provided, "provided");

        Long flowId = flowResolver.flowFor(request.getClass().getName());
        List<String> groups = flowResolver.groupsFor(flowId);

        DecisionOutput result = new DecisionOutput(flowResolver.resultKeysFor(flowId));
        if (groups.isEmpty()) {
            return result.values();     // inactive flow (or no active groups): no lookups, no rules, all keys null
        }

        RequiredData need = requiredDataResolver.forFlow(flowId);
        providedValidator.check(flowId, need.flowCode(), provided);

        List<LookupEntry> plan = plan(flowId, need);
        Map<String, Object> context = contextBuilder.build(request, plan, provided);
        // reserved key: generated rules only fire when it equals their own flow id (see DecisionDrlGenerator.FLOW_KEY)
        context.put(DecisionDrlGenerator.FLOW_KEY, String.valueOf(flowId));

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
        return result.values();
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
