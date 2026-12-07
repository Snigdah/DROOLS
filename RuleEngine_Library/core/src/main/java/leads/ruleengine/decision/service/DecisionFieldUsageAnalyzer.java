package leads.ruleengine.decision.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import leads.ruleengine.decision.dto.BuilderRuleSpec;
import leads.ruleengine.decision.model.DecisionDefinition;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;

/**
 * Answers "which fields does this one decision rule read?" - every field of every branch condition (AND/OR, any
 * depth, incl. field-to-field compares) and every field its values read (FIELD values, operands of arithmetic,
 * conditions used as BOOLEAN values). 4.5.0: values count too, because a value is computed from the context.
 *
 * <p>Returns {@link Optional#empty()} when the rule's SOURCE_JSON cannot be read; the caller then treats the
 * flow as "run every lookup". Hand-written DRL rules are out of scope (they never fire), so they read nothing:
 * an empty set.</p>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class DecisionFieldUsageAnalyzer {

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Field keys the rule reads, or empty if that cannot be proven. */
    public Optional<Set<String>> fieldsOf(DecisionDefinition rule) {
        if (!DecisionDefinition.SOURCE_BUILDER.equals(rule.getSourceType())) {
            return Optional.of(Set.of());
        }
        try {
            BuilderRuleSpec spec = objectMapper.readValue(rule.getSourceJson(), BuilderRuleSpec.class);
            return Optional.of(DecisionDrlGenerator.fieldsOf(spec));
        } catch (Exception e) {
            return Optional.empty();                             // unreadable -> unknown
        }
    }
}
