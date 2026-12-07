package leads.ruleengine.decision.dto;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * The value side of a decision rule (4.5.0): what a branch returns into the rule's result key.
 * <ul>
 *   <li>{@link LiteralValue}   - {@code "type":"LITERAL"}   a fixed number, text or true/false</li>
 *   <li>{@link FieldValue}     - {@code "type":"FIELD"}     a catalog field read from the context</li>
 *   <li>{@link OperationValue} - {@code "type":"OP"}        {@code + - * /} of two values, nested to any depth
 *       (brackets are the nesting)</li>
 *   <li>{@link ConditionValue} - {@code "type":"CONDITION"} a condition tree; {@code true} when it holds, else
 *       {@code false} (BOOLEAN keys only)</li>
 * </ul>
 * A value that cannot be computed (a field is null, division by zero) is {@code null}; it never fails the request.
 *
 * @author K M Farhat Snigdah
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = LiteralValue.class, name = "LITERAL"),
        @JsonSubTypes.Type(value = FieldValue.class, name = "FIELD"),
        @JsonSubTypes.Type(value = OperationValue.class, name = "OP"),
        @JsonSubTypes.Type(value = ConditionValue.class, name = "CONDITION")
})
public interface ValueNode {
}
