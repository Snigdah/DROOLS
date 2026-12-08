package leads.ruleengine.decision.dto;

/**
 * Read model for one META_DECISION_FLOW_PROVIDED row.
 *
 * @param id           row id
 * @param flowCode     owning flow
 * @param targetName   context-map key the caller passes the value under
 * @param providedType declared class of the value
 * @param resolved     true when the class was found and the row is live in the registry
 *
 * @author K M Farhat Snigdah
 */
public record ProvidedView(
        Long id,
        String flowCode,
        String targetName,
        String providedType,
        boolean resolved) {
}
