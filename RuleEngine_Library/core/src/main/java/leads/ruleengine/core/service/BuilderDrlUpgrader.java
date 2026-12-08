package leads.ruleengine.core.service;

import leads.ruleengine.core.exception.RuleTypeException;
import leads.ruleengine.core.lookup.LookupRegistry;
import leads.ruleengine.core.model.RuleDefinition;
import leads.ruleengine.core.model.RuleFlow;
import leads.ruleengine.core.model.RuleGroup;
import leads.ruleengine.core.repository.RuleDefinitionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps every BUILDER rule's DRL_TEXT in line with its SOURCE_JSON, the catalog and the lookup registry.
 *
 * <p>A builder rule's DRL depends on three inputs: SOURCE_JSON, the catalog paths, and the Java types of
 * the flow's keys (lookup return types, PROVIDED_TYPE). Types can change with a redeploy, so stored DRL is
 * not trusted across restarts: at startup (and on a full reload) every builder rule is regenerated in
 * memory and saved only when the text changed. This also performs the one-time 3.x to 4.0.0 conversion
 * (context class to context map).</p>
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
public class BuilderDrlUpgrader {

    private static final Logger log = LoggerFactory.getLogger(BuilderDrlUpgrader.class);

    private final RuleDefinitionRepository ruleRepository;
    private final RuleDrlGenerator drlGenerator;
    private final LookupRegistry lookupRegistry;

    public BuilderDrlUpgrader(RuleDefinitionRepository ruleRepository, RuleDrlGenerator drlGenerator,
                              LookupRegistry lookupRegistry) {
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
        for (RuleDefinition rule : ruleRepository.findAll()) {
            if (!RuleDefinition.SOURCE_BUILDER.equals(rule.getSourceType())) {
                if (rule.isActive()) {
                    log.warn("Rule {} ('{}') is hand-written DRL. DRL rules are not supported in 4.0.0 and never fire.",
                            rule.getId(), rule.getRuleName());
                }
                continue;
            }
            RuleGroup group = rule.getGroup();
            RuleFlow flow = group == null ? null : group.getFlow();
            if (flow == null || rule.getSourceJson() == null) {
                continue;
            }
            try {
                String drl = generate(rule, group, flow);
                if (!drl.equals(rule.getDrlText())) {
                    rule.setDrlText(drl);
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

    /**
     * 4.5.6: a stored rule that breaks the new type rules ({@link RuleTypeException}) does NOT stop startup: it is
     * logged as a WARN and generated as before (without the type check) - the DRL is the same, so nothing is
     * rewritten. Saving or switching on that rule later needs the types fixed (HTTP 400 with the same message).
     */
    private String generate(RuleDefinition rule, RuleGroup group, RuleFlow flow) {
        try {
            return generate(rule, group, flow, true);
        } catch (RuleTypeException e) {
            log.warn("Rule {} ('{}', {}.{}) breaks the 4.5.6 type rules and is kept as it is: {} "
                            + "Fix the rule in the builder - saving it again needs matching types.",
                    rule.getId(), rule.getRuleName(), flow.getFlowCode(), group.getGroupCode(), e.getMessage());
            return generate(rule, group, flow, false);
        }
    }

    private String generate(RuleDefinition rule, RuleGroup group, RuleFlow flow, boolean checkTypes) {
        return drlGenerator.fromJson(rule.getSourceJson(), flow.getId(), flow.getFlowCode(),
                lookupRegistry.typesFor(flow.getId()), group.getGroupCode(),
                flow.getFlowCode() + "." + group.getGroupCode(), checkTypes);
    }
}
