package leads.ruleengine.decision.service;

import leads.ruleengine.decision.exception.RuleTypeException;

import java.util.Set;

/**
 * Save-time type rules of a condition (4.5.6). The check uses the REAL Java type of each side (the lookup's return
 * type walked along the catalog path), not the catalog's DATA_TYPE, so a wrong catalog row is caught too.
 *
 * <pre>
 *  kind of a Java type
 *    NUMBER   BigDecimal, BigInteger, Integer, Long, Double, Float, Short, Byte and the primitives
 *    TEXT     String (any CharSequence), Character / char
 *    ENUM     any enum
 *    BOOLEAN  Boolean / boolean
 *    OTHER    anything else (dates, objects ...) - not checked, generated as before
 *
 *  operator              left kind           right side (literal value or valueField)
 *    &gt; &lt; &gt;= &lt;=          NUMBER              a number / a NUMBER field
 *    == !=               NUMBER              a number / a NUMBER field
 *    == !=               TEXT                a text / a TEXT field
 *    == !=               ENUM                a text (one of its constants) / a field of the SAME enum
 *    == !=               BOOLEAN             true / false / a BOOLEAN field
 *    LIKE NOT_LIKE       NUMBER, TEXT, ENUM  a non-empty text / a NUMBER, TEXT or ENUM field (4.5.5 / 4.5.6)
 *
 *  catalog DATA_TYPE must fit the Java kind (it decides how the builder shows and quotes the value)
 *    NUMBER kind   NUMBER, or BOOLEAN for a 1/0 flag stored as a number (e.g. product.drRes, "Yes (1), No (0)")
 *    TEXT kind     STRING or ENUM
 *    ENUM kind     ENUM or STRING
 *    BOOLEAN kind  BOOLEAN
 * </pre>
 *
 * <p>Every violation throws a {@link RuleTypeException} naming the condition, both sides and their kinds.</p>
 *
 * @author K M Farhat Snigdah
 * @since 4.5.6
 */
final class ConditionTypes {

    /** Kind of a value, for the type rules above. */
    enum Kind { NUMBER, TEXT, ENUM, BOOLEAN, OTHER }

    private static final Set<String> ORDER_OPS = Set.of(">", "<", ">=", "<=");

    private ConditionTypes() {
    }

    static Kind kindOf(Class<?> t) {
        if (t == null) {
            return Kind.OTHER;
        }
        if (Number.class.isAssignableFrom(t) || t == int.class || t == long.class || t == double.class
                || t == float.class || t == short.class || t == byte.class) {
            return Kind.NUMBER;
        }
        if (t == Boolean.class || t == boolean.class) {
            return Kind.BOOLEAN;
        }
        if (t.isEnum()) {
            return Kind.ENUM;
        }
        if (CharSequence.class.isAssignableFrom(t) || t == Character.class || t == char.class) {
            return Kind.TEXT;
        }
        return Kind.OTHER;
    }

    /** "a number (BigDecimal)", "a text (String)", "an enum (CardType)", "true/false (Boolean)". */
    static String describe(Class<?> t) {
        String n = t == null ? "unknown" : t.getSimpleName();
        return switch (kindOf(t)) {
            case NUMBER -> "a number (" + n + ")";
            case TEXT -> "a text (" + n + ")";
            case ENUM -> "an enum (" + n + ")";
            case BOOLEAN -> "true/false (" + n + ")";
            case OTHER -> "an object (" + n + ")";
        };
    }

    /**
     * A condition against a literal value. {@code catalogType} is the field's DATA_TYPE (may be null when the
     * field is not in the catalog). LIKE / NOT_LIKE literals are checked by the generator itself.
     */
    static void checkLiteral(String fieldKey, Class<?> type, String catalogType, String op, Object value) {
        Kind k = kindOf(type);
        if (k == Kind.OTHER) {
            return;                                   // dates, objects: unchanged behaviour, not checked
        }
        checkCatalog(fieldKey, type, catalogType);
        String cond = "Condition \"" + fieldKey + " " + op + " " + show(value) + "\": ";
        checkOperator(cond, fieldKey, type, op);
        switch (k) {
            case NUMBER -> {
                if (!(value instanceof Number) && !(value instanceof String s && isNumber(s))) {
                    throw new RuleTypeException(cond + fieldKey + " is " + describe(type) + ", so the value must be a "
                            + "number, not " + show(value) + ".");
                }
            }
            case BOOLEAN -> {
                if (!(value instanceof Boolean) && !(value instanceof String s
                        && (s.equalsIgnoreCase("true") || s.equalsIgnoreCase("false")))) {
                    throw new RuleTypeException(cond + fieldKey + " is " + describe(type) + ", so the value must be "
                            + "true or false, not " + show(value) + ".");
                }
            }
            case TEXT -> {
                if (!(value instanceof String) && !(value instanceof Number)) {
                    throw new RuleTypeException(cond + fieldKey + " is " + describe(type) + ", so the value must be "
                            + "a text, not " + show(value) + ".");
                }
            }
            case ENUM -> {
                if (!(value instanceof String s) || !isConstant(type, s)) {
                    throw new RuleTypeException(cond + fieldKey + " is " + describe(type) + ", so the value must be "
                            + "one of " + constants(type) + ", not " + show(value) + ".");
                }
            }
            default -> {
            }
        }
    }

