package leads.ruleengine.decision.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * JSON body for saving a rule into a group. The target group is the {@code groupId} path variable
 * ({@code POST /admin/decision/groups/{groupId}/rules}); on update ({@code PUT /admin/decision/rules/{id}}) the group
 * stays the rule's current group.
 *
 * <p>{@code sourceJson} is the builder's output; the engine generates the DRL from it. A rule must live in a
 * flow group (the flow's field catalog resolves its fields).</p>
 *
 * @author K M Farhat Snigdah
 */
public record DecisionDefinitionRequest(
        @NotBlank String ruleName,
        String sourceJson,
        String createdBy) {
}
