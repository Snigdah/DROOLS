package leads.ruleengine.decision.exception;

/**
 * A decision rule wants a result key that another rule already computes (4.5.0: one key, one rule) -&gt; 409.
 *
 * @author K M Farhat Snigdah
 */
public class ResultKeyInUseException extends RuntimeException {

    public ResultKeyInUseException(String message) {
        super(message);
    }
}
