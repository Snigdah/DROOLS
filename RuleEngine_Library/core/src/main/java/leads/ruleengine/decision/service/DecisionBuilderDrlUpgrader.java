package leads.ruleengine.decision.service;

import leads.ruleengine.decision.exception.RuleTypeException;
import leads.ruleengine.decision.dto.BuilderRuleSpec;
import leads.ruleengine.decision.lookup.DecisionLookupRegistry;
import leads.ruleengine.decision.model.DecisionDefinition;
import leads.ruleengine.decision.model.DecisionFlow;
import leads.ruleengine.decision.model.DecisionFlowResult;
import leads.ruleengine.decision.model.DecisionGroup;
import leads.ruleengine.decision.repository.DecisionDefinitionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps every BUILDER rule's DRL_TEXT in line with its SOURCE_JSON, the catalog and the lookup registry.
 *
 * <p>A builder rule's DRL depends on three inputs: SOURCE_JSON, the catalog paths, and the Java types of
 * the flow's keys (lookup return types, PROVIDED_TYPE). Types can change with a redeploy, so stored DRL is
 * not trusted across restarts: at startup (and on a full reload) every builder rule is regenerated in
 * memory and saved only when the text changed. This also performs the one-time 3.x to 4.0.0 conversion
 * (context class to context map).</p>
 *
 * <p><b>4.5.0:</b> the run also keeps {@code RESULT_ID} in line with the rule's {@code resultKey} (so a seed script
 * may leave it empty), and stops startup when two active rules compute the same key (4.5.2: several rules per key are
 * fine as long as only one of them is active). A pre-4.5.0 block/allow rule
 * has no {@code resultKey}: active, it stops startup with a message saying how to rewrite it.</p>
 *
 * <ul>
 *   <li>An <b>active</b> builder rule that cannot be generated (for example its root has no lookup row)
 *       stops startup, with every such rule listed.</li>
 *   <li>An inactive one is logged and left unchanged; activating it later regenerates it.</li>
 *   <li>4.5.6: a rule that only breaks the new type rules ({@code RuleTypeException}) is NOT a failure: it is logged
 *       as a WARN and generated as before, so upgrading the library never stops a service.</li>
 *   <li>Hand-written DRL rules are out of scope in 4.0.0: they are never changed, and an active one logs a
 *       WARN because it matches a context class that is never inserted, so it never fires.</li>
 * </ul>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class DecisionBuilderDrlUpgrader {

    private static final Logger log = LoggerFactory.getLogger(DecisionBuilderDrlUpgrader.class);

    private final DecisionDefinitionRepository ruleRepository;
    private final DecisionDrlGenerator drlGenerator;
    private final DecisionLookupRegistry lookupRegistry;

    public DecisionBuilderDrlUpgrader(DecisionDefinitionRepository ruleRepository, DecisionDrlGenerator drlGenerator,
                              DecisionLookupRegistry lookupRegistry) {
        this.ruleRepository = ruleRepository;
        this.drlGenerator = drlGenerator;
        this.lookupRegistry = lookupRegistry;
    }

    /**
     * Regenerate every builder rule; save the ones whose DRL changed.
     *
     * @throws IllegalStateException when an active builder rule cannot be generated
     */
    @Transactional
    public void regenerateAll() {
        int changed = 0;
        List<String> failures = new ArrayList<>();
        Map<Long, DecisionDefinition> keyOwners = new HashMap<>();
        // 4.5.2: only ACTIVE rules claim a key; any number of inactive rules may share it
        List<DecisionDefinition> rules = new ArrayList<>(ruleRepository.findAll());
        rules.sort(Comparator.comparing(r -> !r.isActive()));
        for (DecisionDefinition rule : rules) {
            if (!DecisionDefinition.SOURCE_BUILDER.equals(rule.getSourceType())) {
                if (rule.isActive()) {
                    log.warn("Rule {} ('{}') is hand-written DRL. DRL rules are not supported in 4.0.0 and never fire.",
                            rule.getId(), rule.getRuleName());
                }
                continue;
            }
            DecisionGroup group = rule.getGroup();
            DecisionFlow flow = group == null ? null : group.getFlow();
            if (flow == null || rule.getSourceJson() == null) {
                continue;
            }
            try {
                BuilderRuleSpec spec = drlGenerator.parse(rule.getSourceJson());
                DecisionFlowResult key = drlGenerator.resultKeyOf(spec, flow.getId(), flow.getFlowCode());
                DecisionDefinition owner = rule.isActive() ? keyOwners.putIfAbsent(key.getId(), rule) : null;
                if (owner != null) {
                    throw new IllegalStateException("result key '" + key.getResultKey() + "' is also computed by the "
                            + "active rule " + owner.getId() + " ('" + owner.getRuleName() + "'); only one rule per key "
                            + "may be active - switch one off");
                }
                String drl;
                try {
                    drl = drlGenerator.generate(spec, flow.getId(), flow.getFlowCode(),
                            lookupRegistry.typesFor(flow.getId()), group.getGroupCode(),
                            flow.getFlowCode() + "." + group.getGroupCode());
                } catch (RuleTypeException e) {
                    // 4.5.6: a stored rule that only breaks the new type rules keeps working - WARN, generate as before
                    log.warn("Rule {} ('{}', {}.{}) breaks the 4.5.6 type rules and is kept as it is: {} "
                                    + "Fix the rule in the builder - saving it again needs matching types.",
                            rule.getId(), rule.getRuleName(), flow.getFlowCode(), group.getGroupCode(), e.getMessage());
                    drl = drlGenerator.generate(spec, flow.getId(), flow.getFlowCode(),
                            lookupRegistry.typesFor(flow.getId()), group.getGroupCode(),
                            flow.getFlowCode() + "." + group.getGroupCode(), false);
                }
                boolean keyChanged = !key.getId().equals(rule.getResultId());
                if (!drl.equals(rule.getDrlText()) || keyChanged) {
                    rule.setDrlText(drl);
                    rule.setResultId(key.getId());
                    ruleRepository.save(rule);
                    changed++;
                }
            } catch (RuntimeException e) {
                if (rule.isActive()) {
                    failures.add("rule " + rule.getId() + " ('" + rule.getRuleName() + "', " + flow.getFlowCode()
                            + "." + group.getGroupCode() + "): " + e.getMessage());
                } else {
                    log.warn("Inactive builder rule {} ('{}') cannot be regenerated and is left unchanged: {}",
                            rule.getId(), rule.getRuleName(), e.getMessage());
                }
            }
        }
        if (!failures.isEmpty()) {
            throw new IllegalStateException(failures.size() + " active builder rule(s) cannot be generated:\n - "
                    + String.join("\n - ", failures));
        }
        if (changed > 0) {
            log.info("Regenerated DRL of {} builder rule(s).", changed);
        }
    }
}
