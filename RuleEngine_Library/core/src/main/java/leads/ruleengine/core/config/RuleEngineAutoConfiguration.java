package leads.ruleengine.core.config;

import leads.ruleengine.core.context.GlobalContext;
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
 * Single entry point that wires the rule engine into any consuming microservice.
 *
 * <p>Registered in {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}.
 * The consumer adds the {@code com.leads:rule-engine} dependency and everything below
 * self-registers - no glue code, same idea as the AuthZ library.</p>
 *
 * <p><b>Why this goes beyond the AuthZ pattern:</b> AuthZ is stateless and ships no JPA.
 * This library ships its OWN entities ({@code rule_flow}, {@code rule_group},
 * {@code rule_definition}, {@code rule_field_catalog}), which live in
 * {@code leads.ruleengine.core.model} - a different package from the host app. Spring would not
 * scan them by default, so we explicitly point {@link EntityScan} and {@link EnableJpaRepositories}
 * at the library packages. The consumer keeps its own {@code @SpringBootApplication} scanning its
 * own business entities; both coexist.</p>
 *
 * <p>{@link ComponentScan} picks up the library's services, controllers, context loaders
 * and exception handling. It is scoped to {@code leads.ruleengine.core}, so it never
 * reaches - and never clashes with - the consumer's own components.</p>
 *
 * <p><b>On by default</b> ({@code rule-engine.enabled=true}, also when the property is missing), so every
 * existing service starts unchanged. A service that uses only the decision engine sets
 * {@code rule-engine.enabled: false}: then none of the rule engine's beans, entities, endpoints or
 * {@code RULE_*} table reads exist.</p>
 *
 * @author K M Farhat Snigdah
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "rule-engine", name = "enabled", havingValue = "true", matchIfMissing = true)
@ComponentScan(basePackages = "leads.ruleengine.core")
@EntityScan(basePackages = "leads.ruleengine.core.model")
@EnableJpaRepositories(basePackages = "leads.ruleengine.core.repository")
@EnableConfigurationProperties(RuleEngineProperties.class)
public class RuleEngineAutoConfiguration {

    /**
     * The shared reference-data registry rules read as a {@code global}. Plain object
     * (not component-scanned) so it is exposed as an explicit bean here. Populated at
     * startup by {@code GlobalContextLoader}.
     */
    @Bean
    public GlobalContext globalContext() {
        return new GlobalContext();
    }

    /**
     * Runs the lookup methods of one request in parallel: one virtual thread per lookup, so each
     * {@code @Transactional} lookup gets its own transaction. Owned by the library, shut down with the context.
     */
    @Bean(name = "ruleEngineLookupExecutor", destroyMethod = "shutdown")
    public ExecutorService ruleEngineLookupExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
