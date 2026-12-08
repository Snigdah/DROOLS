package leads.ruleengine.decision.dto;

import java.util.List;

/**
 * Read model for one META_DECISION_FLOW_RESULT row (4.4.1).
 *
 * @param id        row id
 * @param flowCode  owning flow
 * @param resultKey key the value is returned under
 * @param dataType  NUMBER, INTEGER, LONG, DOUBLE, STRING or BOOLEAN, as stored
 * @param javaType  the Java type of the values (e.g. {@code java.math.BigDecimal}); {@code null} for an unknown
 *                  data type
 * @param ruleId    4.5.0: the rule that computes this key - since 4.5.2 the ACTIVE rule - or {@code null} when no
 *                  active rule computes it (the key is free for a new rule)
 * @param ruleName  that rule's name, or {@code null}
 * @param inactiveRules 4.5.2: the switched-off rules of this key (any number), in id order; never null
 *
 * @author K M Farhat Snigdah
 */
public record ResultView(
        Long id,
        String flowCode,
        String resultKey,
        String dataType,
        String javaType,
        Long ruleId,
        String ruleName,
        List<RuleRef> inactiveRules) {

    /** A rule of a result key: id and name (4.5.2). */
    public record RuleRef(Long id, String name) {
    }
}
