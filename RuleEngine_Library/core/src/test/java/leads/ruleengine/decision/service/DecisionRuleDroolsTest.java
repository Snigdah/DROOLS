package leads.ruleengine.decision.service;

import leads.ruleengine.decision.context.DecisionOutput;
import leads.ruleengine.decision.exception.RuleCompilationException;
import leads.ruleengine.decision.model.DecisionFieldCatalog;
import leads.ruleengine.decision.model.DecisionFlowResult;
import leads.ruleengine.decision.repository.DecisionFieldCatalogRepository;
import leads.ruleengine.decision.repository.DecisionFlowResultRepository;
import leads.ruleengine.decision.service.fixture.Transaction;
import leads.ruleengine.decision.service.fixture.UserLimit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kie.api.KieServices;
import org.kie.api.builder.KieBuilder;
import org.kie.api.builder.KieFileSystem;
import org.kie.api.builder.Message;
import org.kie.api.builder.ReleaseId;
import org.kie.api.runtime.KieContainer;
import org.kie.api.runtime.KieSession;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 4.5.0 return-based decision rules, end to end: the generator turns SOURCE_JSON into DRL, Drools 10 compiles it,
 * and firing it on a context map sets the result key - if / else-if / else, arithmetic, conditions as BOOLEAN
 * values, null handling and type conversion. Also the save-time checks (key, types, old block/allow format).
 */
class DecisionRuleDroolsTest {

    private static final AtomicInteger BUILD = new AtomicInteger();
    private static final List<String> KEYS = List.of("approvedLimit", "tier", "approved", "count");

    private DecisionDrlGenerator generator;
    private final Map<String, Class<?>> types = Map.of("transaction", Transaction.class, "userLimit", UserLimit.class);

    @BeforeEach
    void setUp() {
        DecisionFieldCatalogRepository catalog = mock(DecisionFieldCatalogRepository.class);
        when(catalog.findForFlow(1L)).thenReturn(List.of(
                field("transaction.amount", "NUMBER", "transaction.amount"),
                field("transaction.currency", "ENUM", "transaction.currency"),
                field("userLimit.limit", "NUMBER", "userLimit!.limit"),
                field("userLimit.limt", "NUMBER", "userLimit!.limt")));
        Map<String, DecisionFlowResult> keys = Map.of(
                "approvedLimit", key(11L, "approvedLimit", "NUMBER"),
                "tier", key(12L, "tier", "STRING"),
                "approved", key(13L, "approved", "BOOLEAN"),
                "count", key(14L, "count", "INTEGER"));
        DecisionFlowResultRepository results = mock(DecisionFlowResultRepository.class);
        when(results.findByFlow_IdAndResultKey(eq(1L), anyString()))
                .thenAnswer(inv -> Optional.ofNullable(keys.get(inv.<String>getArgument(1))));
        generator = new DecisionDrlGenerator(catalog, results);
    }

    // ---- values ---------------------------------------------------------------------------------

    private static final String TIER = """
            {"ruleName":"Tier","resultKey":"tier","branches":[
              {"when":{"type":"CONDITION","field":"transaction.amount","operator":">","value":100000},
               "value":{"type":"LITERAL","value":"PLATINUM"}},
              {"when":{"type":"CONDITION","field":"transaction.amount","operator":">","value":10000},
               "value":{"type":"LITERAL","value":"GOLD"}}],
             "otherwise":{"type":"LITERAL","value":"CLASSIC"}}
            """;

    @Test
    void ifElseIfElseTakesTheFirstBranchThatHolds() {
        assertEquals("PLATINUM", fire(TIER, ctx("200000", "BDT", "1000")).get("tier"));
        assertEquals("GOLD", fire(TIER, ctx("20000", "BDT", "1000")).get("tier"));
        assertEquals("CLASSIC", fire(TIER, ctx("500", "BDT", "1000")).get("tier"));
    }

