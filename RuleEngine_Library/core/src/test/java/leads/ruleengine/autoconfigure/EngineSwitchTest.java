package leads.ruleengine.autoconfigure;

import leads.ruleengine.core.config.RuleEngineAutoConfiguration;
import leads.ruleengine.decision.approval.DecisionEngineApprovalConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The master switches of the two engines (4.4.0):
 * {@code rule-engine.enabled} (default true) and {@code decision-engine.enabled} (default false),
 * and who registers changeboard's Feign clients when approval is on.
 */
class EngineSwitchTest {

    // ---------------------------------------------------------------- master switches

    @Test
    void ruleEngineIsOnByDefaultAndWhenTheKeyIsMissing() {
        ConditionalOnProperty c = RuleEngineAutoConfiguration.class.getAnnotation(ConditionalOnProperty.class);
        assertThat(c).isNotNull();
        assertThat(c.prefix()).isEqualTo("rule-engine");
        assertThat(c.name()).containsExactly("enabled");
        assertThat(c.havingValue()).isEqualTo("true");
        assertThat(c.matchIfMissing()).isTrue();
    }

    @Test
    void decisionEngineIsOffByDefault() {
        ConditionalOnProperty c = DecisionEngineAutoConfiguration.class.getAnnotation(ConditionalOnProperty.class);
        assertThat(c).isNotNull();
        assertThat(c.prefix()).isEqualTo("decision-engine");
        assertThat(c.name()).containsExactly("enabled");
        assertThat(c.havingValue()).isEqualTo("true");
        assertThat(c.matchIfMissing()).isFalse();
    }

    @Test
    void bothEnginesOffLoadNothing() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RuleEngineAutoConfiguration.class,
                        DecisionEngineAutoConfiguration.class))
                .withPropertyValues("rule-engine.enabled=false")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).doesNotHaveBean(RuleEngineAutoConfiguration.class);
                    assertThat(ctx).doesNotHaveBean(DecisionEngineAutoConfiguration.class);
                    assertThat(ctx).doesNotHaveBean("ruleEngineLookupExecutor");
                    assertThat(ctx).doesNotHaveBean("decisionEngineLookupExecutor");
                });
    }

    // ---------------------------------------------------------------- Feign clients: registered exactly once

    /** Same condition as DecisionEngineApprovalConfiguration.FeignClients, with a marker bean instead of Feign. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnExpression(DecisionEngineApprovalConfiguration.FEIGN_CLIENTS_CONDITION)
    static class DecisionRegistersFeign {
        @Bean
        String decisionFeignMarker() {
            return "decision";
        }
    }

    private final ApplicationContextRunner feign = new ApplicationContextRunner()
            .withUserConfiguration(DecisionRegistersFeign.class);

    @Test
    void decisionApprovalOffNeverRegistersFeign() {
        feign.run(ctx -> assertThat(ctx).doesNotHaveBean("decisionFeignMarker"));
    }

    @Test
    void decisionApprovalOnAndRuleApprovalOffRegistersFeign() {
        feign.withPropertyValues("decision-engine.approval.enabled=true")
                .run(ctx -> assertThat(ctx).hasBean("decisionFeignMarker"));
    }

    @Test
    void ruleEngineWithApprovalAlreadyRegistersFeign() {
        feign.withPropertyValues("decision-engine.approval.enabled=true", "rule-engine.approval.enabled=true")
                .run(ctx -> assertThat(ctx).doesNotHaveBean("decisionFeignMarker"));
        feign.withPropertyValues("decision-engine.approval.enabled=true", "rule-engine.approval.enabled=true",
                        "rule-engine.enabled=true")
                .run(ctx -> assertThat(ctx).doesNotHaveBean("decisionFeignMarker"));
    }

    @Test
    void ruleEngineOffLeavesFeignToTheDecisionEngine() {
        feign.withPropertyValues("decision-engine.approval.enabled=true", "rule-engine.approval.enabled=true",
                        "rule-engine.enabled=false")
                .run(ctx -> assertThat(ctx).hasBean("decisionFeignMarker"));
    }
}
