package leads.ruleengine.decision.lookup;

import org.springframework.beans.BeanUtils;
import org.springframework.util.ClassUtils;

import java.beans.PropertyDescriptor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.regex.Pattern;

/**
 * How one argument of a lookup method is built from the request (4.2.0). Computed once when the registry is
 * built, from one {@code META_DECISION_FLOW_LOOKUP_PARAM} row; applied on every request.
 *
 * <ul>
 *   <li><b>{@link Mode#DTO}</b> ({@code SOURCE_PROPERTY} empty): a new instance of the parameter type, filled by
 *       a {@link CopyPlan} (same-named request properties). Simple types cannot be DTOs.</li>
 *   <li><b>{@link Mode#VALUE}</b> ({@code SOURCE_PROPERTY} set): the value of one top-level request property,
 *       passed as it is. Its type must be assignable to the parameter type (primitive/wrapper pairs count as
 *       assignable); there is no conversion.</li>
 * </ul>
 *
 * <p>A primitive parameter in value mode cannot receive {@code null}: the request then fails with
 * {@link IllegalArgumentException} before the method is called, and the registry warns about it at startup.</p>
 *
 * @author K M Farhat Snigdah
 */
public final class ArgumentPlan {

    /** How the argument is filled. */
    public enum Mode { DTO, VALUE }

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final int position;
    private final Class<?> type;
    private final Mode mode;
    private final CopyPlan copyPlan;      // DTO mode only
    private final String sourceProperty;  // VALUE mode only
    private final Method read;            // VALUE mode only
    private final String requestName;     // for messages
    private final List<String> warnings;

    private ArgumentPlan(int position, Class<?> type, Mode mode, CopyPlan copyPlan, String sourceProperty,
                         Method read, String requestName, List<String> warnings) {
        this.position = position;
        this.type = type;
        this.mode = mode;
        this.copyPlan = copyPlan;
        this.sourceProperty = sourceProperty;
        this.read = read;
        this.requestName = requestName;
        this.warnings = List.copyOf(warnings);
    }

    /**
     * Plan one argument.
     *
     * @param position       1-based position in the method's parameter list
     * @param requestClass   the flow's request class
     * @param type           the declared parameter type
     * @param sourceProperty request property for value mode; null or blank for DTO mode
     * @throws IllegalArgumentException when the argument cannot be built from this request class
     */
    public static ArgumentPlan of(int position, Class<?> requestClass, Class<?> type, String sourceProperty) {
        String label = "parameter " + position + " (" + simpleName(type) + ")";
        if (sourceProperty == null || sourceProperty.isBlank()) {
            return dto(position, requestClass, type, label);
        }
        return value(position, requestClass, type, sourceProperty.trim(), label);
    }

    private static ArgumentPlan dto(int position, Class<?> requestClass, Class<?> type, String label) {
        if (BeanUtils.isSimpleValueType(type)) {
            throw new IllegalArgumentException(label + " is a simple type, not a DTO: set SOURCE_PROPERTY to the "
                    + requestClass.getSimpleName() + " property that supplies it.");
        }
        if (type.isInterface() || type.isArray() || Modifier.isAbstract(type.getModifiers())) {
            throw new IllegalArgumentException(label + " cannot be created as a DTO (interface, array or abstract "
                    + "class): set SOURCE_PROPERTY to pass a request property instead.");
        }
        CopyPlan plan;
        try {
            plan = CopyPlan.build(requestClass, type);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(label + ": " + e.getMessage());
        }
        List<String> warnings = plan.missing().stream()
                .map(m -> label + ": " + type.getSimpleName() + "." + m + " has no source in "
                        + requestClass.getSimpleName() + "; it stays null.")
                .toList();
        return new ArgumentPlan(position, type, Mode.DTO, plan, null, null, requestClass.getSimpleName(), warnings);
    }

    private static ArgumentPlan value(int position, Class<?> requestClass, Class<?> type, String property,
                                      String label) {
        if (!IDENTIFIER.matcher(property).matches()) {
            throw new IllegalArgumentException(label + ": SOURCE_PROPERTY \"" + property
                    + "\" must be one top-level property name (no dots or spaces).");
        }
        PropertyDescriptor source = BeanUtils.getPropertyDescriptor(requestClass, property);
        if (source == null || source.getReadMethod() == null) {
            throw new IllegalArgumentException(label + ": " + requestClass.getSimpleName()
                    + " has no readable property \"" + property + "\".");
        }
        Class<?> sourceType = source.getPropertyType();
        if (!ClassUtils.isAssignable(type, sourceType)) {
            throw new IllegalArgumentException(label + ": " + requestClass.getSimpleName() + "." + property + " is "
                    + simpleName(sourceType) + " and cannot be passed as " + simpleName(type) + " (no conversion).");
        }
        List<String> warnings = (type.isPrimitive() && !sourceType.isPrimitive())
                ? List.of(label + " is primitive: a null " + requestClass.getSimpleName() + "." + property
                        + " fails the request. Declare it as " + simpleName(ClassUtils.resolvePrimitiveIfNecessary(type))
                        + " to allow null.")
                : List.of();
        return new ArgumentPlan(position, type, Mode.VALUE, null, property, source.getReadMethod(),
                requestClass.getSimpleName(), warnings);
    }

    /** The argument for one call. */
    Object resolve(Object request, String flowCode, String root) throws ReflectiveOperationException {
        if (mode == Mode.DTO) {
            return copyPlan.apply(request);
        }
        Object value = read.invoke(request);
        if (value == null && type.isPrimitive()) {
            throw new IllegalArgumentException("Lookup '" + root + "' of flow " + flowCode + ": parameter "
                    + position + " (" + type.getName() + ") cannot be null, but " + requestName + "." + sourceProperty
                    + " is null.");
        }
        return value;
    }

    public int position() {
        return position;
    }

    public Class<?> type() {
        return type;
    }

    public Mode mode() {
        return mode;
    }

    /** Request property of value mode; null in DTO mode. */
    public String sourceProperty() {
        return sourceProperty;
    }

    /** Request properties this argument reads: the copied ones (DTO) or the single source property (value). */
    public List<String> readProperties() {
        return mode == Mode.DTO ? copyPlan.copied() : List.of(sourceProperty);
    }

    /** Non-fatal findings (a DTO property with no source, a primitive that cannot take null). */
    public List<String> warnings() {
        return warnings;
    }

    /** Copy plan of DTO mode; null in value mode. */
    public CopyPlan copyPlan() {
        return copyPlan;
    }

    static String simpleName(Class<?> type) {
        return type.isArray() ? type.getComponentType().getSimpleName() + "[]" : type.getSimpleName();
    }
}