    @Test
    void generatedDrlHasOneRulePerBranchAndNoSalience() {
        String drl = generate(TIER);
        assertTrue(drl.contains("rule \"FLOW.GROUP::Tier #1\""), drl);
        assertTrue(drl.contains("rule \"FLOW.GROUP::Tier #2\""), drl);
        assertTrue(drl.contains("rule \"FLOW.GROUP::Tier - otherwise\""), drl);
        assertTrue(drl.contains("not java.util.Map("), drl);
        assertTrue(drl.contains("result.set(\"tier\", DecisionValues.as(\"PLATINUM\", \"STRING\"))"), drl);
        assertTrue(drl.contains("this[\"" + DecisionDrlGenerator.FLOW_KEY + "\"] == \"1\""), drl);
        assertTrue(!drl.contains("salience"), drl);
    }

    @Test
    void noBranchHoldsAndNoOtherwiseGivesNull() {
        String spec = """
                {"ruleName":"Tier","resultKey":"tier","branches":[
                  {"when":{"type":"CONDITION","field":"transaction.amount","operator":">","value":100000},
                   "value":{"type":"LITERAL","value":"PLATINUM"}}]}
                """;
        Map<String, Object> out = fire(spec, ctx("500", "BDT", "1000"));
        assertTrue(out.containsKey("tier"));
        assertNull(out.get("tier"));
    }

    @Test
    void earlierBranchWithMissingDataFallsThroughToTheNext() {
        String spec = """
                {"ruleName":"Fallback","resultKey":"tier","branches":[
                  {"when":{"type":"CONDITION","field":"userLimit.limit","operator":">","value":0},
                   "value":{"type":"LITERAL","value":"A"}},
                  {"when":{"type":"CONDITION","field":"transaction.amount","operator":">","value":0},
                   "value":{"type":"LITERAL","value":"B"}}]}
                """;
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("transaction", new Transaction(new BigDecimal("50"), "BDT"));      // no userLimit
        assertEquals("B", fire(spec, ctx).get("tier"));
        assertEquals("A", fire(spec, ctx("50", "BDT", "10")).get("tier"));
    }

    @Test
    void arithmeticWithBrackets() {
        // (userLimit.limit * 3) - transaction.amount
        String spec = """
                {"ruleName":"Limit","resultKey":"approvedLimit","otherwise":
                  {"type":"OP","op":"-",
                   "left":{"type":"OP","op":"*","left":{"type":"FIELD","field":"userLimit.limit"},
                                                "right":{"type":"LITERAL","value":3}},
                   "right":{"type":"FIELD","field":"transaction.amount"}}}
                """;
        assertEquals(0, new BigDecimal("2500").compareTo((BigDecimal) fire(spec, ctx("500", "BDT", "1000")).get("approvedLimit")));
        Map<String, Object> noLimit = new HashMap<>();
        noLimit.put("transaction", new Transaction(new BigDecimal("500"), "BDT"));
        assertNull(fire(spec, noLimit).get("approvedLimit"));                      // null operand -> null
    }

    @Test
    void divisionByZeroGivesNull() {
        String spec = """
                {"ruleName":"Div","resultKey":"approvedLimit","otherwise":
                  {"type":"OP","op":"/","left":{"type":"FIELD","field":"transaction.amount"},
                                        "right":{"type":"LITERAL","value":0}}}
                """;
        assertNull(fire(spec, ctx("500", "BDT", "1000")).get("approvedLimit"));
    }

    @Test
    void integerKeyIsRoundedHalfUp() {
        String spec = """
                {"ruleName":"Count","resultKey":"count","otherwise":
                  {"type":"OP","op":"/","left":{"type":"FIELD","field":"transaction.amount"},
                                        "right":{"type":"LITERAL","value":4}}}
                """;
        assertEquals(3, fire(spec, ctx("10", "BDT", "1000")).get("count"));          // 2.5 -> 3
    }

