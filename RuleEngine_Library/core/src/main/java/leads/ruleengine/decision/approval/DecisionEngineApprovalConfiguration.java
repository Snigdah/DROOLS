package leads.ruleengine.decision.approval;

import com.leads.changeboard.ApprovalRegisterService;
import com.leads.changeboard.hibernate.ApprovalHibernateService;
import com.leads.config.EligibleUserApiClient;
import com.leads.config.NotificationClient;
import jakarta.persistence.EntityManager;
import leads.ruleengine.decision.config.DecisionEngineProperties;
import leads.ruleengine.decision.repository.DecisionDefinitionRepository;
import leads.ruleengine.decision.service.DecisionEngineFlowResolver;
import leads.ruleengine.decision.service.DecisionBaseProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wiring for changeboard maker-checker approval of decision rule and group changes, only when
 * {@code decision-engine.approval.enabled=true}: switches on changeboard's Feign clients (eligible
 * approvers from Centrino, notifications) and the submit/approve beans. Without the
 * eligible-approver client changeboard would auto-approve every change.
 *
 * <p>The Feign clients are shared with the rule engine: when the rule engine runs
 * ({@code rule-engine.enabled}, default true) with {@code rule-engine.approval.enabled=true} it already
 * registers them, so they are registered here only otherwise (registering them twice would fail the
 * context with duplicate bean names).</p>
 *
 * <p>Beans changeboard needs in every case live in
 * {@code leads.ruleengine.autoconfigure.ChangeboardSupportAutoConfiguration}.</p>
 *
 * @author K M Farhat Snigdah
 */
public class DecisionEngineApprovalConfiguration {

    /**
     * When the decision engine registers changeboard's Feign clients itself: its approval is on, and the rule
     * engine does not register them (rule engine off, or its approval off).
     */
    public static final String FEIGN_CLIENTS_CONDITION =
            "${decision-engine.approval.enabled:false}"
                    + " and !(${rule-engine.enabled:true} and ${rule-engine.approval.enabled:false})";

    private DecisionEngineApprovalConfiguration() {
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "decision-engine.approval", name = "enabled", havingValue = "true")
    public static class Enabled {

        @Bean
        public DecisionApprovalRequestContext decisionEngineApprovalRequestContext(DecisionEngineProperties properties) {
            return new DecisionApprovalRequestContext(properties);
        }

        @Bean
        public DecisionChangeApprovalSubmitter decisionChangeApprovalSubmitter(ApprovalHibernateService approvalHibernateService,
                                                                               DecisionApprovalRequestContext requestContext,
                                                                               JdbcTemplate jdbcTemplate,
                                                                               EntityManager entityManager) {
            return new DecisionChangeApprovalSubmitter(approvalHibernateService, requestContext, jdbcTemplate, entityManager);
        }

        @Bean
        public DecisionApprovalProcessor decisionApprovalProcessor(ApprovalRegisterService approvalRegisterService,
                                                               DecisionDefinitionRepository ruleRepository,
                                                               DecisionBaseProvider ruleBaseProvider,
                                                               DecisionEngineFlowResolver flowResolver,
                                                               EntityManager entityManager) {
            return new DecisionApprovalProcessor(approvalRegisterService, ruleRepository, ruleBaseProvider,
                    flowResolver, entityManager);
        }
    }

    /**
     * changeboard's Feign clients, registered here only when the rule engine does not register them
     * already (see {@link #FEIGN_CLIENTS_CONDITION}).
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnExpression(FEIGN_CLIENTS_CONDITION)
    @EnableFeignClients(clients = {EligibleUserApiClient.class, NotificationClient.class})
    public static class FeignClients {
    }
}
