package leads.ruleengine.decision.repository;

import leads.ruleengine.decision.model.DecisionGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Access to agenda groups ({@code DEFN_DECISION_GROUP}).
 *
 * @author K M Farhat Snigdah
 */
public interface DecisionGroupRepository extends JpaRepository<DecisionGroup, Long> {

    /** A flow's own groups (shared COMMON excluded - it has no flow). */
    List<DecisionGroup> findByFlow_IdOrderByOrderNoAsc(Long flowId);

    /** Shared groups (flow_id NULL) that every flow runs first. */
    List<DecisionGroup> findByFlowIsNullOrderByOrderNoAsc();

    /** A specific group of a flow, by its code. */
    Optional<DecisionGroup> findByFlow_IdAndGroupCode(Long flowId, String groupCode);

    /** A specific shared group by its code. */
    Optional<DecisionGroup> findByFlowIsNullAndGroupCode(String groupCode);
}
