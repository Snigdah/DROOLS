package leads.ruleengine.core.repository;

import leads.ruleengine.core.model.RuleFlowProvided;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Access to the provided values of flows ({@code META_RULE_FLOW_PROVIDED}).
 *
 * @author K M Farhat Snigdah
 */
public interface RuleFlowProvidedRepository extends JpaRepository<RuleFlowProvided, Long> {

    /** All rows of one flow, in id order. */
    List<RuleFlowProvided> findByFlow_IdOrderByIdAsc(Long flowId);

    /** Number of rows of a flow - used to guard flow deletion (FK). */
    long countByFlow_Id(Long flowId);

    /** Hard-delete every row of a flow (force-delete of a flow). */
    void deleteByFlow_Id(Long flowId);
}
