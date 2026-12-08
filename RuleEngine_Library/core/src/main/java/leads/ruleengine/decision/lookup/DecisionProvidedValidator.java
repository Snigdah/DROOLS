package leads.ruleengine.decision.lookup;

import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Checks the {@code provided} map of {@code execute(request, provided)} against the flow's provided rows.
 *
 * <ul>
 *   <li>declared key, value of the declared type (or null) - accepted;</li>
 *   <li>declared key, value of another type - {@link IllegalArgumentException};</li>
 *   <li>key of a lookup row - {@link IllegalArgumentException} (a key is either looked up or provided);</li>
 *   <li>key not declared in the flow - {@link IllegalArgumentException}.</li>
 * </ul>
 *
 * A declared key that is not passed is simply absent: rule conditions on it are false.
 *
 * @author K M Farhat Snigdah
 */
@Component
public class DecisionProvidedValidator {

    private final DecisionLookupRegistry registry;

    public DecisionProvidedValidator(DecisionLookupRegistry registry) {
        this.registry = registry;
    }

    public void check(Long flowId, String flowCode, Map<String, ?> provided) {
        if (provided.isEmpty()) {
            return;
        }
        FlowLookups fl = registry.forFlow(flowId);
        for (Map.Entry<String, ?> e : provided.entrySet()) {
            String key = e.getKey();
            Object value = e.getValue();
            ProvidedEntry declared = fl.provided().get(key);
            if (declared != null) {
                if (value != null && !declared.type().isInstance(value)) {
                    throw new IllegalArgumentException("Provided value \"" + key + "\" of flow " + flowCode + " must be a "
                            + declared.type().getName() + ", got " + value.getClass().getName() + ".");
                }
                continue;
            }
            if (fl.isLookupKey(key)) {
                throw new IllegalArgumentException("\"" + key + "\" is looked up by flow " + flowCode
                        + " and cannot be provided. Move its META_DECISION_FLOW_LOOKUP row to META_DECISION_FLOW_PROVIDED to pass it yourself.");
            }
            throw new IllegalArgumentException("\"" + key + "\" is not a provided value of flow " + flowCode
                    + ". Declared provided values: " + fl.provided().keySet() + ".");
        }
    }
}
