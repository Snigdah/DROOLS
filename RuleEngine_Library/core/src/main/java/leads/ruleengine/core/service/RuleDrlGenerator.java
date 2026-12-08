package leads.ruleengine.core.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import leads.ruleengine.core.context.RuleOps;
import leads.ruleengine.core.dto.BuilderRuleSpec;
import leads.ruleengine.core.dto.ConditionGroup;
import leads.ruleengine.core.dto.ConditionLeaf;
import leads.ruleengine.core.dto.ConditionNode;
import leads.ruleengine.core.exception.RuleCompilationException;
import leads.ruleengine.core.exception.RuleTypeException;
import leads.ruleengine.core.model.RuleFieldCatalog;
import leads.ruleengine.core.repository.RuleFieldCatalogRepository;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.beans.PropertyDescriptor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Turns a Visual Rule Builder spec (SOURCE_JSON) into executable DRL (DRL_TEXT).
 *
 * <p><b>4.0.0 - map context.</b> The rule session's only fact is a {@code java.util.Map} from key
 * (TARGET_NAME of META_RULE_FLOW_LOOKUP / META_RULE_FLOW_PROVIDED) to value. Every catalog path is therefore translated into a map read with
 * a typed cast, using the Java type the lookup registry knows for that key (a lookup method's return type,
 * or META_RULE_FLOW_PROVIDED.PROVIDED_TYPE):</p>
 * <pre>
 *   catalog drlPath  userLimit!.limit
 *   generated        ((com.x.UserLimit) this["userLimit"]).limit
 *   guard            this["userLimit"] != null
 * </pre>
 *
 * <p>Every leaf is {@code (guards &amp;&amp; comparison)}. The {@code otherwise} branch applies De Morgan to
 * groups and operators but keeps the guards, so missing data makes a leaf false in both branches - the same
 * behaviour as the 3.0.2 {@code !.} null-safe paths.</p>
 *
 * <p>Every rule's pattern starts with {@code this["#flow"] == "<flowId>"} ({@link #FLOW_KEY}), so a rule
 * only fires for requests of its own flow.</p>
 *
 * <p>Before emitting DRL, every path is walked on the Java types (each segment must have a public getter),
 * so a misspelt property is rejected with a readable message at save time.</p>
 *
 * <p><b>4.5.5 - LIKE / NOT_LIKE.</b> Besides {@code > < >= <= == !=} a condition may use {@code LIKE}
 * ("contains", case-sensitive, no wildcards) and {@code NOT_LIKE} ("does not contain") on a text, enum or number
 * field against a non-empty literal. They are generated as a call to the null-safe {@link RuleOps} helper, e.g.
 * {@code (this["transaction"] != null &amp;&amp; RuleOps.like(this["transaction"], "remarks", "gift"))}; a null field makes
 * both false. The {@code otherwise} branch swaps {@code LIKE} and {@code NOT_LIKE}.</p>
 *
 * <p><b>4.5.6 - type rules.</b> Every condition is checked against the REAL Java types (see {@link ConditionTypes}):
 * both sides of a field-to-field condition must be the same kind (number / text / the same enum / true-false), a
 * literal must fit the field, {@code > < >= <=} need numbers, and the catalog DATA_TYPE must fit the Java property.
 * A violation is a {@link RuleTypeException} (HTTP 400) with a message naming the condition. LIKE / NOT_LIKE may
 * also compare with another field ({@code RuleOps.likeField}). Rules that are already stored are regenerated with
 * {@code checkTypes = false} when the check fails (startup, reload, group rename), so an upgrade never stops a
 * service; see {@link BuilderDrlUpgrader}.</p>
 *
 * <p>Unchanged from 3.x: the recursive AND/OR walk with parentheses per group, ENUM/STRING quoting, the
 * qualified rule name {@code FLOW.GROUP::name}, agenda group, salience and the {@code result.block/allow}
 * outcome.</p>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class RuleDrlGenerator {

    /** Every generated rule writes its decision to this library-owned global (see {@code RuleResult}). */
    public static final String RESULT_GLOBAL_DECL = "global leads.ruleengine.core.context.RuleResult result;";

    /** The LIKE / NOT_LIKE helper the generated conditions call (4.5.5). */
    public static final String RULE_OPS_IMPORT = "import leads.ruleengine.core.context.RuleOps;";

    /**
     * Package of every generated rule. Casts are fully qualified; the only import is {@link #RULE_OPS_IMPORT},
     * written only when the rule uses LIKE / NOT_LIKE.
     */
    public static final String GENERATED_PACKAGE = "leads.ruleengine.generated";

    /** "Contains" operator (4.5.5). Underscore, not a space, because ALLOWED_OPS is split on spaces and commas. */
    public static final String LIKE = "LIKE";

    /** "Does not contain" operator (4.5.5). */
    public static final String NOT_LIKE = "NOT_LIKE";

    /** The fact type every generated rule matches. */
    public static final String FACT_PATTERN = "java.util.Map";

    /**
     * Reserved context key holding the id of the flow being executed (as a String). Every generated rule
     * first checks it, because every flow's rules match the same fact type ({@code java.util.Map}) and two
     * flows may have agenda groups with the same code (e.g. both have COMPLIANCE): without this check a
     * focused group would also fire the other flow's rules. The '#' keeps it from ever clashing with a
     * TARGET_NAME, which must be a Java identifier.
     */
    public static final String FLOW_KEY = "#flow";

    /** Guard against pathological input: the tree may not nest deeper than this. */
    private static final int MAX_DEPTH = 10;

    private final RuleFieldCatalogRepository catalogRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RuleDrlGenerator(RuleFieldCatalogRepository catalogRepository) {
        this.catalogRepository = catalogRepository;
    }

    /** Parse the builder JSON and generate DRL for the given flow, with the 4.5.6 type check. */
    public String fromJson(String sourceJson, Long flowId, String flowCode, Map<String, Class<?>> types,
                           String agendaGroup, String qualifier) {
        return fromJson(sourceJson, flowId, flowCode, types, agendaGroup, qualifier, true);
    }

    /**
     * Parse the builder JSON and generate DRL. {@code checkTypes = false} skips the 4.5.6 type rules
     * ({@link ConditionTypes}) and generates exactly as 4.5.5 did - only for rules that are already stored (startup,
     * full reload, group rename), never for a save.
     */
    public String fromJson(String sourceJson, Long flowId, String flowCode, Map<String, Class<?>> types,
                           String agendaGroup, String qualifier, boolean checkTypes) {
        BuilderRuleSpec spec;
        try {
            spec = objectMapper.readValue(sourceJson, BuilderRuleSpec.class);
        } catch (Exception e) {
            throw new RuleCompilationException("Invalid builder JSON: " + e.getMessage());
        }
        return generate(spec, flowId, flowCode, types, agendaGroup, qualifier, checkTypes);
    }

    /**
     * Generate DRL from an already-parsed spec.
     *
     * @param spec        the builder spec (condition tree + outcomes)
     * @param flowId      flow whose catalog (own + shared fields) resolves field keys
     * @param flowCode    flow code, for messages
     * @param types       the flow's key -&gt; Java type map, from the lookup registry
     * @param agendaGroup the Drools agenda-group name (the group's code)
     * @param qualifier   prefix that makes the compiled rule name unique, e.g. {@code FLOW.GROUP}
     */
    public String generate(BuilderRuleSpec spec, Long flowId, String flowCode, Map<String, Class<?>> types,
                           String agendaGroup, String qualifier) {
        return generate(spec, flowId, flowCode, types, agendaGroup, qualifier, true);
    }

    /**
     * Generate DRL from an already-parsed spec; {@code checkTypes} as in
     * {@link #fromJson(String, Long, String, Map, String, String, boolean)}.
     */
    public String generate(BuilderRuleSpec spec, Long flowId, String flowCode, Map<String, Class<?>> types,
                           String agendaGroup, String qualifier, boolean checkTypes) {
        if (flowId == null) {
            throw new RuleCompilationException("Rule '" + spec.ruleName + "' has no flow.");
        }
        if (spec.conditionTree == null) {
            throw new RuleCompilationException("Rule '" + spec.ruleName + "' has no condition tree.");
        }
        Context ctx = new Context(catalogFor(flowId), types, flowCode, new AtomicBoolean(), checkTypes);
        String prefix = (qualifier == null || qualifier.isBlank()) ? "" : qualifier + "::";

        StringBuilder rules = new StringBuilder();
        rules.append(ruleBlock(prefix + spec.ruleName, spec, agendaGroup, flowId,
                generateNode(spec.conditionTree, false, 0, ctx), spec.then));
        if (spec.otherwise != null && spec.otherwise.decision != null) {
            rules.append("\n\n");
            rules.append(ruleBlock(prefix + spec.ruleName + " - otherwise", spec, agendaGroup, flowId,
                    generateNode(spec.conditionTree, true, 0, ctx), spec.otherwise));
        }

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(GENERATED_PACKAGE).append(";\n\n");
        if (ctx.usesRuleOps.get()) {
            // only a rule with LIKE / NOT_LIKE gets the import: the DRL of every other rule stays byte-for-byte
            // the same as before 4.5.5, so BuilderDrlUpgrader does not rewrite stored DRL_TEXT at startup
            sb.append(RULE_OPS_IMPORT).append("\n\n");
        }
        sb.append(RESULT_GLOBAL_DECL).append("\n\n");
        sb.append(rules);
        return sb.toString();
    }

    /** The flow's catalog rows by field key; a flow's own row wins over a shared row with the same key. */
    private Map<String, RuleFieldCatalog> catalogFor(Long flowId) {
        Map<String, RuleFieldCatalog> byKey = new HashMap<>();
        if (flowId == null) {
            return byKey;
        }
        for (RuleFieldCatalog c : catalogRepository.findForFlow(flowId)) {
            RuleFieldCatalog existing = byKey.get(c.getFieldKey());
            if (existing == null || (existing.getFlow() == null && c.getFlow() != null)) {
                byKey.put(c.getFieldKey(), c);
            }
        }
        return byKey;
    }

    private String ruleBlock(String name, BuilderRuleSpec spec, String agendaGroup, Long flowId, String pattern,
                             BuilderRuleSpec.Outcome outcome) {
        int salience = spec.salience == null ? 0 : spec.salience;
        return "rule \"" + escape(name) + "\"\n"
                + "    agenda-group \"" + agendaGroup + "\"\n"
                + "    salience " + salience + "\n"
                + "    when\n"
                + "        $ctx : " + FACT_PATTERN + "(\n"
                + "            this[\"" + FLOW_KEY + "\"] == \"" + flowId + "\",\n"
                + "            " + pattern + "\n"
                + "        )\n"
                + "    then\n"
                + thenBody(outcome) + "\n"
                + "end";
    }

    // ---- recursive tree walk -------------------------------------------------------------

    private String generateNode(ConditionNode node, boolean negate, int depth, Context ctx) {
        if (node == null) {
            throw new RuleCompilationException("Condition node cannot be null.");
        }
        if (depth > MAX_DEPTH) {
            throw new RuleCompilationException("Condition tree is nested too deep (max " + MAX_DEPTH + ").");
        }
        if (node instanceof ConditionLeaf leaf) {
            return generateLeaf(leaf, negate, ctx);
        }
        if (node instanceof ConditionGroup group) {
            return generateGroup(group, negate, depth, ctx);
        }
        throw new RuleCompilationException("Unsupported condition node: " + node.getClass().getName());
    }

    private String generateGroup(ConditionGroup group, boolean negate, int depth, Context ctx) {
        if (group.children == null || group.children.isEmpty()) {
            throw new RuleCompilationException("A condition group cannot be empty.");
        }
        String op = group.operator == null ? "AND" : group.operator.trim().toUpperCase();
        if (!op.equals("AND") && !op.equals("OR")) {
            throw new RuleCompilationException("Group operator must be AND or OR, got: " + group.operator);
        }
        // De Morgan: NOT(a AND b) = (!a OR !b) ; NOT(a OR b) = (!a AND !b)
        String effective = negate ? (op.equals("AND") ? "OR" : "AND") : op;

        List<String> parts = new ArrayList<>();
        for (ConditionNode child : group.children) {
            parts.add(generateNode(child, negate, depth + 1, ctx));
        }
        String joiner = effective.equals("AND") ? " && " : " || ";
        return "(" + String.join(joiner, parts) + ")";
    }

    private String generateLeaf(ConditionLeaf c, boolean negate, Context ctx) {
        if (c.field == null || c.field.isBlank()) {
            throw new RuleCompilationException("A condition is missing its field.");
        }
        if (LIKE.equals(c.operator) || NOT_LIKE.equals(c.operator)) {
            return likeLeaf(c, negate, ctx);
        }
        String op = negate ? negateOperator(c.operator) : checkOperator(c.operator);
        Set<String> guards = new LinkedHashSet<>();

        RuleFieldCatalog field = ctx.catalog.get(c.field);
        String dataType = field != null ? field.getDataType().toUpperCase() : "NUMBER";
        Path left = resolve(c.field, ctx);
        String leftExpr = read(left, guards);          // left root first: the guard order (and DRL) is as before 4.5.6

        String right;
        if (c.valueField != null && !c.valueField.isBlank()) {
            Path other = resolve(c.valueField, ctx);
            if (ctx.checkTypes) {
                // 4.5.6: both sides must be the same kind (number / text / same enum / true-false)
                ConditionTypes.checkFields(c.field, left.type(), catalogType(c.field, ctx), c.operator,
                        c.valueField, other.type(), catalogType(c.valueField, ctx));
            }
            right = read(other, guards);
        } else {
            if (ctx.checkTypes) {
                // 4.5.6: the literal must fit the field's Java type, and the operator the field's kind
                ConditionTypes.checkLiteral(c.field, left.type(), catalogType(c.field, ctx), c.operator, c.value);
            }
            right = literal(c, dataType);
        }

        StringBuilder guard = new StringBuilder();
        for (String root : guards) {
            guard.append("this[\"").append(root).append("\"] != null && ");
        }
        // the guard is never negated: missing data makes the leaf false in both branches
        return "(" + guard + leftExpr + " " + op + " " + right + ")";
    }

    /** DATA_TYPE of a catalog field, or null when the key is not in the flow's catalog. */
    private static String catalogType(String fieldKey, Context ctx) {
        RuleFieldCatalog f = ctx.catalog.get(fieldKey);
        return f == null ? null : f.getDataType();
    }

    /**
     * A {@code LIKE} / {@code NOT_LIKE} leaf (4.5.5), against a literal text or (4.5.6) another field:
     * <pre>
     *   (this["root"] != null &amp;&amp; RuleOps.like(this["root"], "rest", "text"))
     *   (this["a"] != null &amp;&amp; this["b"] != null &amp;&amp; RuleOps.likeField(this["a"], "restA", this["b"], "restB"))
     * </pre>
     * The helper reads the paths null-safely at every step, so the {@code !} markers are dropped and no {@code !.}
     * appears inside the call. The guards are never negated; {@code negate} (the otherwise branch) only swaps LIKE and
     * NOT_LIKE, so a null field keeps both branches false.
     */
    private String likeLeaf(ConditionLeaf c, boolean negate, Context ctx) {
        Path left = resolve(c.field, ctx);
        if (!likeable(left.type())) {
            throw new RuleTypeException("Field \"" + c.field + "\": " + c.operator + " needs a text, enum or number "
                    + "field, but it is " + ConditionTypes.describe(left.type()) + ".");
        }
        boolean like = LIKE.equals(c.operator) != negate;   // otherwise branch: LIKE <-> NOT_LIKE
        ctx.usesRuleOps.set(true);

        if (c.valueField != null && !c.valueField.isBlank()) {
            Path other = resolve(c.valueField, ctx);
            if (!likeable(other.type())) {
                throw new RuleTypeException("Condition \"" + c.field + " " + c.operator + " " + c.valueField + "\": "
                        + c.operator + " needs a text, enum or number field on the right too, but " + c.valueField
                        + " is " + ConditionTypes.describe(other.type()) + ".");
            }
            if (ctx.checkTypes) {
                ConditionTypes.checkFields(c.field, left.type(), catalogType(c.field, ctx), c.operator,
                        c.valueField, other.type(), catalogType(c.valueField, ctx));
            }
            String guard = "this[\"" + left.root() + "\"] != null && "
                    + (other.root().equals(left.root()) ? "" : "this[\"" + other.root() + "\"] != null && ");
            return "(" + guard + "RuleOps." + (like ? "likeField" : "notLikeField")
                    + "(this[\"" + left.root() + "\"], \"" + escapeLiteral(left.rest().replace("!", "")) + "\", "
                    + "this[\"" + other.root() + "\"], \"" + escapeLiteral(other.rest().replace("!", "")) + "\"))";
        }

        String text = likeText(c, left.type());
        if (ctx.checkTypes) {
            ConditionTypes.checkCatalog(c.field, left.type(), catalogType(c.field, ctx));
        }
        return "(this[\"" + left.root() + "\"] != null && RuleOps." + (like ? "like" : "notLike")
                + "(this[\"" + left.root() + "\"], \"" + escapeLiteral(left.rest().replace("!", "")) + "\", \""
                + escapeLiteral(text) + "\"))";
    }

    /**
     * Save-time checks of a LIKE / NOT_LIKE leaf against a literal; returns the text to search for: a non-empty
     * literal text or number (a number is used as its plain digits).
     */
    static String likeText(ConditionLeaf c, Class<?> type) {
        if (!(c.value instanceof String || c.value instanceof Number)) {
            throw new RuleTypeException("Field \"" + c.field + "\": " + c.operator + " needs a text to search for "
                    + "(or another field in valueField).");
        }
        String text = c.value instanceof Number n ? RuleOps.text(n) : (String) c.value;
        if (text.isEmpty()) {
            throw new RuleTypeException("Field \"" + c.field + "\": " + c.operator + " needs a non-empty text "
                    + "to search for.");
        }
        return text;
    }

    /** A field LIKE can search: text (CharSequence / char), an enum or a number; not a boolean or an object. */
    static boolean likeable(Class<?> type) {
        if (type == null) {
            return false;
        }
        return CharSequence.class.isAssignableFrom(type) || type == Character.class || type == char.class
                || type.isEnum() || Number.class.isAssignableFrom(type)
                || type == int.class || type == long.class || type == double.class || type == float.class
                || type == short.class || type == byte.class;
    }

    /** Escape for a string literal inside a DRL constraint: backslash, quote and line breaks / tabs. */
    static String escapeLiteral(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(ch);
            }
        }
        return sb.toString();
    }

    /** A catalog field resolved: context key, the rest of the path (with any "!."), root type and value type. */
    private record Path(String root, String rest, Class<?> rootType, Class<?> type) {
    }

    /**
     * Resolve a field key through the catalog (DRL_PATH) and check every segment on the Java types, so a misspelt
     * property is rejected with a readable message at save time.
     */
    private Path resolve(String fieldKey, Context ctx) {
        RuleFieldCatalog field = ctx.catalog.get(fieldKey);
        String path = (field != null ? field.getDrlPath() : fieldKey).trim();
        int dot = path.indexOf('.');
        String root = (dot < 0 ? path : path.substring(0, dot)).replace("!", "").trim();
        String rest = dot < 0 ? "" : path.substring(dot + 1);   // keeps any nested "!." null-safe steps

        Class<?> type = ctx.types.get(root);
        if (type == null) {
            throw new RuleCompilationException("Field \"" + fieldKey + "\" reads root \"" + root + "\", but flow "
                    + ctx.flowCode + " has no META_RULE_FLOW_LOOKUP or META_RULE_FLOW_PROVIDED row for it. Add one for this root first.");
        }
        return new Path(root, rest, type, checkPath(fieldKey, type, rest));
    }

    /** A resolved field as a typed map read; records its root as a guard. */
    private static String read(Path p, Set<String> guards) {
        guards.add(p.root());
        String cast = "((" + p.rootType().getCanonicalName() + ") this[\"" + p.root() + "\"])";
        return p.rest().isEmpty() ? cast : cast + "." + p.rest();
    }

    /** Walk {@code a.b!.c} on the Java types; every segment needs a public getter. Returns the value's type. */
    private static Class<?> checkPath(String fieldKey, Class<?> rootType, String rest) {
        Class<?> current = rootType;
        if (rest.isEmpty()) {
            return current;
        }
        for (String raw : rest.split("\\.")) {
            String segment = raw.replace("!", "").trim();
            if (segment.isEmpty()) {
                continue;
            }
            PropertyDescriptor pd = BeanUtils.getPropertyDescriptor(current, segment);
            if (pd == null || pd.getReadMethod() == null) {
                throw new RuleCompilationException("Field \"" + fieldKey + "\": " + current.getSimpleName()
                        + " has no property \"" + segment + "\".");
            }
            current = pd.getPropertyType();
        }
        return current;
    }

    private String literal(ConditionLeaf c, String dataType) {
        if ("ENUM".equals(dataType) || "STRING".equals(dataType)) {
            return "\"" + String.valueOf(c.value).replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
        return String.valueOf(c.value);
    }

    private static String checkOperator(String operator) {
        if (operator == null) {
            throw new RuleCompilationException("A condition is missing its operator.");
        }
        return switch (operator) {
            case ">", "<", ">=", "<=", "==", "!=" -> operator;
            default -> throw new RuleCompilationException("Unsupported operator: " + operator
                    + " (use > < >= <= == != LIKE NOT_LIKE).");
        };
    }

    /** Opposite comparison. Fails loudly on an unknown operator (better than silent bad DRL). */
    private static String negateOperator(String operator) {
        if (operator == null) {
            throw new RuleCompilationException("A condition is missing its operator.");
        }
        return switch (operator) {
            case ">"  -> "<=";
            case "<"  -> ">=";
            case ">=" -> "<";
            case "<=" -> ">";
            case "==" -> "!=";
            case "!=" -> "==";
            default -> throw new RuleCompilationException("Cannot negate operator: " + operator);
        };
    }

    private String thenBody(BuilderRuleSpec.Outcome outcome) {
        String decision = (outcome == null || outcome.decision == null) ? "block" : outcome.decision.toLowerCase();
        String message = (outcome == null || outcome.message == null || outcome.message.isBlank())
                ? "null"
                : "\"" + escape(outcome.message) + "\"";
        return "        result." + ("allow".equals(decision) ? "allow" : "block") + "(" + message + ");";
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * Per-call lookups: the flow's catalog by key, the key types, the flow code for messages, and whether a
     * LIKE / NOT_LIKE leaf was generated (then the DRL needs {@link #RULE_OPS_IMPORT}).
     */
    private record Context(Map<String, RuleFieldCatalog> catalog, Map<String, Class<?>> types, String flowCode,
                           AtomicBoolean usesRuleOps, boolean checkTypes) {
    }
}
