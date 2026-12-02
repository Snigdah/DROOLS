package leads.ruleengine.core.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import leads.ruleengine.core.dto.BuilderRuleSpec;
import leads.ruleengine.core.dto.ConditionGroup;
import leads.ruleengine.core.dto.ConditionLeaf;
import leads.ruleengine.core.dto.ConditionNode;
import leads.ruleengine.core.exception.RuleCompilationException;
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

/**
 * Turns a Visual Rule Builder spec (SOURCE_JSON) into executable DRL (DRL_TEXT).
 *
 * <p><b>4.0.0 - map context.</b> The rule session's only fact is a {@code java.util.Map} from key
 * (TARGET_NAME of RULE_FLOW_LOOKUP / RULE_FLOW_PROVIDED) to value. Every catalog path is therefore translated into a map read with
 * a typed cast, using the Java type the lookup registry knows for that key (a lookup method's return type,
 * or RULE_FLOW_PROVIDED.PROVIDED_TYPE):</p>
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

    /** Package of every generated rule. Casts are fully qualified, so no imports are needed. */
    public static final String GENERATED_PACKAGE = "leads.ruleengine.generated";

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

    /** Parse the builder JSON and generate DRL for the given flow. */
    public String fromJson(String sourceJson, Long flowId, String flowCode, Map<String, Class<?>> types,
                           String agendaGroup, String qualifier) {
        BuilderRuleSpec spec;
        try {
            spec = objectMapper.readValue(sourceJson, BuilderRuleSpec.class);
        } catch (Exception e) {
            throw new RuleCompilationException("Invalid builder JSON: " + e.getMessage());
        }
        return generate(spec, flowId, flowCode, types, agendaGroup, qualifier);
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
        if (flowId == null) {
            throw new RuleCompilationException("Rule '" + spec.ruleName + "' has no flow.");
        }
        if (spec.conditionTree == null) {
            throw new RuleCompilationException("Rule '" + spec.ruleName + "' has no condition tree.");
        }
        Context ctx = new Context(catalogFor(flowId), types, flowCode);
        String prefix = (qualifier == null || qualifier.isBlank()) ? "" : qualifier + "::";

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(GENERATED_PACKAGE).append(";\n\n");
        sb.append(RESULT_GLOBAL_DECL).append("\n\n");
        sb.append(ruleBlock(prefix + spec.ruleName, spec, agendaGroup, flowId,
                generateNode(spec.conditionTree, false, 0, ctx), spec.then));
        if (spec.otherwise != null && spec.otherwise.decision != null) {
            sb.append("\n\n");
            sb.append(ruleBlock(prefix + spec.ruleName + " - otherwise", spec, agendaGroup, flowId,
                    generateNode(spec.conditionTree, true, 0, ctx), spec.otherwise));
        }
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
        Set<String> guards = new LinkedHashSet<>();

        RuleFieldCatalog field = ctx.catalog.get(c.field);
        String drlPath = field != null ? field.getDrlPath() : c.field;
        String dataType = field != null ? field.getDataType().toUpperCase() : "NUMBER";
        String left = access(c.field, drlPath, ctx, guards);

        String right;
        if (c.valueField != null && !c.valueField.isBlank()) {
            RuleFieldCatalog other = ctx.catalog.get(c.valueField);
            right = access(c.valueField, other != null ? other.getDrlPath() : c.valueField, ctx, guards);
        } else {
            right = literal(c, dataType);
        }

        String op = negate ? negateOperator(c.operator) : checkOperator(c.operator);
        StringBuilder guard = new StringBuilder();
        for (String root : guards) {
            guard.append("this[\"").append(root).append("\"] != null && ");
        }
        // the guard is never negated: missing data makes the leaf false in both branches
        return "(" + guard + left + " " + op + " " + right + ")";
    }

    /**
     * Translate one catalog path into a typed map read, record its root as a guard, and check that every
     * segment exists on the Java types.
     */
    private String access(String fieldKey, String drlPath, Context ctx, Set<String> guards) {
        String path = drlPath.trim();
        int dot = path.indexOf('.');
        String root = (dot < 0 ? path : path.substring(0, dot)).replace("!", "").trim();
        String rest = dot < 0 ? "" : path.substring(dot + 1);   // keeps any nested "!." null-safe steps

        Class<?> type = ctx.types.get(root);
        if (type == null) {
            throw new RuleCompilationException("Field \"" + fieldKey + "\" reads root \"" + root + "\", but flow "
                    + ctx.flowCode + " has no RULE_FLOW_LOOKUP or RULE_FLOW_PROVIDED row for it. Add one for this root first.");
        }
        checkPath(fieldKey, type, rest);
        guards.add(root);

        String cast = "((" + type.getCanonicalName() + ") this[\"" + root + "\"])";
        return rest.isEmpty() ? cast : cast + "." + rest;
    }

    /** Walk {@code a.b!.c} on the Java types; every segment needs a public getter. */
    private static void checkPath(String fieldKey, Class<?> rootType, String rest) {
        if (rest.isEmpty()) {
            return;
        }
        Class<?> current = rootType;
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
            default -> throw new RuleCompilationException("Unsupported operator: " + operator);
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

    /** Per-call lookups: the flow's catalog by key, the key types and the flow code for messages. */
    private record Context(Map<String, RuleFieldCatalog> catalog, Map<String, Class<?>> types, String flowCode) {
    }
}
