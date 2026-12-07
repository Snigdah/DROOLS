package leads.ruleengine.decision.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * JSON body for declaring a provided value of a flow ({@code POST /admin/decision/flows/{flowCode}/provided}): the caller
 * passes it in {@code execute(request, Map.of(targetName, value))}; the library never looks it up.
 *
 * @param targetName   context-map key and root of the rule paths that read the value
 * @param providedType FQN of the class the caller passes
 *
 * @author K M Farhat Snigdah
 */
public record ProvidedRequest(
        @NotBlank String targetName,
        @NotBlank String providedType) {
}
