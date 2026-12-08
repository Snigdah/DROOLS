package leads.ruleengine.decision.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import leads.ruleengine.decision.context.DecisionValues;
import leads.ruleengine.decision.dto.BuilderRuleSpec;
import leads.ruleengine.decision.dto.ConditionGroup;
import leads.ruleengine.decision.dto.ConditionLeaf;
import leads.ruleengine.decision.dto.ConditionNode;
import leads.ruleengine.decision.dto.ConditionValue;
import leads.ruleengine.decision.dto.FieldValue;
import leads.ruleengine.decision.dto.LiteralValue;
import leads.ruleengine.decision.dto.OperationValue;
import leads.ruleengine.decision.dto.ValueNode;
import leads.ruleengine.decision.exception.RuleCompilationException;
import leads.ruleengine.decision.exception.RuleTypeException;
import leads.ruleengine.decision.model.DecisionFieldCatalog;
import leads.ruleengine.decision.model.DecisionFlowResult;
import leads.ruleengine.decision.repository.DecisionFieldCatalogRepository;
import leads.ruleengine.decision.repository.DecisionFlowResultRepository;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.beans.PropertyDescriptor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a decision rule (SOURCE_JSON, {@link BuilderRuleSpec}) into executable DRL (DRL_TEXT).
 *
 * <p><b>4.5.0 - decision rules return a value.</b> A rule computes ONE result key of its flow
 * ({@code DECISION_FLOW_RESULT}) through an if / else-if / else chain. Every branch becomes one Drools rule whose
 * pattern is the branch condition AND "no earlier branch holds" ({@code not} patterns), so at most one branch of a
 * rule fires; the {@code otherwise} value becomes a rule with only the {@code not} patterns:</p>
 * <pre>
 * rule "CARD_ISSUANCE.OFFER::Approved limit #2"
 *     agenda-group "OFFER"
 *     when
 *         $ctx : java.util.Map(
 *             this["#flow"] == "1",
 *             (this["cardOffer"] != null &amp;&amp; ((com.x.CardOffer) this["cardOffer"]).tier == "GOLD")
 *         )
 *         not java.util.Map( this["#flow"] == "1", &lt;branch 1 condition&gt; )
 *     then
 *         result.set("approvedLimit", DecisionValues.as(DecisionValues.read($ctx, "cardOffer", "maxLimit"), "NUMBER"));
 * end
 * </pre>
 *
 * <p>Conditions are generated exactly as before 4.5.0: a typed map read per catalog path, guarded by
 * {@code this["root"] != null}, so missing data makes a condition false. The {@code not} pattern of an earlier
 * branch is therefore true when that branch's data is missing - the next branch is taken, like a Java else-if.
 * A {@code CONDITION} value (BOOLEAN keys) becomes two rules: condition holds - {@code true}, otherwise
 * {@code false}.</p>
 *
 * <p>Values are computed in the consequence with the null-safe {@code DecisionValues} helpers and converted to the
 * key's DATA_TYPE; a null operand or a division by zero gives {@code null}. Every field is checked against the
 * catalog, the lookup/provided types and the Java getters at generation (= save) time, and every value's type
 * against the key's DATA_TYPE, so a bad rule is rejected with a readable message before it is stored.</p>
 *
 * <p><b>4.5.5 - LIKE / NOT_LIKE.</b> Besides {@code > < >= <= == !=} a condition may use {@code LIKE}
 * ("contains", case-sensitive, no wildcards) and {@code NOT_LIKE} ("does not contain") on a text, enum or number
 * field against a non-empty literal, generated as a call to the null-safe helper, e.g.
 * {@code (this["transaction"] != null &amp;&amp; DecisionValues.like(this["transaction"], "remarks", "gift"))}. A null
 * field makes both false, so (like any other condition) the next branch is taken.</p>
 *
 * <p><b>4.5.6 - type rules.</b> Every condition is checked against the REAL Java types ({@link ConditionTypes}):
 * both sides of a field-to-field condition must be the same kind, a literal must fit the field, {@code > < >= <=}
 * need numbers and the catalog DATA_TYPE must fit the Java property - else a {@link RuleTypeException} (HTTP 400).
 * LIKE / NOT_LIKE may also compare with another field. Stored rules failing only this check are regenerated without
 * it at startup ({@link DecisionBuilderDrlUpgrader}).</p>
 *
 * <p>Every rule's pattern starts with {@code this["#flow"] == "<flowId>"} ({@link #FLOW_KEY}), so a rule only
 * fires for requests of its own flow. There is no salience: one rule per key, so order does not matter.</p>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class DecisionDrlGenerator {

    /** Every generated rule writes its value to this library-owned global (see {@code DecisionOutput}). */
    public static final String RESULT_GLOBAL_DECL = "global leads.ruleengine.decision.context.DecisionOutput result;";

    /** The value helpers every generated consequence calls. */
    public static final String VALUES_IMPORT = "import leads.ruleengine.decision.context.DecisionValues;";

    /** Package of every generated rule. Casts are fully qualified, so no other imports are needed. */
    public static final String GENERATED_PACKAGE = "leads.ruleengine.decision.generated";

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

    /** "Contains" operator (4.5.5). Underscore, not a space, because ALLOWED_OPS is split on spaces and commas. */
    public static final String LIKE = "LIKE";

    /** "Does not contain" operator (4.5.5). */
    public static final String NOT_LIKE = "NOT_LIKE";

    /** Guard against pathological input: trees may not nest deeper than this. */
    private static final int MAX_DEPTH = 10;

    /** What a value is, for checking it against the result key's DATA_TYPE. */
    enum Kind { NUMBER, STRING, BOOLEAN, NULL, OTHER }

    private final DecisionFieldCatalogRepository catalogRepository;
    private final DecisionFlowResultRepository resultRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DecisionDrlGenerator(DecisionFieldCatalogRepository catalogRepository,
                                DecisionFlowResultRepository resultRepository) {
        this.catalogRepository = catalogRepository;
        this.resultRepository = resultRepository;
    }

    /** Parse the builder JSON. */
    public BuilderRuleSpec parse(String sourceJson) {
        try {
            return objectMapper.readValue(sourceJson, BuilderRuleSpec.class);
        } catch (Exception e) {
            throw new RuleCompilationException("Invalid builder JSON: " + e.getMessage());
        }
    }

    /** Parse the builder JSON and generate DRL for the given flow, with the 4.5.6 type check. */
    public String fromJson(String sourceJson, Long flowId, String flowCode, Map<String, Class<?>> types,
                           String agendaGroup, String qualifier) {
        return generate(parse(sourceJson), flowId, flowCode, types, agendaGroup, qualifier, true);
    }

    /**
     * Parse the builder JSON and generate DRL. {@code checkTypes = false} skips the 4.5.6 type rules
     * ({@link ConditionTypes}) and generates exactly as 4.5.5 did - only for rules that are already stored (startup,
     * full reload, group rename), never for a save.
     */
    public String fromJson(String sourceJson, Long flowId, String flowCode, Map<String, Class<?>> types,
                           String agendaGroup, String qualifier, boolean checkTypes) {
        return generate(parse(sourceJson), flowId, flowCode, types, agendaGroup, qualifier, checkTypes);
    }

    /**
     * The DECISION_FLOW_RESULT row a rule computes, or a {@link RuleCompilationException} saying why there is none.
     */
    public DecisionFlowResult resultKeyOf(BuilderRuleSpec spec, Long flowId, String flowCode) {
        if (spec.resultKey == null || spec.resultKey.isBlank()) {
            throw new RuleCompilationException("Rule '" + spec.ruleName + "' has no resultKey. Since 4.5.0 a decision rule "
                    + "returns a value into one DECISION_FLOW_RESULT key of its flow (block/allow rules are no longer "
                    + "supported): set resultKey and branches / otherwise.");
        }
        DecisionFlowResult key = resultRepository.findByFlow_IdAndResultKey(flowId, spec.resultKey.trim())
                .orElseThrow(() -> new RuleCompilationException("Flow " + flowCode + " has no result key '"
                        + spec.resultKey.trim() + "' (DECISION_FLOW_RESULT)."));
        if (key.javaType() == null) {
            throw new RuleCompilationException("Result key '" + key.getResultKey() + "' of flow " + flowCode
                    + " has an unknown DATA_TYPE '" + key.getDataType() + "'.");
        }
        return key;
    }

    /**
     * Generate DRL from an already-parsed spec.
     *
     * @param spec        the decision rule (result key, branches, otherwise)
     * @param flowId      flow whose catalog (own + shared fields) and result keys resolve the rule
     * @param flowCode    flow code, for messages
     * @param types       the flow's key -&gt; Java type map, from the lookup registry
     * @param agendaGroup the Drools agenda-group name (the group's code)
     * @param qualifier   prefix that makes the compiled rule names unique, e.g. {@code FLOW.GROUP}
     */
    public String generate(BuilderRuleSpec spec, Long flowId, String flowCode, Map<String, Class<?>> types,
                           String agendaGroup, String qualifier) {
        return generate(spec, flowId, flowCode, types, agendaGroup, qualifier, true);
    }

    /** Generate DRL; {@code checkTypes} as in {@link #fromJson(String, Long, String, Map, String, String, boolean)}. */
    public String generate(BuilderRuleSpec spec, Long flowId, String flowCode, Map<String, Class<?>> types,
                           String agendaGroup, String qualifier, boolean checkTypes) {
        if (flowId == null) {
            throw new RuleCompilationException("Rule '" + spec.ruleName + "' has no flow.");
        }
        DecisionFlowResult key = resultKeyOf(spec, flowId, flowCode);
        String dataType = key.getDataType().trim().toUpperCase();
        List<BuilderRuleSpec.Branch> branches = spec.branches == null ? List.of() : spec.branches;
        if (branches.isEmpty() && spec.otherwise == null) {
            throw new RuleCompilationException("Rule '" + spec.ruleName + "' gives no value: add a branch (when + value) "
                    + "or an otherwise value.");
        }

        Context ctx = new Context(catalogFor(flowId), types, flowCode, flowId, agendaGroup,
                key.getResultKey(), dataType, checkTypes);
        String name = ((qualifier == null || qualifier.isBlank()) ? "" : qualifier + "::")
                + (spec.ruleName == null ? "" : spec.ruleName);

        List<String> rules = new ArrayList<>();
        List<String> earlier = new ArrayList<>();             // conditions of the branches before this one
        for (int i = 0; i < branches.size(); i++) {
            BuilderRuleSpec.Branch b = branches.get(i);
            String label = "branch " + (i + 1);
            if (b == null || b.when == null) {
                throw new RuleCompilationException("Rule '" + spec.ruleName + "', " + label + ": the condition (when) is missing.");
            }
            String when = condition(b.when, 0, ctx);
            emit(rules, name + " #" + (i + 1), List.of(when), earlier, b.value, label, ctx);
            earlier.add(when);
        }
        if (spec.otherwise != null) {
            emit(rules, name + " - otherwise", List.of(), earlier, spec.otherwise, "otherwise", ctx);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(GENERATED_PACKAGE).append(";\n\n");
        sb.append(VALUES_IMPORT).append("\n\n");
        sb.append(RESULT_GLOBAL_DECL).append("\n\n");
        sb.append(String.join("\n\n", rules));
        return sb.toString();
    }

    /** The catalog field keys a rule reads (conditions and values), for the lookup planning. */
    public static Set<String> fieldsOf(BuilderRuleSpec spec) {
        Set<String> out = new java.util.TreeSet<>();
        if (spec.branches != null) {
            for (BuilderRuleSpec.Branch b : spec.branches) {
                if (b != null) {
                    walkCondition(b.when, out);
                    walkValue(b.value, out);
                }
            }
        }
        walkValue(spec.otherwise, out);
        return out;
    }

    private static void walkCondition(ConditionNode node, Set<String> out) {
        if (node instanceof ConditionLeaf leaf) {
            if (leaf.field != null && !leaf.field.isBlank()) {
                out.add(leaf.field);
            }
            if (leaf.valueField != null && !leaf.valueField.isBlank()) {
                out.add(leaf.valueField);
            }
        } else if (node instanceof ConditionGroup group && group.children != null) {
            group.children.forEach(child -> walkCondition(child, out));
        }
    }

    private static void walkValue(ValueNode node, Set<String> out) {
        if (node instanceof FieldValue f) {
            if (f.field != null && !f.field.isBlank()) {
                out.add(f.field);
            }
        } else if (node instanceof OperationValue op) {
            walkValue(op.left, out);
            walkValue(op.right, out);
        } else if (node instanceof ConditionValue c) {
            walkCondition(c.condition, out);
        }
    }

    /** The flow's catalog rows by field key; a flow's own row wins over a shared row with the same key. */
    private Map<String, DecisionFieldCatalog> catalogFor(Long flowId) {
        Map<String, DecisionFieldCatalog> byKey = new HashMap<>();
        if (flowId == null) {
            return byKey;
        }
        for (DecisionFieldCatalog c : catalogRepository.findForFlow(flowId)) {
            DecisionFieldCatalog existing = byKey.get(c.getFieldKey());
            if (existing == null || (existing.getFlow() == null && c.getFlow() != null)) {
                byKey.put(c.getFieldKey(), c);
            }
        }
        return byKey;
    }

    // ---- rules --------------------------------------------------------------------------------

    /**
     * Emit the rule(s) for one branch: its conditions must hold and none of the earlier branch conditions. A
     * CONDITION value becomes two rules (true / false).
     */
    private void emit(List<String> rules, String ruleName, List<String> conditions, List<String> earlier,
                      ValueNode value, String label, Context ctx) {
        if (value == null) {
            throw new RuleCompilationException(ctx.resultKey + ", " + label + ": the value is missing.");
        }
        Kind kind = kindOf(value, label, ctx, 0);
        checkAssignable(kind, label, ctx);
        if (value instanceof ConditionValue cv) {
            String c = condition(cv.condition, 0, ctx);
            List<String> holds = new ArrayList<>(conditions);
            holds.add(c);
            rules.add(rule(ruleName, holds, earlier, "Boolean.TRUE", ctx));
            List<String> fails = new ArrayList<>(earlier);
            fails.add(c);
            rules.add(rule(ruleName + " (false)", conditions, fails, "Boolean.FALSE", ctx));
            return;
        }
        rules.add(rule(ruleName, conditions, earlier, expression(value, 0, ctx), ctx));
    }

    private String rule(String name, List<String> conditions, List<String> notConditions, String expr, Context ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("rule \"").append(escape(name)).append("\"\n");
        sb.append("    agenda-group \"").append(escape(ctx.agendaGroup)).append("\"\n");
        sb.append("    when\n");
        sb.append("        $ctx : ").append(FACT_PATTERN).append("(\n");
        sb.append("            ").append(flowGuard(ctx));
        for (String c : conditions) {
            sb.append(",\n            ").append(c);
        }
        sb.append("\n        )\n");
        for (String c : notConditions) {
            sb.append("        not ").append(FACT_PATTERN).append("( ").append(flowGuard(ctx)).append(", ").append(c).append(" )\n");
        }
        sb.append("    then\n");
        sb.append("        result.set(\"").append(escape(ctx.resultKey)).append("\", DecisionValues.as(")
                .append(expr).append(", \"").append(ctx.dataType).append("\"));\n");
        sb.append("end");
        return sb.toString();
    }

    private static String flowGuard(Context ctx) {
        return "this[\"" + FLOW_KEY + "\"] == \"" + ctx.flowId + "\"";
    }

    // ---- values -------------------------------------------------------------------------------

    /** Java expression for a value, built from the null-safe {@code DecisionValues} helpers. */
    private String expression(ValueNode node, int depth, Context ctx) {
        if (depth > MAX_DEPTH) {
            throw new RuleCompilationException("A value is nested too deep (max " + MAX_DEPTH + ").");
        }
        if (node instanceof LiteralValue lit) {
            Object v = lit.value;
            if (v == null) {
                return "null";
            }
            if (v instanceof Boolean b) {
                return b ? "Boolean.TRUE" : "Boolean.FALSE";
            }
            if (v instanceof Number n) {
                return "DecisionValues.num(\"" + new java.math.BigDecimal(n.toString()).toPlainString() + "\")";
            }
            return "\"" + escapeJava(String.valueOf(v)) + "\"";
        }
        if (node instanceof FieldValue f) {
            Path p = path(f.field, ctx);
            return "DecisionValues.read($ctx, \"" + p.root + "\", \"" + escapeJava(p.rest) + "\")";
        }
        if (node instanceof OperationValue op) {
            String fn = switch (op.op == null ? "" : op.op.trim()) {
                case "+" -> "add";
                case "-" -> "sub";
                case "*" -> "mul";
                case "/" -> "div";
                default -> throw new RuleCompilationException("Unsupported arithmetic operator: " + op.op);
            };
            return "DecisionValues." + fn + "(" + expression(op.left, depth + 1, ctx) + ", "
                    + expression(op.right, depth + 1, ctx) + ")";
        }
        throw new RuleCompilationException("Unsupported value: " + (node == null ? "null" : node.getClass().getSimpleName()));
    }

    /** What a value is; also checks every field and operator in it. */
    private Kind kindOf(ValueNode node, String label, Context ctx, int depth) {
        if (depth > MAX_DEPTH) {
            throw new RuleCompilationException("A value is nested too deep (max " + MAX_DEPTH + ").");
        }
        if (node == null) {
            throw new RuleCompilationException(ctx.resultKey + ", " + label + ": a value is missing.");
        }
        if (node instanceof LiteralValue lit) {
            Object v = lit.value;
            if (v == null) {
                return Kind.NULL;
            }
            if (v instanceof Boolean) {
                return Kind.BOOLEAN;
            }
            if (v instanceof Number) {
                return Kind.NUMBER;
            }
            if (v instanceof String) {
                return Kind.STRING;
            }
            throw new RuleCompilationException(ctx.resultKey + ", " + label + ": a literal must be a number, text, "
                    + "true/false or null.");
        }
        if (node instanceof FieldValue f) {
            return kindOf(path(f.field, ctx).type);
        }
        if (node instanceof OperationValue op) {
            String o = op.op == null ? "" : op.op.trim();
            if (!(o.equals("+") || o.equals("-") || o.equals("*") || o.equals("/"))) {
                throw new RuleCompilationException(ctx.resultKey + ", " + label + ": unsupported arithmetic operator '"
                        + op.op + "' (use + - * /).");
            }
            Kind l = kindOf(op.left, label, ctx, depth + 1);
            Kind r = kindOf(op.right, label, ctx, depth + 1);
            if (l != Kind.NUMBER || r != Kind.NUMBER) {
                throw new RuleCompilationException(ctx.resultKey + ", " + label + ": '" + o + "' needs two numbers, got "
                        + l + " and " + r + ".");
            }
            return Kind.NUMBER;
        }
        if (node instanceof ConditionValue cv) {
            if (cv.condition == null) {
                throw new RuleCompilationException(ctx.resultKey + ", " + label + ": the condition of the value is missing.");
            }
            return Kind.BOOLEAN;
        }
        throw new RuleCompilationException("Unsupported value: " + node.getClass().getSimpleName());
    }

    /**
     * A value of {@code kind} may go into the result key? NULL fits every key. Since 4.5.1 a STRING key also takes a
     * number (a calculation, a numeric field or literal) or a true/false value: {@link DecisionValues#as} writes it
     * as plain text ({@code 1500}, {@code 2.5}, {@code true}).
     */
    private static void checkAssignable(Kind kind, String label, Context ctx) {
        boolean ok = switch (ctx.dataType) {
            case DecisionFlowResult.NUMBER, DecisionFlowResult.INTEGER, DecisionFlowResult.LONG, DecisionFlowResult.DOUBLE ->
                    kind == Kind.NUMBER || kind == Kind.NULL;
            case DecisionFlowResult.STRING -> kind == Kind.STRING || kind == Kind.NUMBER || kind == Kind.BOOLEAN || kind == Kind.NULL;
            case DecisionFlowResult.BOOLEAN -> kind == Kind.BOOLEAN || kind == Kind.NULL;
            default -> false;
        };
        if (!ok) {
            throw new RuleCompilationException("Result key '" + ctx.resultKey + "' is " + ctx.dataType + ", but the value of "
                    + label + " is " + kind + ".");
        }
    }

    static Kind kindOf(Class<?> type) {
        if (type == null) {
            return Kind.OTHER;
        }
        if (Number.class.isAssignableFrom(type) || type == int.class || type == long.class || type == double.class
                || type == float.class || type == short.class || type == byte.class) {
            return Kind.NUMBER;
        }
        if (type == Boolean.class || type == boolean.class) {
            return Kind.BOOLEAN;
        }
        if (CharSequence.class.isAssignableFrom(type) || type == Character.class || type == char.class || type.isEnum()) {
            return Kind.STRING;
        }
        return Kind.OTHER;
    }

    // ---- conditions (unchanged from 4.4: typed map reads with null guards) --------------------

    private String condition(ConditionNode node, int depth, Context ctx) {
        if (node == null) {
            throw new RuleCompilationException("Condition node cannot be null.");
        }
        if (depth > MAX_DEPTH) {
            throw new RuleCompilationException("Condition tree is nested too deep (max " + MAX_DEPTH + ").");
        }
        if (node instanceof ConditionLeaf leaf) {
            return leaf(leaf, ctx);
        }
        if (node instanceof ConditionGroup group) {
            if (group.children == null || group.children.isEmpty()) {
                throw new RuleCompilationException("A condition group cannot be empty.");
            }
            String op = group.operator == null ? "AND" : group.operator.trim().toUpperCase();
            if (!op.equals("AND") && !op.equals("OR")) {
                throw new RuleCompilationException("Group operator must be AND or OR, got: " + group.operator);
            }
            List<String> parts = new ArrayList<>();
            for (ConditionNode child : group.children) {
                parts.add(condition(child, depth + 1, ctx));
            }
            return "(" + String.join(op.equals("AND") ? " && " : " || ", parts) + ")";
        }
        throw new RuleCompilationException("Unsupported condition node: " + node.getClass().getName());
    }

    private String leaf(ConditionLeaf c, Context ctx) {
        if (c.field == null || c.field.isBlank()) {
            throw new RuleCompilationException("A condition is missing its field.");
        }
        if (LIKE.equals(c.operator) || NOT_LIKE.equals(c.operator)) {
            return likeLeaf(c, ctx);
        }
        String op = checkOperator(c.operator);
        Set<String> guards = new LinkedHashSet<>();
        DecisionFieldCatalog field = ctx.catalog.get(c.field);
        String dataType = field != null ? field.getDataType().toUpperCase() : "NUMBER";
        Path left = path(c.field, ctx);
        String leftExpr = read(left, guards);           // left root first: the guard order (and DRL) is as before 4.5.6

        String right;
        if (c.valueField != null && !c.valueField.isBlank()) {
            Path other = path(c.valueField, ctx);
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
        // missing data makes the leaf false
        return "(" + guard + leftExpr + " " + op + " " + right + ")";
    }

    /** DATA_TYPE of a catalog field, or null when the key is not in the flow's catalog. */
    private static String catalogType(String fieldKey, Context ctx) {
        DecisionFieldCatalog f = ctx.catalog.get(fieldKey);
        return f == null ? null : f.getDataType();
    }

    /**
     * A {@code LIKE} / {@code NOT_LIKE} leaf (4.5.5), against a literal text or (4.5.6) another field:
     * <pre>
     *   (this["root"] != null &amp;&amp; DecisionValues.like(this["root"], "rest", "text"))
     *   (this["a"] != null &amp;&amp; this["b"] != null &amp;&amp; DecisionValues.likeField(this["a"], "restA", this["b"], "restB"))
     * </pre>
     * The helper reads the paths null-safely, and the {@code !} markers are dropped (every step is null-safe there),
     * so no {@code !.} appears inside the call; a null value makes the leaf false.
     */
    private String likeLeaf(ConditionLeaf c, Context ctx) {
        Path p = path(c.field, ctx);
        if (kindOf(p.type) != Kind.STRING && kindOf(p.type) != Kind.NUMBER) {
            throw new RuleTypeException("Field \"" + c.field + "\": " + c.operator + " needs a text, enum or number "
                    + "field, but it is " + ConditionTypes.describe(p.type) + ".");
        }
        String fn = LIKE.equals(c.operator) ? "like" : "notLike";
        if (c.valueField != null && !c.valueField.isBlank()) {
            Path o = path(c.valueField, ctx);
            if (kindOf(o.type) != Kind.STRING && kindOf(o.type) != Kind.NUMBER) {
                throw new RuleTypeException("Condition \"" + c.field + " " + c.operator + " " + c.valueField + "\": "
                        + c.operator + " needs a text, enum or number field on the right too, but " + c.valueField
                        + " is " + ConditionTypes.describe(o.type) + ".");
            }
            if (ctx.checkTypes) {
                ConditionTypes.checkFields(c.field, p.type, catalogType(c.field, ctx), c.operator,
                        c.valueField, o.type, catalogType(c.valueField, ctx));
            }
            String guard = "this[\"" + p.root + "\"] != null && "
                    + (o.root.equals(p.root) ? "" : "this[\"" + o.root + "\"] != null && ");
            return "(" + guard + "DecisionValues." + fn + "Field(this[\"" + p.root + "\"], \""
                    + escapeLiteral(p.rest.replace("!", "")) + "\", this[\"" + o.root + "\"], \""
                    + escapeLiteral(o.rest.replace("!", "")) + "\"))";
        }
        String text = likeText(c, p.type);
        if (ctx.checkTypes) {
            ConditionTypes.checkCatalog(c.field, p.type, catalogType(c.field, ctx));
        }
        return "(this[\"" + p.root + "\"] != null && DecisionValues." + fn
                + "(this[\"" + p.root + "\"], \"" + escapeLiteral(p.rest.replace("!", "")) + "\", \"" + escapeLiteral(text) + "\"))";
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
        String text = c.value instanceof Number n ? (String) DecisionValues.as(n, "STRING") : (String) c.value;
        if (text == null || text.isEmpty()) {
            throw new RuleTypeException("Field \"" + c.field + "\": " + c.operator + " needs a non-empty text "
                    + "to search for.");
        }
        return text;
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

    /** A resolved field as a typed map read; records its root as a guard. */
    private static String read(Path p, Set<String> guards) {
        guards.add(p.root);
        String cast = "((" + p.rootType.getCanonicalName() + ") this[\"" + p.root + "\"])";
        return p.rest.isEmpty() ? cast : cast + "." + p.rest;
    }

    /** A catalog field resolved: context key, the rest of the path (with any "!."), root type and value type. */
    private record Path(String root, String rest, Class<?> rootType, Class<?> type) {
    }

    /** Resolve a field key through the catalog and check every segment on the Java types. */
    private Path path(String fieldKey, Context ctx) {
        if (fieldKey == null || fieldKey.isBlank()) {
            throw new RuleCompilationException("A field is missing.");
        }
        DecisionFieldCatalog field = ctx.catalog.get(fieldKey);
        String drlPath = (field != null ? field.getDrlPath() : fieldKey).trim();
        int dot = drlPath.indexOf('.');
        String root = (dot < 0 ? drlPath : drlPath.substring(0, dot)).replace("!", "").trim();
        String rest = dot < 0 ? "" : drlPath.substring(dot + 1);   // keeps any nested "!." null-safe steps

        Class<?> type = ctx.types.get(root);
        if (type == null) {
            throw new RuleCompilationException("Field \"" + fieldKey + "\" reads root \"" + root + "\", but flow "
                    + ctx.flowCode + " has no DECISION_FLOW_LOOKUP or DECISION_FLOW_PROVIDED row for it. Add one for this root first.");
        }
        return new Path(root, rest, type, checkPath(fieldKey, type, rest));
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

    private static String literal(ConditionLeaf c, String dataType) {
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

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** Escape for a Java string literal in the consequence. */
    private static String escapeJava(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (ch < 0x20 || ch > 0x7e) {
                        sb.append(String.format("\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                }
            }
        }
        return sb.toString();
    }

    /** Per-call data: catalog by key, key types, flow, agenda group and the result key being computed. */
    private record Context(Map<String, DecisionFieldCatalog> catalog, Map<String, Class<?>> types, String flowCode,
                           Long flowId, String agendaGroup, String resultKey, String dataType, boolean checkTypes) {
    }
}
