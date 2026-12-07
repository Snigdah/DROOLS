package leads.ruleengine.decision.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A fixed value: {@code { "type":"LITERAL", "value": 3 }}, {@code "PLATINUM"}, {@code true} or {@code null}.
 *
 * @author K M Farhat Snigdah
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class LiteralValue implements ValueNode {

    /** A JSON number, string, boolean or null. */
    public Object value;
}
