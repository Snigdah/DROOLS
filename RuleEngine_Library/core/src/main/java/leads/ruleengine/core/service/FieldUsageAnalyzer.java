package leads.ruleengine.core.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import leads.ruleengine.core.dto.BuilderRuleSpec;
import leads.ruleengine.core.dto.ConditionGroup;
import leads.ruleengine.core.dto.ConditionLeaf;
import leads.ruleengine.core.dto.ConditionNode;
import leads.ruleengine.core.model.RuleDefinition;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Answers "which fields does this one builder rule read?" by walking its whole condition tree (AND/OR, any
 * depth) and collecting every leaf's {@code field} and {@code valueField}.
 *
 * <p>Returns {@link Optional#empty()} when the rule's SOURCE_JSON cannot be read; the caller then treats the
 * flow as "run every lookup". Hand-written DRL rules are out of scope in 4.0.0 (they never fire), so they
 * read nothing: an empty set.</p>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class FieldUsageAnalyzer {

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Field keys the rule reads, or empty if that cannot be proven. */
    public Optional<Set<String>> fieldsOf(RuleDefinition rule) {
        if (!RuleDefinition.SOURCE_BUILDER.equals(rule.getSourceType())) {
            return Optional.of(Set.of());
        }
        try {
            BuilderRuleSpec spec = objectMapper.readValue(rule.getSourceJson(), BuilderRuleSpec.class);
            Set<String> out = new TreeSet<>();
            walk(spec.conditionTree, out);
            return Optional.of(out);
        } catch (Exception e) {
            return Optional.empty();                             // unreadable -> unknown
        }
    }

    private void walk(ConditionNode node, Set<String> out) {
        if (node instanceof ConditionLeaf leaf) {
            if (leaf.field != null && !leaf.field.isBlank()) {
                out.add(leaf.field);
            }
            if (leaf.valueField != null && !leaf.valueField.isBlank()) {
                out.add(leaf.valueField);                        // field-to-field compare
            }
        } else if (node instanceof ConditionGroup group && group.children != null) {
            group.children.forEach(child -> walk(child, out));
        }
    }
}
