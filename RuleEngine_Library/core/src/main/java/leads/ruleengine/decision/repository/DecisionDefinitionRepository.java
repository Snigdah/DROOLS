package leads.ruleengine.decision.repository;

import leads.ruleengine.decision.model.DecisionDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Access to stored rules ({@code DEFN_DECISION_DEFINITION}).
 *
 * @author K M Farhat Snigdah
 */
public interface DecisionDefinitionRepository extends JpaRepository<DecisionDefinition, Long> {

    /** Active rules only - these are what the running rule base is built from. */
    List<DecisionDefinition> findByActiveTrue();

    /** All rules in one exact group (active and inactive) - the admin list, so toggles are visible. */
    List<DecisionDefinition> findByGroup_IdOrderByRuleNameAsc(Long groupId);

    /** A rule by (group, name) - the per-group uniqueness key used on save. */
    Optional<DecisionDefinition> findByGroup_IdAndRuleName(Long groupId, String ruleName);

    /** Every rule row for a group (active or not) - used to guard group deletion (FK). */
    long countByGroup_Id(Long groupId);

    /** Every rule (active or not) that computes a result key (4.5.2: a key may have several rules). */
    List<DecisionDefinition> findByResultId(Long resultId);

    /** The active rule(s) of a result key - at most one in a valid rule set (4.5.2). */
    List<DecisionDefinition> findByResultIdAndActiveTrue(Long resultId);

    /** Every rule mapped to a result key. */
    List<DecisionDefinition> findByResultIdIsNotNull();

    /** Hard-delete every rule row of a group (used by force-delete of a group). */
    void deleteByGroup_Id(Long groupId);
}
