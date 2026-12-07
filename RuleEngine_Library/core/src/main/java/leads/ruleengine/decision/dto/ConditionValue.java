package leads.ruleengine.decision.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A condition used as a value, for BOOLEAN result keys only:
 * {@code { "type":"CONDITION", "condition": { "type":"GROUP", "operator":"AND", "children":[...] } }} gives
 * {@code true} when the condition holds and {@code false} when it does not (also when its data is missing).
 *
 * @author K M Farhat Snigdah
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConditionValue implements ValueNode {

    /** The condition tree (GROUP or CONDITION), the same shape as a branch's {@code when}. */
    public ConditionNode condition;
}
