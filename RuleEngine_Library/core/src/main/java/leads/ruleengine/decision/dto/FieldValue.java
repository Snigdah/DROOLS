package leads.ruleengine.decision.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A catalog field read from the context: {@code { "type":"FIELD", "field":"cardOffer.maxLimit" }}. The field key
 * is resolved through {@code META_DECISION_FIELD_CATALOG.DRL_PATH}, exactly like a condition's field; a null anywhere
 * on the path gives {@code null}.
 *
 * @author K M Farhat Snigdah
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class FieldValue implements ValueNode {

    /** Field key from META_DECISION_FIELD_CATALOG. */
    public String field;
}
