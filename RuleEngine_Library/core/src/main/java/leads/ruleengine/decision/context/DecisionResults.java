package leads.ruleengine.decision.context;

import org.springframework.beans.BeanUtils;
import org.springframework.util.ClassUtils;

import java.beans.PropertyDescriptor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Objects;

/**
 * Copies the result map of {@code decisionEngine.execute(..)} into a plain Java object of the service, so the
 * service does not cast every value by hand.
 *
 * <pre>
 *   Map&lt;String, Object&gt; out = decisionEngine.execute(request);
 *
 *   CardDecision d = DecisionResults.fill(out, new CardDecision());   // into an object you already have
 *   CardDecision d = DecisionResults.to(out, CardDecision.class);     // or let the library create it
 * </pre>
 *
 * <p>Matching is by name, like the request-to-DTO copy of the lookups: a result key {@code approvedLimit} fills
 * the writable property {@code approvedLimit} (setter {@code setApprovedLimit}).</p>
 * <ul>
 *   <li><b>Key and property match</b> - the value is set, also when it is {@code null} (the decision gave no
 *       value). A {@code null} is not set into a primitive property ({@code int}, {@code boolean}); it keeps its
 *       default. Prefer wrapper types ({@code Integer}, {@code Boolean}).</li>
 *   <li><b>A key with no property</b> - ignored. New result keys therefore never break the service.</li>
 *   <li><b>A property with no key</b> - left as it is.</li>
 *   <li><b>Key and property match but the types do not</b> - {@link IllegalArgumentException} naming both
 *       types. There is no conversion: declare the property with the Java type of the key's DATA_TYPE
 *       (NUMBER {@code BigDecimal}, INTEGER {@code Integer}, LONG {@code Long}, DOUBLE {@code Double},
 *       STRING {@code String}, BOOLEAN {@code Boolean}). A primitive / wrapper pair counts as matching.</li>
 * </ul>
 *
 * <p>Stateless and thread-safe. Property lookups are cached by Spring's {@code BeanUtils}.</p>
 *
 * @author K M Farhat Snigdah
 * @since 4.5.3
 */
public final class DecisionResults {

    private DecisionResults() {
    }

    /**
     * Sets every writable property of {@code target} whose name is a key of {@code result}.
     *
     * @param result the map returned by {@code decisionEngine.execute(..)}
     * @param target the object to fill (a JavaBean with setters)
     * @param <T>    the target type
     * @return {@code target}, for chaining
     * @throws IllegalArgumentException when a matching property cannot hold the key's value type
     */
    public static <T> T fill(Map<String, ?> result, T target) {
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(target, "target");
        Class<?> type = target.getClass();

        for (PropertyDescriptor pd : BeanUtils.getPropertyDescriptors(type)) {
            // Step 1: only writable properties whose name is a result key take part.
            Method write = pd.getWriteMethod();
            if (write == null || !result.containsKey(pd.getName())) {
                continue;
            }
            Object value = result.get(pd.getName());
            Class<?> propertyType = pd.getPropertyType();

            // Step 2: a null value is set as null - except into a primitive, which keeps its default.
            if (value == null && propertyType.isPrimitive()) {
                continue;
            }

            // Step 3: the value must fit the property as it is; there is no conversion.
            if (value != null && !ClassUtils.isAssignableValue(propertyType, value)) {
                throw new IllegalArgumentException("Result key '" + pd.getName() + "' is a "
                        + value.getClass().getSimpleName() + ", but " + type.getSimpleName() + "." + pd.getName()
                        + " is " + propertyType.getSimpleName() + ". Declare the property as "
                        + value.getClass().getSimpleName() + " (no conversion).");
            }
            invoke(write, target, value, pd.getName());
        }
        return target;
    }

    /**
     * Creates a new {@code type} with its public no-argument constructor and {@linkplain #fill fills} it.
     *
     * @param result the map returned by {@code decisionEngine.execute(..)}
     * @param type   a JavaBean class with a public no-argument constructor and setters
     * @param <T>    the target type
     * @return the new, filled object
     * @throws IllegalArgumentException when the class cannot be created or a matching property has another type
     */
    public static <T> T to(Map<String, ?> result, Class<T> type) {
        Objects.requireNonNull(type, "type");
        T target;
        try {
            target = BeanUtils.instantiateClass(type);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(type.getSimpleName() + " needs a public no-arg constructor.", e);
        }
        return fill(result, target);
    }

    private static void invoke(Method write, Object target, Object value, String name) {
        try {
            if (!write.canAccess(target)) {
                write.setAccessible(true);   // a public setter of a non-public class
            }
            write.invoke(target, value);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new IllegalStateException("Setter of '" + name + "' threw: " + cause, cause);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Setter of '" + name + "' is not accessible.", e);
        }
    }
}
