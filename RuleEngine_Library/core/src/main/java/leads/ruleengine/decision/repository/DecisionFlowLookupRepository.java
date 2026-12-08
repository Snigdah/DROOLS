package leads.ruleengine.decision.repository;

import leads.ruleengine.decision.model.DecisionFlowLookup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Access to the lookups of flows ({@code META_DECISION_FLOW_LOOKUP}).
 *
 * @author K M Farhat Snigdah
 */
public interface DecisionFlowLookupRepository extends JpaRepository<DecisionFlowLookup, Long> {

    /** All rows of one flow, in id order. */
    List<DecisionFlowLookup> findByFlow_IdOrderByIdAsc(Long flowId);

    /** Number of rows of a flow - used to guard flow deletion (FK). */
    long countByFlow_Id(Long flowId);

    /** Hard-delete every row of a flow (force-delete of a flow). */
    void deleteByFlow_Id(Long flowId);
}
