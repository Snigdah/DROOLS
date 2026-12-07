package leads.ruleengine.decision.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * One parameter of a lookup method in {@link LookupRequest}. Its position is its index in the list (first = 1).
 *
 * @param paramType      the parameter type as declared: a FQN ({@code java.lang.Integer}, {@code com.x.GetStudent})
 *                       or a primitive name ({@code int})
 * @param sourceProperty request property whose value is passed (value mode); null or blank for DTO mode, where a new
 *                       {@code paramType} is filled from same-named request properties
 *
 * @author K M Farhat Snigdah
 */
public record LookupParamRequest(
        @NotBlank String paramType,
        String sourceProperty) {
}
