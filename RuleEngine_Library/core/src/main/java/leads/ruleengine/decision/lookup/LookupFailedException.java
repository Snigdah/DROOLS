package leads.ruleengine.decision.lookup;

/**
 * A lookup method threw a checked exception (or could not be called at all). Runtime exceptions thrown by
 * a lookup are rethrown unchanged instead, so for example a {@code ResponseStatusException(422)} keeps its
 * status.
 *
 * @author K M Farhat Snigdah
 */
public class LookupFailedException extends RuntimeException {

    private final String flowCode;
    private final String root;

    public LookupFailedException(String flowCode, String root, Throwable cause) {
        super("Lookup '" + root + "' of flow " + flowCode + " failed: " + cause, cause);
        this.flowCode = flowCode;
        this.root = root;
    }

    public String getFlowCode() {
        return flowCode;
    }

    public String getRoot() {
        return root;
    }
}