    /** A field-to-field condition ({@code valueField}). */
    static void checkFields(String leftKey, Class<?> left, String leftCatalogType, String op,
                            String rightKey, Class<?> right, String rightCatalogType) {
        Kind l = kindOf(left);
        Kind r = kindOf(right);
        if (l == Kind.OTHER && r == Kind.OTHER) {
            return;                                   // two objects / dates: not checked, as before
        }
        checkCatalog(leftKey, left, leftCatalogType);
        checkCatalog(rightKey, right, rightCatalogType);
        String cond = "Condition \"" + leftKey + " " + op + " " + rightKey + "\": ";
        if (isLike(op)) {
            if (!likeable(l) || !likeable(r)) {
                throw new RuleTypeException(cond + op + " needs text, enum or number fields on both sides, but "
                        + leftKey + " is " + describe(left) + " and " + rightKey + " is " + describe(right) + ".");
            }
            return;
        }
        checkOperator(cond, leftKey, left, op);
        boolean same = l == r && (l != Kind.ENUM || left.equals(right));
        if (!same) {
            throw new RuleTypeException(cond + leftKey + " is " + describe(left) + " but " + rightKey + " is "
                    + describe(right) + " - both sides must be the same kind (number with number, text with text, "
                    + "true/false with true/false, an enum with the same enum).");
        }
    }

    // ---- helpers -------------------------------------------------------------------------------

    private static void checkOperator(String cond, String fieldKey, Class<?> type, String op) {
        Kind k = kindOf(type);
        if (ORDER_OPS.contains(op) && k != Kind.NUMBER) {
            throw new RuleTypeException(cond + op + " needs numbers, but " + fieldKey + " is " + describe(type)
                    + ". Use == or != (or LIKE / NOT_LIKE for a text).");
        }
    }

    /** The catalog DATA_TYPE must fit the Java kind; otherwise the builder shows and quotes the value wrongly. */
    static void checkCatalog(String fieldKey, Class<?> type, String catalogType) {
        if (catalogType == null) {
            return;
        }
        String dt = catalogType.trim().toUpperCase();
        boolean ok = switch (kindOf(type)) {
            case NUMBER -> dt.equals("NUMBER") || dt.equals("BOOLEAN");
            case TEXT, ENUM -> dt.equals("STRING") || dt.equals("ENUM");
            case BOOLEAN -> dt.equals("BOOLEAN");
            case OTHER -> true;
        };
        if (!ok) {
            throw new RuleTypeException("Field \"" + fieldKey + "\" has DATA_TYPE " + dt + " in the field catalog, but "
                    + "its Java property is " + describe(type) + ". Fix the catalog row: " + expected(type) + ".");
        }
    }

    private static String expected(Class<?> type) {
        return switch (kindOf(type)) {
            case NUMBER -> "DATA_TYPE NUMBER (or BOOLEAN for a 1/0 flag)";
            case TEXT -> "DATA_TYPE STRING (or ENUM with ALLOWED_VALUES)";
            case ENUM -> "DATA_TYPE ENUM with ALLOWED_VALUES " + constants(type);
            case BOOLEAN -> "DATA_TYPE BOOLEAN";
            case OTHER -> "any DATA_TYPE";
        };
    }

    static boolean isLike(String op) {
        return "LIKE".equals(op) || "NOT_LIKE".equals(op);
    }

    private static boolean likeable(Kind k) {
        return k == Kind.NUMBER || k == Kind.TEXT || k == Kind.ENUM;
    }

    private static boolean isNumber(String s) {
        try {
            new java.math.BigDecimal(s.trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean isConstant(Class<?> enumType, String name) {
        for (Object c : enumType.getEnumConstants()) {
            if (((Enum<?>) c).name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static String constants(Class<?> enumType) {
        StringBuilder sb = new StringBuilder();
        for (Object c : enumType.getEnumConstants()) {
            sb.append(sb.length() == 0 ? "" : ", ").append(((Enum<?>) c).name());
        }
        return "[" + sb + "]";
    }

    private static String show(Object v) {
        if (v == null) {
            return "(empty)";
        }
        return v instanceof String s ? "\"" + s + "\"" : String.valueOf(v);
    }
}
