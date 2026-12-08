package leads.ruleengine.decision.context;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The values one decision run returns (4.5.0), owned by the library and exposed to the rules as the Drools global
 * {@code result}.
 *
 * <p>{@code DecisionExecutionService} creates one per call with every result key of the flow
 * ({@code META_DECISION_FLOW_RESULT}) set to {@code null}; each generated rule sets the one key it computes with
 * {@link #set(String, Object)}; {@code execute(..)} returns {@link #values()}.</p>
 *
 * @author K M Farhat Snigdah
 */
public class DecisionOutput {

    private final Map<String, Object> values = new LinkedHashMap<>();

    /** @param keys the flow's result keys, in order; each starts as {@code null} */
    public DecisionOutput(Collection<String> keys) {
        for (String k : keys) {
            values.put(k, null);
        }
    }

    /** Called by a generated rule: the value of {@code key}, already converted to the key's data type. */
    public void set(String key, Object value) {
        values.put(key, value);
    }

    /** The current value of a key ({@code null} when not set). */
    public Object get(String key) {
        return values.get(key);
    }

    /** Every result key with its value (null when no rule gave one), in key order. Read-only. */
    public Map<String, Object> values() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    @Override
    public String toString() {
        return "DecisionOutput" + values;
    }
}
