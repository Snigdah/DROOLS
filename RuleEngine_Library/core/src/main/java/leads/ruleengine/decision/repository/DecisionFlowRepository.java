package leads.ruleengine.decision.repository;

import leads.ruleengine.decision.model.DecisionFlow;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Access to the flow master ({@code META_DECISION_FLOW}) - also the router, since {@code requestClass}
 * lives here.
 *
 * @author K M Farhat Snigdah
 */
public interface DecisionFlowRepository extends JpaRepository<DecisionFlow, Long> {

    /** Lookup by flow code (the stable flow identity used in admin paths). */
    Optional<DecisionFlow> findByFlowCode(String flowCode);

    /** Lookup by request class - the execute() routing key. */
    Optional<DecisionFlow> findByRequestClass(String requestClass);
}
