package leads.ruleengine.core.context;

import java.beans.BeanInfo;
import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Operators of the generated rules that are not plain Drools comparisons (4.5.5): {@code LIKE} and
 * {@code NOT_LIKE}.
 *
 * <p>{@code LIKE} means "contains": {@code transaction.remarks LIKE "gift"} is true when the remarks contain the text
 * {@code gift} anywhere. The match is case-sensitive and has no wildcards ({@code %} and {@code _} are ordinary
 * characters). {@code NOT_LIKE} is "does not contain".</p>
 *
 * <p>Null rule: when the field (or any step of its path) is {@code null}, <b>both</b> {@code like} and
 * {@code notLike} are {@code false} - missing data never satisfies a condition, the same as the other operators.</p>
 *
 * <p>Value as text: a text value as it is, an enum by its {@code name()}, a number as plain digits without trailing
 * zeros ({@code 10000} gives {@code "10000"}, {@code 150000.00} gives {@code "150000"}, {@code 1E+3} gives
 * {@code "1000"}).</p>
 *
 * <p>A generated rule calls it with the context root and the rest of the catalog path, so a nested
 * {@code a!.b} path is read null-safely here instead of inside the Drools constraint:</p>
 * <pre>
 *   (this["transaction"] != null &amp;&amp; RuleOps.like(this["transaction"], "remarks", "gift"))
 * </pre>
 *
 * @author K M Farhat Snigdah
 * @since 4.5.5
 */
public final class RuleOps {

    private static final Map<String, Member> ACCESSORS = new ConcurrentHashMap<>();

    private RuleOps() {
    }

    // ---- LIKE / NOT_LIKE ---------------------------------------------------------------------

    /** {@code root.path} contains {@code text}? {@code false} when the value or {@code text} is null. */
    public static boolean like(Object root, String path, String text) {
        return like(read(root, path), text);
    }

    /** {@code root.path} does not contain {@code text}? {@code false} when the value or {@code text} is null. */
    public static boolean notLike(Object root, String path, String text) {
        return notLike(read(root, path), text);
    }

    /** {@code value} (as text) contains {@code text}? {@code false} when either is null. */
    public static boolean like(Object value, String text) {
        String s = text(value);
        return s != null && text != null && s.contains(text);
    }

    /** {@code value} (as text) does not contain {@code text}? {@code false} when either is null. */
    public static boolean notLike(Object value, String text) {
        String s = text(value);
        return s != null && text != null && !s.contains(text);
    }

    /**
     * Field-to-field LIKE (4.5.6): the text of {@code rootA.pathA} contains the text of {@code rootB.pathB}?
     * {@code false} when either value is null or the right one is empty - an empty text would be "contained" in
     * every value, so it counts as missing data, like null.
     */
    public static boolean likeField(Object rootA, String pathA, Object rootB, String pathB) {
        String a = text(read(rootA, pathA));
        String b = text(read(rootB, pathB));
        return a != null && b != null && !b.isEmpty() && a.contains(b);
    }

    /** Field-to-field NOT_LIKE (4.5.6); {@code false} when either value is null or the right one is empty. */
    public static boolean notLikeField(Object rootA, String pathA, Object rootB, String pathB) {
        String a = text(read(rootA, pathA));
        String b = text(read(rootB, pathB));
        return a != null && b != null && !b.isEmpty() && !a.contains(b);
    }

    // ---- helpers -----------------------------------------------------------------------------

    /**
     * The value as text: {@code null} stays {@code null}, an enum gives its name, a number gives plain digits
     * without trailing zeros, anything else its {@code toString()}.
     */
    public static String text(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof CharSequence cs) {
            return cs.toString();
        }
        if (value instanceof Enum<?> e) {
            return e.name();
        }
        if (value instanceof Number n) {
            BigDecimal d = decimal(n);
            return d == null ? String.valueOf(n) : d.stripTrailingZeros().toPlainString();
        }
        return String.valueOf(value);
    }

    /**
     * The value at {@code path} under {@code root}: {@code read(txn, "card.type")} is
     * {@code txn.getCard().getType()}. An empty path gives {@code root} itself. {@code !} null-safe markers are
     * ignored: every step is null-safe here.
     */
    public static Object read(Object root, String path) {
        Object value = root;
        if (path == null || path.isEmpty()) {
            return value;
        }
        for (String raw : path.split("\\.")) {
            String name = raw.replace("!", "").trim();
            if (name.isEmpty()) {
                continue;
            }
            if (value == null) {
                return null;
            }
            value = property(value, name);
        }
        return value;
    }

    private static BigDecimal decimal(Number n) {
        if (n instanceof BigDecimal d) {
            return d;
        }
        if (n instanceof BigInteger i) {
            return new BigDecimal(i);
        }
        if (n instanceof Integer || n instanceof Long || n instanceof Short || n instanceof Byte) {
            return BigDecimal.valueOf(n.longValue());
        }
        if (n instanceof Double || n instanceof Float) {
            double d = n.doubleValue();
            return Double.isNaN(d) || Double.isInfinite(d) ? null : BigDecimal.valueOf(d);
        }
        try {
            return new BigDecimal(n.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** One property of a bean: a getter ({@code getX} / {@code isX}), a record accessor {@code x()} or a public field. */
    private static Object property(Object bean, String name) {
        Class<?> type = bean.getClass();
        Member m = ACCESSORS.computeIfAbsent(type.getName() + "#" + name, k -> accessor(type, name));
        try {
            if (m instanceof Method method) {
                return method.invoke(bean);
            }
            return ((Field) m).get(bean);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read property '" + name + "' of " + type.getName(), e);
        }
    }

    private static Member accessor(Class<?> type, String name) {
        try {
            BeanInfo info = Introspector.getBeanInfo(type);
            for (PropertyDescriptor pd : info.getPropertyDescriptors()) {
                if (pd.getName().equals(name) && pd.getReadMethod() != null) {
                    return accessible(pd.getReadMethod());
                }
            }
        } catch (IntrospectionException ignored) {
            // fall through to the accessor / field checks
        }
        try {
            Method m = type.getMethod(name);
            if (m.getReturnType() != void.class) {
                return accessible(m);
            }
        } catch (NoSuchMethodException ignored) {
            // no record-style accessor
        }
        try {
            Field f = type.getField(name);
            if (!Modifier.isStatic(f.getModifiers())) {
                return f;
            }
        } catch (NoSuchFieldException ignored) {
            // no public field
        }
        throw new IllegalStateException(type.getName() + " has no readable property '" + name + "'.");
    }

    /** A getter declared by a non-public class is made accessible so it can be invoked. */
    private static Method accessible(Method m) {
        if (!Modifier.isPublic(m.getDeclaringClass().getModifiers())) {
            m.setAccessible(true);
        }
        return m;
    }
}