    @Test
    void conditionAsBooleanValue() {
        String spec = """
                {"ruleName":"Approved","resultKey":"approved","otherwise":
                  {"type":"CONDITION","condition":{"type":"GROUP","operator":"AND","children":[
                    {"type":"CONDITION","field":"transaction.currency","operator":"==","value":"BDT"},
                    {"type":"CONDITION","field":"transaction.amount","operator":"<=","valueField":"userLimit.limit"}]}}}
                """;
        assertEquals(Boolean.TRUE, fire(spec, ctx("500", "BDT", "1000")).get("approved"));
        assertEquals(Boolean.FALSE, fire(spec, ctx("5000", "BDT", "1000")).get("approved"));
        assertEquals(Boolean.FALSE, fire(spec, ctx("500", "USD", "1000")).get("approved"));
        Map<String, Object> noLimit = new HashMap<>();
        noLimit.put("transaction", new Transaction(new BigDecimal("500"), "BDT"));
        assertEquals(Boolean.FALSE, fire(spec, noLimit).get("approved"));           // missing data -> false
    }

    @Test
    void everyKeyIsReturnedAndOnlyTheRulesKeyIsSet() {
        Map<String, Object> out = fire(TIER, ctx("200000", "BDT", "1000"));
        assertEquals(KEYS, List.copyOf(out.keySet()));
        assertNull(out.get("approvedLimit"));
    }

    @Test
    void ruleOfAnotherFlowNeverFires() {
        assertNull(fire(TIER, ctx("200000", "BDT", "1000"), "2").get("tier"));
    }

    // ---- save-time checks -----------------------------------------------------------------------

    @Test
    void calculationIntoTextKeyIsWrittenAsPlainText() {
        // 4.5.1: a STRING key takes a number too - userLimit.limit * 3 / 2 -> "1500"
        String calc = """
                {"ruleName":"Tier","resultKey":"tier","branches":[
                  {"when":{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"BDT"},
                   "value":{"type":"OP","op":"/",
                            "left":{"type":"OP","op":"*","left":{"type":"FIELD","field":"userLimit.limit"},
                                                         "right":{"type":"LITERAL","value":3}},
                            "right":{"type":"LITERAL","value":2}}}],
                 "otherwise":{"type":"FIELD","field":"transaction.amount"}}
                """;
        assertEquals("1500", fire(calc, ctx("500", "BDT", "1000")).get("tier"));
        assertEquals("500", fire(calc, ctx("500.00", "USD", "1000")).get("tier"));   // numeric field, no trailing zeros
        assertEquals("7.5", fire(calc, ctx("500", "BDT", "5")).get("tier"));          // 5 * 3 / 2
        Map<String, Object> noLimit = new HashMap<>();
        noLimit.put("transaction", new Transaction(new BigDecimal("500"), "BDT"));
        assertNull(fire(calc, noLimit).get("tier"));                                // null operand -> null, not "null"
        String drl = generate(calc);
        assertTrue(drl.contains("\"STRING\"))"), drl);
    }

    @Test
    void valueTypeMustMatchTheKey() {
        String numberIntoBoolean = """
                {"ruleName":"x","resultKey":"approved","otherwise":{"type":"LITERAL","value":1}}
                """;
        assertThrows(RuleCompilationException.class, () -> generate(numberIntoBoolean));
        String textFieldIntoNumber = """
                {"ruleName":"x","resultKey":"approvedLimit","otherwise":{"type":"FIELD","field":"transaction.currency"}}
                """;
        assertThrows(RuleCompilationException.class, () -> generate(textFieldIntoNumber));
        String textInArithmetic = """
                {"ruleName":"x","resultKey":"approvedLimit","otherwise":
                  {"type":"OP","op":"*","left":{"type":"FIELD","field":"transaction.amount"},"right":{"type":"LITERAL","value":"3"}}}
                """;
        assertThrows(RuleCompilationException.class, () -> generate(textInArithmetic));
    }

    @Test
    void unknownKeyMisspeltFieldAndMissingRootAreRejected() {
        assertThrows(RuleCompilationException.class, () -> generate(TIER.replace("\"resultKey\":\"tier\"", "\"resultKey\":\"nope\"")));
        assertThrows(RuleCompilationException.class, () -> generate(TIER.replace("transaction.amount\",\"operator\":\">\",\"value\":10000",
                "userLimit.limt\",\"operator\":\">\",\"value\":10000")));
        assertThrows(RuleCompilationException.class, () -> generator.fromJson(TIER, 1L, "FLOW",
                Map.of("userLimit", UserLimit.class), "GROUP", "FLOW.GROUP"));
    }

