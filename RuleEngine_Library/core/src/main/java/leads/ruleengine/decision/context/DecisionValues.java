package leads.ruleengine.decision.context;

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
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Helpers the generated decision rules call to compute a value (4.5.0). Every method is null-safe: a missing value
 * gives {@code null}, never an exception, so a rule whose data is incomplete simply returns {@code null}.
 *
 * <ul>
 *   <li>{@link #read(Map, String, String)} - a catalog path on the context map, e.g. {@code cardOffer} +
 *       {@code maxLimit};</li>
 *   <li>{@link #add}, {@link #sub}, {@link #mul}, {@link #div} - arithmetic on numbers as {@code BigDecimal};
 *       division by zero gives {@code null};</li>
 *   <li>{@link #as(Object, String)} - converts the computed value to the result key's DATA_TYPE;</li>
 *   <li>{@link #like(Object, String, String)}, {@link #notLike(Object, String, String)} - the {@code LIKE} /
 *       {@code NOT_LIKE} condition operators (4.5.5): case-sensitive "contains" / "does not contain", no
 *       wildcards; both are {@code false} when the field is null.</li>
 * </ul>
 *
 * @author K M Farhat Snigdah
 */
public final class DecisionValues {

    /** Precision of a division (34 digits, IEEE 754R decimal128). */
    public static final MathContext DIVISION = MathContext.DECIMAL128;

    private static final Map<String, Member> ACCESSORS = new ConcurrentHashMap<>();

    private DecisionValues() {
    }

    // ---- reading the context -----------------------------------------------------------------

    /**
     * The value at {@code root.path} in the context map: {@code read(ctx, "holder", "riskBand.level")} is
     * {@code ctx.get("holder").getRiskBand().getLevel()}. {@code path} may be empty (the root value itself) and
     * may contain {@code !} null-safe markers, which are ignored: every step is null-safe here.
     */
    public static Object read(Map<?, ?> context, String root, String path) {
        return readFrom(context == null ? null : context.get(root), path);
    }

    /** The value at {@code path} under {@code root} (an empty path gives {@code root}); every step is null-safe. */
    static Object readFrom(Object root, String path) {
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

    /** One property of a bean: a getter ({@code getX} / {@code isX}), a record accessor {@code x()} or a public field. */
    static Object property(Object bean, String name) {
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
                    return publicMethod(pd.getReadMethod());
                }
            }
        } catch (IntrospectionException ignored) {
            // fall through to the accessor / field checks
        }
        try {
            Method m = type.getMethod(name);
            if (m.getReturnType() != void.class) {
                return publicMethod(m);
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

    /** A getter declared by a non-public class is invoked through its public interface/superclass declaration. */
    private static Method publicMethod(Method m) {
        if (Modifier.isPublic(m.getDeclaringClass().getModifiers())) {
            return m;
        }
        m.setAccessible(true);
        return m;
    }

    // ---- LIKE / NOT_LIKE (4.5.5) ------------------------------------------------------------

    /**
     * {@code root.path} contains {@code text}? A generated condition calls it with the context root, e.g.
     * {@code DecisionValues.like(this["transaction"], "remarks", "gift")}. Case-sensitive, no wildcards; a number is
     * matched as plain digits ({@code 150000.00} as {@code "150000"}), an enum by its name. {@code false} when the
     * value (or any step of the path) or {@code text} is null.
     *
     * @since 4.5.5
     */
    public static boolean like(Object root, String path, String text) {
        return like(readFrom(root, path), text);
    }

    /**
     * {@code root.path} does not contain {@code text}? {@code false} when the value or {@code text} is null, so a
     * missing value satisfies neither {@code LIKE} nor {@code NOT_LIKE}.
     *
     * @since 4.5.5
     */
    public static boolean notLike(Object root, String path, String text) {
        return notLike(readFrom(root, path), text);
    }

    /**
     * {@code value} (as text, see {@link #like(Object, String, String)}) contains {@code text}?
     *
     * @since 4.5.5
     */
    public static boolean like(Object value, String text) {
        String s = text(value);
        return s != null && text != null && s.contains(text);
    }

    /**
     * {@code value} (as text) does not contain {@code text}? {@code false} when either is null.
     *
     * @since 4.5.5
     */
    public static boolean notLike(Object value, String text) {
        String s = text(value);
        return s != null && text != null && !s.contains(text);
    }

    /**
     * Field-to-field LIKE (4.5.6): the text of {@code rootA.pathA} contains the text of {@code rootB.pathB}?
     * {@code false} when either value is null or the right one is empty (an empty text counts as missing data).
     *
     * @since 4.5.6
     */
    public static boolean likeField(Object rootA, String pathA, Object rootB, String pathB) {
        String a = text(readFrom(rootA, pathA));
        String b = text(readFrom(rootB, pathB));
        return a != null && b != null && !b.isEmpty() && a.contains(b);
    }

    /**
     * Field-to-field NOT_LIKE (4.5.6); {@code false} when either value is null or the right one is empty.
     *
     * @since 4.5.6
     */
    public static boolean notLikeField(Object rootA, String pathA, Object rootB, String pathB) {
        String a = text(readFrom(rootA, pathA));
        String b = text(readFrom(rootB, pathB));
        return a != null && b != null && !b.isEmpty() && !a.contains(b);
    }

    /** A value as text for LIKE: an enum its name, a number plain digits without trailing zeros, else toString. */
    static String text(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof CharSequence cs) {
            return cs.toString();
        }
        return (String) as(v, "STRING");
    }

    // ---- numbers -----------------------------------------------------------------------------

    /** A numeric literal of a generated rule. */
    public static BigDecimal num(String literal) {
        return new BigDecimal(literal);
    }

    public static BigDecimal add(Object a, Object b) {
        BigDecimal x = decimal(a);
        BigDecimal y = decimal(b);
        return x == null || y == null ? null : x.add(y);
    }

    public static BigDecimal sub(Object a, Object b) {
        BigDecimal x = decimal(a);
        BigDecimal y = decimal(b);
        return x == null || y == null ? null : x.subtract(y);
    }

    public static BigDecimal mul(Object a, Object b) {
        BigDecimal x = decimal(a);
        BigDecimal y = decimal(b);
        return x == null || y == null ? null : x.multiply(y);
    }

    /** {@code a / b} with 34 significant digits; {@code null} when an operand is null or {@code b} is zero. */
    public static BigDecimal div(Object a, Object b) {
        BigDecimal x = decimal(a);
        BigDecimal y = decimal(b);
        if (x == null || y == null || y.signum() == 0) {
            return null;
        }
        return x.divide(y, DIVISION);
    }

    /** Any number as {@code BigDecimal}; {@code null} for null, a non-number, NaN or infinity. */
    public static BigDecimal decimal(Object v) {
        if (v instanceof BigDecimal d) {
            return d;
        }
        if (v instanceof BigInteger i) {
            return new BigDecimal(i);
        }
        if (v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) {
            return BigDecimal.valueOf(((Number) v).longValue());
        }
        if (v instanceof Double || v instanceof Float) {
            double d = ((Number) v).doubleValue();
            return Double.isNaN(d) || Double.isInfinite(d) ? null : BigDecimal.valueOf(d);
        }
        if (v instanceof Number n) {
            try {
                return new BigDecimal(n.toString());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    // ---- conversion to the result key's data type -------------------------------------------

    /**
     * The value as the Java type of a DATA_TYPE: NUMBER {@code BigDecimal}, INTEGER {@code Integer}, LONG
     * {@code Long} (both rounded half-up to a whole number; {@code null} when out of range), DOUBLE {@code Double},
     * STRING {@code String} (an enum gives its name; 4.5.1: a number gives plain digits without trailing zeros, e.g.
     * {@code 150000.00} -> {@code "150000"}, {@code 1E+3} -> {@code "1000"}), BOOLEAN {@code Boolean}. {@code null} stays {@code null};
     * a value that cannot be converted gives {@code null}.
     */
    public static Object as(Object v, String dataType) {
        if (v == null || dataType == null) {
            return null;
        }
        switch (dataType) {
            case "NUMBER":
                return decimal(v);
            case "INTEGER": {
                BigDecimal whole = whole(v);
                if (whole == null || whole.compareTo(BigDecimal.valueOf(Integer.MIN_VALUE)) < 0
                        || whole.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
                    return null;
                }
                return whole.intValue();
            }
            case "LONG": {
                BigDecimal whole = whole(v);
                if (whole == null || whole.compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) < 0
                        || whole.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0) {
                    return null;
                }
                return whole.longValue();
            }
            case "DOUBLE": {
                BigDecimal d = decimal(v);
                return d == null ? null : d.doubleValue();
            }
            case "STRING":
                if (v instanceof Enum<?> e) {
                    return e.name();
                }
                if (v instanceof Number) {
                    // 4.5.1: a number written as text - plain digits, no exponent, no trailing zeros (150000.00 -> "150000")
                    BigDecimal d = decimal(v);
                    return d == null ? String.valueOf(v) : d.stripTrailingZeros().toPlainString();
                }
                return String.valueOf(v);
            case "BOOLEAN":
                if (v instanceof Boolean b) {
                    return b;
                }
                if (v instanceof String s && (s.equalsIgnoreCase("true") || s.equalsIgnoreCase("false"))) {
                    return Boolean.valueOf(s);
                }
                return null;
            default:
                return null;
        }
    }

    private static BigDecimal whole(Object v) {
        BigDecimal d = decimal(v);
        return d == null ? null : d.setScale(0, RoundingMode.HALF_UP);
    }
}
