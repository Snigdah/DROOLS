package leads.ruleengine.decision.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * A decision rule as the Rule Builder saves it ({@code SOURCE_JSON}), and the input the {@code DecisionDrlGenerator}
 * turns into DRL. <b>4.5.0: decision rules return a value.</b> A rule computes the value of exactly ONE result key
 * of its flow ({@code META_DECISION_FLOW_RESULT.RESULT_KEY}); a key is computed by one rule at most.
 *
 * <p>The value comes from an if / else-if / else chain: the first branch whose condition holds gives the value;
 * when none holds, {@link #otherwise} gives it; without {@code otherwise} the key stays {@code null}. A rule with
 * no branches and only {@code otherwise} is a direct calculation.</p>
 *
 * <pre>
 * {
 *   "ruleName": "Approved limit",
 *   "flow": "CARD_ISSUANCE",
 *   "agendaGroup": "OFFER",
 *   "resultKey": "approvedLimit",
 *   "branches": [
 *     { "when":  { "type":"CONDITION", "field":"cardOffer.tier", "operator":"==", "value":"PLATINUM" },
 *       "value": { "type":"OP", "op":"*",
 *                  "left":  { "type":"FIELD",   "field":"application.monthlyIncome" },
 *                  "right": { "type":"LITERAL", "value":3 } } },
 *     { "when":  { "type":"GROUP", "operator":"AND", "children":[ ... ] },
 *       "value": { "type":"FIELD", "field":"cardOffer.maxLimit" } }
 *   ],
 *   "otherwise": { "type":"LITERAL", "value":0 }
 * }
 * </pre>
 *
 * <p>Conditions ({@code when}) are the same tree as before (AND/OR to any depth, catalog fields, null guards).
 * Values are {@link ValueNode}s: a literal, a catalog field, an arithmetic operation, or - for a BOOLEAN key -
 * a condition. There is no salience and no block/allow outcome any more.</p>
 *
 * @author K M Farhat Snigdah
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class BuilderRuleSpec {

    public String ruleName;
    public String flow;
    public String agendaGroup;

    /** The META_DECISION_FLOW_RESULT key of the rule's flow this rule computes. */
    public String resultKey;

    /** if / else-if branches, in order; the first that holds gives the value. May be empty. */
    public List<Branch> branches = new ArrayList<>();

    /** The value when no branch holds (the "else"), or the whole rule when there are no branches. Optional. */
    public ValueNode otherwise;

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Branch {
        /** The branch condition: a condition tree (GROUP or CONDITION). */
        public ConditionNode when;
        /** The value the key gets when this branch is taken. */
        public ValueNode value;
    }
}
