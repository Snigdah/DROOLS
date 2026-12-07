package leads.ruleengine.decision.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * JSON body for adding a lookup to a flow ({@code POST /admin/decision/flows/{flowCode}/lookups}). A value the caller
 * passes itself is added with {@link ProvidedRequest} instead.
 *
 * <p>{@code params} lists the method's parameters in declaration order: the first entry is position 1. Leave it
 * out (or empty) for a no-argument method.</p>
 *
 * <pre>
 * {
 *   "serviceClass": "com.leads.admission.lookup.StudentLookupService",
 *   "methodName":   "getStudent",
 *   "targetName":   "student",
 *   "params": [
 *     { "paramType": "com.leads.admission.lookup.dto.GetStudent" },
 *     { "paramType": "java.lang.Integer", "sourceProperty": "employeeId" },
 *     { "paramType": "com.leads.admission.lookup.dto.GetProfile" },
 *     { "paramType": "java.lang.String",  "sourceProperty": "shift" }
 *   ]
 * }
 * </pre>
 *
 * @param serviceClass FQN of the Spring bean class holding the method
 * @param methodName   method name in {@code serviceClass}
 * @param targetName   context-map key and root of the rule paths that read the result
 * @param params       the method's parameters in order; null or empty for a no-argument method
 *
 * @author K M Farhat Snigdah
 */
public record LookupRequest(
        @NotBlank String serviceClass,
        @NotBlank String methodName,
        @NotBlank String targetName,
        List<@Valid LookupParamRequest> params) {
}
