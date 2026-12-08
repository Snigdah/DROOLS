package leads.ruleengine.decision.service;

import leads.ruleengine.decision.exception.ResultKeyInUseException;
import leads.ruleengine.decision.model.DecisionDefinition;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 4.5.2: a result key ({@code META_DECISION_FLOW_RESULT}) may have several rules, but only ONE of them may be active -
 * the others are kept switched off (an older version, an alternative). Two active rules writing one key would make
 * the result depend on firing order, so the library refuses that state everywhere it can arise:
 * <ul>
 *   <li>saving a new rule (it starts active), activating a rule - directly or submitted for approval
 *       ({@link DecisionRuleAdminService}, HTTP 409);</li>
 *   <li>the final approval of a change set ({@code DecisionApprovalProcessor}): two sets submitted while both were
 *       valid cannot both be approved - the second approval is rolled back;</li>
 *   <li>startup / full reload ({@link DecisionBuilderDrlUpgrader}): rows changed with SQL.</li>
 * </ul>
 *
 * @author K M Farhat Snigdah
 */
public final class DecisionResultKeys {

    private DecisionResultKeys() {
    }

    /**
     * Rejects a rule set in which two ACTIVE rules compute the same result key. Inactive rules and rules without a
     * key ({@code RESULT_ID} null) are ignored.
     *
     * @throws ResultKeyInUseException naming every key that has more than one active rule
     */
    public static void checkOneActivePerKey(Collection<DecisionDefinition> rules) {
        Map<Long, List<DecisionDefinition>> activeByKey = new HashMap<>();
        for (DecisionDefinition r : rules) {
            if (r != null && r.isActive() && r.getResultId() != null) {
                activeByKey.computeIfAbsent(r.getResultId(), k -> new ArrayList<>()).add(r);
            }
        }
        List<String> clashes = new ArrayList<>();
        activeByKey.entrySet().stream()
                .filter(e -> e.getValue().size() > 1)
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> clashes.add("result key " + e.getKey() + " has " + e.getValue().size()
                        + " active rules: " + names(e.getValue())));
        if (!clashes.isEmpty()) {
            throw new ResultKeyInUseException("Only one rule per result key may be active - "
                    + String.join("; ", clashes) + ". Switch the others off first.");
        }
    }

    private static String names(List<DecisionDefinition> rules) {
        List<String> out = new ArrayList<>();
        for (DecisionDefinition r : rules) {
            out.add("'" + r.getRuleName() + "'" + (r.getId() == null ? " (new)" : " (id " + r.getId() + ")"));
        }
        return String.join(", ", out);
    }
}
