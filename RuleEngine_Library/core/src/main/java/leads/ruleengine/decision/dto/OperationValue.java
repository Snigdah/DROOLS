package leads.ruleengine.decision.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Arithmetic on two numeric values: {@code { "type":"OP", "op":"*", "left":{...}, "right":{...} }}.
 * {@code op} is one of {@code + - * /}; operands may be literals, fields or further operations, so
 * {@code (a + b) * c} is an OP whose left operand is another OP. Computed as {@code BigDecimal}; a null operand or
 * a division by zero gives {@code null}.
 *
 * @author K M Farhat Snigdah
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class OperationValue implements ValueNode {

    /** {@code +}, {@code -}, {@code *} or {@code /}. */
    public String op;
    public ValueNode left;
    public ValueNode right;
}
