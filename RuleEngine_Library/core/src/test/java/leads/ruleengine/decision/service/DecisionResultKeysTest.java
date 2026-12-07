package leads.ruleengine.decision.service;

import leads.ruleengine.decision.exception.ResultKeyInUseException;
import leads.ruleengine.decision.model.DecisionDefinition;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 4.5.2: several rules may compute one result key, but only one of them may be active. */
class DecisionResultKeysTest {

    @Test
    void oneActiveAndAnyNumberOfInactiveRulesPerKeyIsFine() {
        assertDoesNotThrow(() -> DecisionResultKeys.checkOneActivePerKey(List.of(
                rule(1L, "Fee v1", 11L, false),
                rule(2L, "Fee v2", 11L, true),
                rule(3L, "Fee v3", 11L, false),
                rule(4L, "Tier", 12L, true),
                rule(5L, "Old tier", 12L, false))));
    }

    @Test
    void keyWithOnlyInactiveRulesAndRulesWithoutKeyAreIgnored() {
        assertDoesNotThrow(() -> DecisionResultKeys.checkOneActivePerKey(List.of(
                rule(1L, "Fee v1", 11L, false),
                rule(2L, "Fee v2", 11L, false),
                rule(3L, "Hand-written A", null, true),
                rule(4L, "Hand-written B", null, true))));
    }

    @Test
    void twoActiveRulesOfOneKeyAreRejectedWithTheirNames() {
        ResultKeyInUseException e = assertThrows(ResultKeyInUseException.class, () -> DecisionResultKeys.checkOneActivePerKey(List.of(
                rule(1L, "Fee v1", 11L, true),
                rule(2L, "Fee v2", 11L, true),
                rule(3L, "Tier", 12L, true))));
        assertTrue(e.getMessage().contains("'Fee v1' (id 1)"), e.getMessage());
        assertTrue(e.getMessage().contains("'Fee v2' (id 2)"), e.getMessage());
        assertTrue(!e.getMessage().contains("Tier"), e.getMessage());
    }

    @Test
    void aNewActiveRuleCountsToo() {
        List<DecisionDefinition> set = new ArrayList<>(List.of(rule(1L, "Fee v1", 11L, true)));
        set.add(rule(null, "Fee v2", 11L, true));
        ResultKeyInUseException e = assertThrows(ResultKeyInUseException.class, () -> DecisionResultKeys.checkOneActivePerKey(set));
        assertTrue(e.getMessage().contains("'Fee v2' (new)"), e.getMessage());
    }

    private static DecisionDefinition rule(Long id, String name, Long resultId, boolean active) {
        DecisionDefinition r = new DecisionDefinition();
        r.setId(id);
        r.setRuleName(name);
        r.setResultId(resultId);
        r.setActive(active);
        return r;
    }
}