    @Test
    void oldBlockAllowRuleIsRejectedWithAHint() {
        String old = """
                {"ruleName":"Over limit","conditionTree":{"type":"CONDITION","field":"transaction.amount","operator":">","value":1},
                 "then":{"decision":"block","message":"x"}}
                """;
        RuleCompilationException e = assertThrows(RuleCompilationException.class, () -> generate(old));
        assertTrue(e.getMessage().contains("resultKey"), e.getMessage());
    }

    @Test
    void ruleWithoutAnyValueIsRejected() {
        assertThrows(RuleCompilationException.class, () -> generate("{\"ruleName\":\"x\",\"resultKey\":\"tier\"}"));
    }

    @Test
    void fieldsOfIncludesConditionsAndValues() {
        String spec = """
                {"ruleName":"Limit","resultKey":"approvedLimit","branches":[
                  {"when":{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"BDT"},
                   "value":{"type":"OP","op":"*","left":{"type":"FIELD","field":"userLimit.limit"},"right":{"type":"LITERAL","value":2}}}],
                 "otherwise":{"type":"FIELD","field":"transaction.amount"}}
                """;
        assertEquals(Set.of("transaction.currency", "userLimit.limit", "transaction.amount"),
                DecisionDrlGenerator.fieldsOf(generator.parse(spec)));
    }

    // ---- helpers ------------------------------------------------------------------------------

    private String generate(String spec) {
        return generator.fromJson(spec, 1L, "FLOW", types, "GROUP", "FLOW.GROUP");
    }

    private static Map<String, Object> ctx(String amount, String currency, String limit) {
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("transaction", new Transaction(new BigDecimal(amount), currency));
        ctx.put("userLimit", new UserLimit(new BigDecimal(limit)));
        return ctx;
    }

    private static DecisionFieldCatalog field(String key, String type, String path) {
        DecisionFieldCatalog c = new DecisionFieldCatalog();
        c.setFieldKey(key);
        c.setLabel(key);
        c.setDataType(type);
        c.setDrlPath(path);
        c.setAllowedOps("> < >= <= == !=");
        return c;
    }

    private static DecisionFlowResult key(Long id, String name, String type) {
        DecisionFlowResult r = new DecisionFlowResult();
        r.setId(id);
        r.setResultKey(name);
        r.setDataType(type);
        return r;
    }

    private Map<String, Object> fire(String spec, Map<String, Object> context) {
        return fire(spec, context, "1");
    }

    private Map<String, Object> fire(String spec, Map<String, Object> context, String flowId) {
        String drl = generate(spec);
        KieServices ks = KieServices.Factory.get();
        ReleaseId id = ks.newReleaseId("leads.ruleengine.decision.test", "rules", "1.0." + BUILD.incrementAndGet());
        KieFileSystem kfs = ks.newKieFileSystem();
        kfs.generateAndWritePomXML(id);
        kfs.write("src/main/resources/rules/rule.drl", drl);
        KieBuilder kb = ks.newKieBuilder(kfs).buildAll();
        List<Message> errors = kb.getResults().getMessages(Message.Level.ERROR);
        assertTrue(errors.isEmpty(), "DRL did not compile: " + errors + "\n" + drl);

        KieContainer container = ks.newKieContainer(id);
        KieSession session = container.newKieSession();
        DecisionOutput result = new DecisionOutput(KEYS);
        try {
            session.setGlobal("result", result);
            Map<String, Object> fact = new HashMap<>(context);
            fact.put(DecisionDrlGenerator.FLOW_KEY, flowId);     // DecisionExecutionService does the same
            session.insert(fact);
            session.getAgenda().getAgendaGroup("GROUP").setFocus();
            session.fireAllRules();
        } finally {
            session.dispose();
            container.dispose();
        }
        return result.values();
    }
}
