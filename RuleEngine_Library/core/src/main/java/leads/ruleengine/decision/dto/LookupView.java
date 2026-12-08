package leads.ruleengine.decision.dto;

import java.util.List;

/**
 * Read model for one META_DECISION_FLOW_LOOKUP row, its parameters and what the registry resolved them to.
 *
 * @param id               row id
 * @param flowCode         owning flow
 * @param serviceClass     bean class
 * @param methodName       method
 * @param targetName       context-map key
 * @param params           the method's parameters in position order (empty for a no-argument method)
 * @param valueType        the method's return type; null when the row is not resolved
 * @param copiedProperties every request property the call reads, over all parameters
 * @param warnings         non-fatal findings, e.g. a DTO property with no source in the request
 *
 * @author K M Farhat Snigdah
 */
public record LookupView(
        Long id,
        String flowCode,
        String serviceClass,
        String methodName,
        String targetName,
        List<LookupParamView> params,
        String valueType,
        List<String> copiedProperties,
        List<String> warnings) {
}
