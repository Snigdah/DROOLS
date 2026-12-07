package leads.ruleengine.decision.exception;

/**
 * A DECISION_FLOW_LOOKUP or DECISION_FLOW_PROVIDED row cannot be deleted because an active builder rule of the flow still reads its key.
 * Maps to HTTP 409.
 *
 * @author K M Farhat Snigdah
 */
public class LookupInUseException extends RuntimeException {

    public LookupInUseException(String message) {
        super(message);
    }
}
