package leads.ruleengine.decision.repository;

import leads.ruleengine.decision.model.DecisionFlowResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Access to the result keys of flows ({@code META_DECISION_FLOW_RESULT}, 4.4.1).
 *
 * @author K M Farhat Snigdah
 */
public interface DecisionFlowResultRepository extends JpaRepository<DecisionFlowResult, Long> {

    /** All result keys of one flow, in id order. */
    List<DecisionFlowResult> findByFlow_IdOrderByIdAsc(Long flowId);

    /** One key of a flow by name (4.5.0: the key a rule computes). */
    Optional<DecisionFlowResult> findByFlow_IdAndResultKey(Long flowId, String resultKey);

    /** Number of rows of a flow - used to guard flow deletion (FK). */
    long countByFlow_Id(Long flowId);

    /** Hard-delete every row of a flow (force-delete of a flow). */
    void deleteByFlow_Id(Long flowId);
}
