package leads.ruleengine.decision.approval;

import com.leads.changeboard.ApprovalRegisterService;
import com.leads.model.ApprovalStatus;
import jakarta.persistence.EntityManager;
import leads.ruleengine.decision.model.DecisionDefinition;
import leads.ruleengine.decision.repository.DecisionDefinitionRepository;
import leads.ruleengine.decision.service.DecisionEngineFlowResolver;
import leads.ruleengine.decision.service.DecisionBaseProvider;
import leads.ruleengine.decision.service.DecisionResultKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * Runs a checker's decision for a decision-engine approval set, in THIS service.
 *
 * <p>It must run here, not in Sentinel: on final approval changeboard rebuilds the rule/group
 * entity from its class name and writes the rule tables, and only this service has those classes
 * and the live rule base.</p>
 *
 * <p>One transaction: changeboard records the decision (and on final approval applies the change);
 * then the whole active rule set is compiled. If it no longer compiles - or, since 4.5.2, two active rules now
 * compute the same result key - the exception rolls the approval back, so a broken rule set can never be approved
 * into the tables. After commit the rule
 * base and routing are reloaded so the approved change is live immediately.</p>
 *
 * @author K M Farhat Snigdah
 */
public class DecisionApprovalProcessor {

    private static final Logger log = LoggerFactory.getLogger(DecisionApprovalProcessor.class);

    private final ApprovalRegisterService approvalRegisterService;
    private final DecisionDefinitionRepository ruleRepository;
    private final DecisionBaseProvider ruleBaseProvider;
    private final DecisionEngineFlowResolver flowResolver;
    private final EntityManager entityManager;

    public DecisionApprovalProcessor(ApprovalRegisterService approvalRegisterService,
                                 DecisionDefinitionRepository ruleRepository,
                                 DecisionBaseProvider ruleBaseProvider,
                                 DecisionEngineFlowResolver flowResolver,
                                 EntityManager entityManager) {
        this.approvalRegisterService = approvalRegisterService;
        this.ruleRepository = ruleRepository;
        this.ruleBaseProvider = ruleBaseProvider;
        this.flowResolver = flowResolver;
        this.entityManager = entityManager;
    }

    /** Same parameters as changeboard's {@code processApproval} (and Sentinel's endpoint). */
    @Transactional
    public void process(Long officeId, Long appId, Long setId, Integer approvalLevel, Integer nextApprovalLevel,
                        String remarks, String userId, Integer approvalFlag) {
        approvalRegisterService.processApproval(officeId, appId, setId, approvalLevel, nextApprovalLevel,
                remarks, userId, approvalFlag);

        if (approvalFlag != null && approvalFlag == ApprovalStatus.APPROVED.getValue()) {
            // On a final approval changeboard has just written the rule tables in this transaction.
            entityManager.flush();
            List<DecisionDefinition> active = ruleRepository.findByActiveTrue();
            // 4.5.2: two sets submitted while both were valid may now switch on two rules of one result key
            DecisionResultKeys.checkOneActivePerKey(active);
            ruleBaseProvider.validate(active);
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                reloadAll();
            }
        });
        log.info("Approval set {} processed by {} (flag={}); rule base reload scheduled after commit.",
                setId, userId, approvalFlag);
    }

    /** Rebuild the rule base and routing from the tables (also exposed for manual use). */
    public void reloadAll() {
        flowResolver.reload();
        ruleBaseProvider.reload();
    }
}
