package leads.ruleengine.core.service;

import leads.ruleengine.core.context.RuleResult;
import leads.ruleengine.core.exception.RuleCompilationException;
import leads.ruleengine.core.model.RuleFieldCatalog;
import leads.ruleengine.core.repository.RuleFieldCatalogRepository;
import leads.ruleengine.core.service.fixture.Transaction;
import leads.ruleengine.core.service.fixture.UserLimit;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Spikes S1 and S2 of the 4.0.0 design: generated map-form DRL compiles with Drools 10.2 (mvel), matches a
 * HashMap fact, and keeps the 3.x null semantics (missing data makes a leaf false in both branches).
 * Run this test before relying on the map context.
 */
class MapContextDroolsTest {

    private static final AtomicInteger BUILD = new AtomicInteger();

    private RuleDrlGenerator generator;
    private final Map<String, Class<?>> types = Map.of("transaction", Transaction.class, "userLimit", UserLimit.class);

    /** amount > userLimit.limit, block; otherwise allow. */
    private static final String SPEC = """
            {"ruleName":"Over limit","flow":"TRANSFER_TRANSACTION","agendaGroup":"TRANSFER","salience":10,
             "conditionTree":{"type":"GROUP","operator":"AND","children":[
               {"type":"CONDITION","field":"transaction.currency","operator":"==","value":"BDT"},
               {"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"userLimit.limit"}]},
             "then":{"decision":"block","message":"Over limit"},
             "otherwise":{"decision":"allow","message":"Within limit"}}
            """;

    @BeforeEach
    void setUp() {
        RuleFieldCatalogRepository catalog = mock(RuleFieldCatalogRepository.class);
        when(catalog.findForFlow(1L)).thenReturn(List.of(
                field("transaction.amount", "NUMBER", "transaction.amount"),
                field("transaction.currency", "ENUM", "transaction.currency"),
                field("userLimit.limit", "NUMBER", "userLimit!.limit"),
                field("userLimit.limt", "NUMBER", "userLimit!.limt")));
        generator = new RuleDrlGenerator(catalog);
    }

    @Test
    void generatedDrlUsesTypedCastsAndGuards() {
        String drl = generate(SPEC);
        assertTrue(drl.contains("java.util.Map("), drl);
        assertTrue(drl.contains("((" + UserLimit.class.getCanonicalName() + ") this[\"userLimit\"]).limit"), drl);
        assertTrue(drl.contains("this[\"userLimit\"] != null"), drl);
        assertTrue(drl.contains("result.block(\"Over limit\")"), drl);
        assertTrue(drl.contains("this[\"" + RuleDrlGenerator.FLOW_KEY + "\"] == \"1\""), drl);
    }

    /** Two flows may share a group code (COMPLIANCE); a rule must never fire for another flow's request. */
    @Test
    void ruleOfAnotherFlowNeverFires() {
        Map<String, Object> ctx = new HashMap<>(Map.of(
                "transaction", new Transaction(new BigDecimal("20000"), "BDT"),
                "userLimit", new UserLimit(new BigDecimal("10000"))));
        RuleResult r = fire(generate(SPEC), ctx, "2");
        assertTrue(r.isValid());
        assertFalse(r.isDecided());
    }

    @Test
    void blocksOverLimit() {
        RuleResult r = fire(generate(SPEC), Map.of(
                "transaction", new Transaction(new BigDecimal("20000"), "BDT"),
                "userLimit", new UserLimit(new BigDecimal("10000"))));
        assertFalse(r.isValid());
        assertTrue(r.isDecided());
    }

    @Test
    void otherwiseAllowsWithinLimit() {
        RuleResult r = fire(generate(SPEC), Map.of(
                "transaction", new Transaction(new BigDecimal("5000"), "BDT"),
                "userLimit", new UserLimit(new BigDecimal("10000"))));
        assertTrue(r.isValid());
        assertTrue(r.isDecided());       // the otherwise rule fired
    }

    @Test
    void missingRootFiresNeitherBranch() {
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("transaction", new Transaction(new BigDecimal("20000"), "BDT"));   // no userLimit
        RuleResult r = fire(generate(SPEC), ctx);
        assertTrue(r.isValid());
        assertFalse(r.isDecided());      // main and otherwise both false (3.x semantics)
    }

    @Test
    void misspeltPropertyIsRejectedAtGeneration() {
        String spec = SPEC.replace("\"valueField\":\"userLimit.limit\"", "\"valueField\":\"userLimit.limt\"");
        assertThrows(RuleCompilationException.class, () -> generate(spec));
    }

    @Test
    void rootWithoutLookupIsRejected() {
        assertThrows(RuleCompilationException.class, () -> generator.fromJson(SPEC, 1L, "TRANSFER_TRANSACTION",
                Map.of("transaction", Transaction.class), "TRANSFER", "TRANSFER_TRANSACTION.TRANSFER"));
    }

    /**
     * S1 (informational): does Drools itself reject a misspelt property behind a cast? The generator's path walk
     * already rejects it at save time, so this only prints the answer and never fails the build.
     */
    @Test
    void spikeDroolsTypeChecksBehindCast() {
        String drl = generate(SPEC).replace(").limit", ").limt");
        List<Message> errors = compileErrors(drl);
        System.out.println("[S1] Drools compile errors for a misspelt property behind a cast: "
                + (errors.isEmpty() ? "NONE (only the generator's path walk protects us)" : errors));
    }

    // ---- helpers ------------------------------------------------------------------------

    private String generate(String spec) {
        return generator.fromJson(spec, 1L, "TRANSFER_TRANSACTION", types, "TRANSFER", "TRANSFER_TRANSACTION.TRANSFER");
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

    private static List<Message> compileErrors(String drl) {
        KieServices ks = KieServices.Factory.get();
        ReleaseId id = ks.newReleaseId("leads.ruleengine.test", "rules", "1.0." + BUILD.incrementAndGet());
        KieFileSystem kfs = ks.newKieFileSystem();
        kfs.generateAndWritePomXML(id);
        kfs.write("src/main/resources/rules/rule.drl", drl);
        KieBuilder kb = ks.newKieBuilder(kfs).buildAll();
        return kb.getResults().getMessages(Message.Level.ERROR);
    }

    private static RuleResult fire(String drl, Map<String, Object> context) {
        return fire(drl, context, "1");
    }

    private static RuleResult fire(String drl, Map<String, Object> context, String flowId) {
        KieServices ks = KieServices.Factory.get();
        ReleaseId id = ks.newReleaseId("leads.ruleengine.test", "rules", "1.0." + BUILD.incrementAndGet());
        KieFileSystem kfs = ks.newKieFileSystem();
        kfs.generateAndWritePomXML(id);
        kfs.write("src/main/resources/rules/rule.drl", drl);
        KieBuilder kb = ks.newKieBuilder(kfs).buildAll();
        List<Message> errors = kb.getResults().getMessages(Message.Level.ERROR);
        assertTrue(errors.isEmpty(), "DRL did not compile: " + errors + "\n" + drl);

        KieContainer container = ks.newKieContainer(id);
        KieSession session = container.newKieSession();
        RuleResult result = new RuleResult();
        try {
            session.setGlobal("result", result);
            Map<String, Object> fact = new HashMap<>(context);
            fact.put(RuleDrlGenerator.FLOW_KEY, flowId);     // RuleExecutionService does the same
            session.insert(fact);
            session.getAgenda().getAgendaGroup("TRANSFER").setFocus();
            session.fireAllRules();
        } finally {
            session.dispose();
            container.dispose();
        }
        return result;
    }
}
