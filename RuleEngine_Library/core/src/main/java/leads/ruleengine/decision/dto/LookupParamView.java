package leads.ruleengine.decision.dto;

import java.util.List;

/**
 * Read model for one META_DECISION_FLOW_LOOKUP_PARAM row and how the registry builds the argument.
 *
 * @param position       1-based position in the method's parameter list
 * @param paramType      declared parameter type, as stored
 * @param sourceProperty request property of value mode; null in DTO mode
 * @param mode           {@code DTO} or {@code VALUE}
 * @param readProperties request properties the argument reads (copied ones in DTO mode, the source property in
 *                       value mode); empty when the row is not resolved
 *
 * @author K M Farhat Snigdah
 */
public record LookupParamView(
        Integer position,
        String paramType,
        String sourceProperty,
        String mode,
        List<String> readProperties) {
}
