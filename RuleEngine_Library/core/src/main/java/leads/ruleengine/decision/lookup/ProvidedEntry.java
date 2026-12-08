package leads.ruleengine.decision.lookup;

/**
 * One resolved provided row: a key the caller passes in {@code execute(request, provided)} and the class
 * its value must have. There is nothing to call; the type feeds the DRL generator and the runtime check.
 *
 * @param rowId  META_DECISION_FLOW_PROVIDED.ID
 * @param flowId owning flow
 * @param root   TARGET_NAME - the context-map key
 * @param type   PROVIDED_TYPE, loaded
 *
 * @author K M Farhat Snigdah
 */
public record ProvidedEntry(Long rowId, Long flowId, String root, Class<?> type) {
}
