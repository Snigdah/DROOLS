package leads.ruleengine.decision.repository;

import leads.ruleengine.decision.model.DecisionFlowProvided;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Access to the provided values of flows ({@code META_DECISION_FLOW_PROVIDED}).
 *
 * @author K M Farhat Snigdah
 */
public interface DecisionFlowProvidedRepository extends JpaRepository<DecisionFlowProvided, Long> {

    /** All rows of one flow, in id order. */
    List<DecisionFlowProvided> findByFlow_IdOrderByIdAsc(Long flowId);

    /** Number of rows of a flow - used to guard flow deletion (FK). */
    long countByFlow_Id(Long flowId);

    /** Hard-delete every row of a flow (force-delete of a flow). */
    void deleteByFlow_Id(Long flowId);
}
