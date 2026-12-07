package leads.ruleengine.decision.lookup;

import org.springframework.beans.BeanUtils;
import org.springframework.util.ClassUtils;

import java.beans.PropertyDescriptor;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * How one parameter DTO is filled from the request: every writable DTO property whose name matches a
 * readable request property is copied. Computed once when the registry is built; applied per request.
 *
 * <p>Rules (see the design document, 4.4):</p>
 * <ul>
 *   <li>same name, assignable type (including primitive / wrapper) - copied;</li>
 *   <li>same name, incompatible type - the plan cannot be built ({@link IllegalArgumentException});</li>
 *   <li>DTO property with no match in the request - reported in {@link #missing()}, stays null/default;</li>
 *   <li>request property with no match in the DTO - ignored.</li>
 * </ul>
 *
 * <p>Copies are shallow: nested objects are shared with the request.</p>
 *
 * @author K M Farhat Snigdah
 */
public final class CopyPlan {

    private record Pair(String name, Method read, Method write, boolean primitiveTarget) {
    }

    private final Class<?> dtoClass;
    private final Constructor<?> constructor;
    private final List<Pair> pairs;
    private final List<String> missing;

    private CopyPlan(Class<?> dtoClass, Constructor<?> constructor, List<Pair> pairs, List<String> missing) {
        this.dtoClass = dtoClass;
        this.constructor = constructor;
        this.pairs = List.copyOf(pairs);
        this.missing = List.copyOf(missing);
    }

    /**
     * Build the plan from {@code requestClass} to {@code dtoClass}.
     *
     * @throws IllegalArgumentException when the DTO has no public no-arg constructor, or a same-named
     *                                  property has an incompatible type
     */
    public static CopyPlan build(Class<?> requestClass, Class<?> dtoClass) {
        Constructor<?> constructor;
        try {
            constructor = dtoClass.getConstructor();
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException(dtoClass.getSimpleName() + " needs a public no-arg constructor.");
        }

        List<Pair> pairs = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (PropertyDescriptor target : BeanUtils.getPropertyDescriptors(dtoClass)) {
            Method write = target.getWriteMethod();
            if (write == null) {
                continue;
            }
            String name = target.getName();
            PropertyDescriptor source = BeanUtils.getPropertyDescriptor(requestClass, name);
            if (source == null || source.getReadMethod() == null) {
                missing.add(name);
                continue;
            }
            Class<?> targetType = target.getPropertyType();
            Class<?> sourceType = source.getPropertyType();
            if (!ClassUtils.isAssignable(targetType, sourceType)) {
                throw new IllegalArgumentException("Property '" + name + "': " + requestClass.getSimpleName() + " has "
                        + sourceType.getSimpleName() + ", " + dtoClass.getSimpleName() + " has "
                        + targetType.getSimpleName() + ". Types must match (no conversion).");
            }
            pairs.add(new Pair(name, source.getReadMethod(), write, targetType.isPrimitive()));
        }
        return new CopyPlan(dtoClass, constructor, pairs, missing);
    }

    /** A new DTO with every planned property copied from {@code request}. */
    public Object apply(Object request) throws ReflectiveOperationException {
        Object dto = constructor.newInstance();
        for (Pair p : pairs) {
            Object value = p.read().invoke(request);
            if (value == null && p.primitiveTarget()) {
                continue;   // a null source leaves a primitive at its default
            }
            p.write().invoke(dto, value);
        }
        return dto;
    }

    /** Names of the copied properties (for the admin view). */
    public List<String> copied() {
        return pairs.stream().map(Pair::name).toList();
    }

    /** DTO properties with no source in the request; they stay null / default. */
    public List<String> missing() {
        return missing;
    }

    public Class<?> dtoClass() {
        return dtoClass;
    }

    /** Unwraps an {@link InvocationTargetException} thrown by {@link #apply(Object)}. */
    static Throwable cause(ReflectiveOperationException e) {
        return e instanceof InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : e;
    }
}
