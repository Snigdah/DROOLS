package leads.ruleengine.core.service;

import leads.ruleengine.core.lookup.LookupRegistry;
import leads.ruleengine.core.model.RuleDefinition;
import leads.ruleengine.core.model.RuleFieldCatalog;
import leads.ruleengine.core.model.RuleFlow;
import leads.ruleengine.core.model.RuleGroup;
import leads.ruleengine.core.repository.RuleDefinitionRepository;
import leads.ruleengine.core.repository.RuleFieldCatalogRepository;
import leads.ruleengine.core.service.fixture.Transaction;
import leads.ruleengine.core.service.fixture.UserLimit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 4.5.6 startup safety: an ACTIVE rule stored before 4.5.6 that breaks the new type rules must not stop startup
 * (it is logged and generated as before), while a real failure (e.g. a root without a lookup) still does.
 */
class BuilderDrlUpgraderTest {

    private RuleDefinitionRepository rules;
    private BuilderDrlUpgrader upgrader;
    private RuleGroup group;

    @BeforeEach
    void setUp() {
        RuleFieldCatalogRepository catalog = mock(RuleFieldCatalogRepository.class);
        when(catalog.findForFlow(1L)).thenReturn(List.of(
                field("transaction.amount", "NUMBER", "transaction.amount"),
                field("transaction.currency", "ENUM", "transaction.currency"),
                field("unknown.value", "NUMBER", "unknown.value")));
        LookupRegistry registry = mock(LookupRegistry.class);
        when(registry.typesFor(1L)).thenReturn(Map.of("transaction", Transaction.class, "userLimit", UserLimit.class));
        rules = mock(RuleDefinitionRepository.class);
        upgrader = new BuilderDrlUpgrader(rules, new RuleDrlGenerator(catalog), registry);

        RuleFlow flow = new RuleFlow();
        flow.setId(1L);
        flow.setFlowCode("TRANSFER_TRANSACTION");
        group = new RuleGroup();
        group.setId(5L);
        group.setFlow(flow);
        group.setGroupCode("TRANSFER");
    }

    @Test
    void activeRuleBreakingOnlyTheTypeRulesDoesNotStopStartup() {
        RuleDefinition old = rule(1L, cond("transaction.amount", "==", "\"valueField\":\"transaction.currency\""));
        when(rules.findAll()).thenReturn(List.of(old));
        assertDoesNotThrow(() -> upgrader.regenerateAll());
        assertTrue(old.getDrlText().contains(").amount == (("), old.getDrlText());     // generated as before
    }

    @Test
    void realFailureStillStopsStartup() {
        RuleDefinition broken = rule(2L, cond("unknown.value", ">", "\"value\":1"));      // root without a lookup
        when(rules.findAll()).thenReturn(List.of(broken));
        assertThrows(IllegalStateException.class, () -> upgrader.regenerateAll());
    }

    private RuleDefinition rule(Long id, String condition) {
        RuleDefinition r = new RuleDefinition();
        r.setId(id);
        r.setGroup(group);
        r.setRuleName("Old rule " + id);
        r.setSourceType(RuleDefinition.SOURCE_BUILDER);
        r.setActive(true);
        r.setDrlText("// old");
        r.setSourceJson("{\"ruleName\":\"Old rule " + id + "\",\"flow\":\"TRANSFER_TRANSACTION\",\"agendaGroup\":\"TRANSFER\","
                + "\"salience\":1,\"conditionTree\":" + condition + ",\"then\":{\"decision\":\"block\",\"message\":\"x\"}}");
        return r;
    }

    private static String cond(String field, String op, String right) {
        return "{\"type\":\"CONDITION\",\"field\":\"" + field + "\",\"operator\":\"" + op + "\"," + right + "}";
    }

    private static RuleFieldCatalog field(String key, String type, String path) {
        RuleFieldCatalog c = new RuleFieldCatalog();
        c.setFieldKey(key);
        c.setLabel(key);
        c.setDataType(type);
        c.setDrlPath(path);
        c.setAllowedOps("> < >= <= == !=");
        return c;
    }
}
