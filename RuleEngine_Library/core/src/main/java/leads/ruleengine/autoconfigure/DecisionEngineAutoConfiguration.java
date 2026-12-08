package leads.ruleengine.autoconfigure;

import leads.ruleengine.decision.config.DecisionEngineProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Wires the decision engine ({@code decisionEngine.execute(request)}) into a consuming microservice.
 *
 * <p>The decision engine is a separate copy of the rule engine with its own seven tables
 * ({@code META_DECISION_FLOW}, {@code DEFN_DECISION_GROUP}, {@code DEFN_DECISION_DEFINITION}, {@code META_DECISION_FIELD_CATALOG},
 * {@code META_DECISION_FLOW_LOOKUP}, {@code META_DECISION_FLOW_LOOKUP_PARAM}, {@code META_DECISION_FLOW_PROVIDED}), its own
 * lookup registry, routing, Drools rule base, admin API ({@code /admin/decision/**}) and maker-checker
 * approval. It shares nothing mutable with the rule engine, so the two run side by side.</p>
 *
 * <p><b>Off by default</b> ({@code decision-engine.enabled=false}): then none of its entities, repositories,
 * beans or endpoints exist, so a service that has not created the DECISION_* tables starts exactly as before.
 * Switch it on with:</p>
 * <pre>
 * decision-engine:
 *   enabled: true
 * </pre>
 *
 * <p>Like {@code ChangeboardSupportAutoConfiguration}, this class lives outside the scanned package
 * {@code leads.ruleengine.decision}, so the component scan below does not pick it up a second time.
 * {@link EntityScan} and {@link EnableJpaRepositories} add the decision packages next to the rule engine's
 * ({@code leads.ruleengine.core.*}); both sets of entities and repositories coexist.</p>
 *
 * @author K M Farhat Snigdah
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "decision-engine", name = "enabled", havingValue = "true")
@ComponentScan(basePackages = "leads.ruleengine.decision")
@EntityScan(basePackages = "leads.ruleengine.decision.model")
@EnableJpaRepositories(basePackages = "leads.ruleengine.decision.repository")
@EnableConfigurationProperties(DecisionEngineProperties.class)
public class DecisionEngineAutoConfiguration {

    /**
     * Runs the lookup methods of one decision request in parallel: one virtual thread per lookup, so each
     * {@code @Transactional} lookup gets its own transaction. Separate from the rule engine's
     * {@code ruleEngineLookupExecutor}; shut down with the context.
     */
    @Bean(name = "decisionEngineLookupExecutor", destroyMethod = "shutdown")
    public ExecutorService decisionEngineLookupExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
