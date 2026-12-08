package leads.ruleengine.core.service;

import leads.ruleengine.core.context.RuleResult;
import leads.ruleengine.core.exception.RuleCompilationException;
import leads.ruleengine.core.exception.RuleTypeException;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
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
                field("userLimit.limt", "NUMBER", "userLimit!.limt"),
                field("transaction.remarks", "STRING", "transaction.remarks"),
                field("transaction.international", "BOOLEAN", "transaction.international"),
                field("transaction.cardType", "ENUM", "transaction.card!.type"),
                field("userLimit.currency", "STRING", "userLimit!.currency"),
                field("userLimit.cardType", "ENUM", "userLimit!.cardType"),
                field("userLimit.active", "BOOLEAN", "userLimit!.active"),
                field("userLimit.restricted", "BOOLEAN", "userLimit!.restricted"),        // a 1/0 flag (Integer)
                field("transaction.remarksWrong", "NUMBER", "transaction.remarks")));     // catalog says NUMBER, Java String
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
        // 4.5.5: no LIKE, no import - the DRL of existing rules is unchanged, so startup does not rewrite DRL_TEXT
        assertFalse(drl.contains("import "), drl);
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

    // ---- 4.5.5 LIKE / NOT_LIKE ------------------------------------------------------------

    /** remarks LIKE "gift": block; otherwise (= remarks NOT_LIKE "gift") allow. */
    private static final String GIFT = """
            {"ruleName":"Gift transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"TRANSFER","salience":10,
             "conditionTree":{"type":"CONDITION","field":"transaction.remarks","operator":"LIKE","value":"gift"},
             "then":{"decision":"block","message":"Gift transfer"},
             "otherwise":{"decision":"allow","message":"Not a gift"}}
            """;

    @Test
    void likeGeneratesHelperCallsAndTheOtherwiseSwapsToNotLike() {
        String drl = generate(GIFT);
        assertTrue(drl.contains(RuleDrlGenerator.RULE_OPS_IMPORT), drl);
        assertTrue(drl.contains("(this[\"transaction\"] != null && RuleOps.like(this[\"transaction\"], \"remarks\", \"gift\"))"), drl);
        assertTrue(drl.contains("(this[\"transaction\"] != null && RuleOps.notLike(this[\"transaction\"], \"remarks\", \"gift\"))"), drl);
    }

    @Test
    void likeBlocksWhenTheTextIsContained() {
        RuleResult r = fire(generate(GIFT), Map.of("transaction", txn("Eid gift for mom")));
        assertFalse(r.isValid());
        assertTrue(r.isDecided());
        assertEquals("Gift transfer", r.getMessage());
    }

    @Test
    void otherwiseAllowsWhenTheTextIsNotContained() {
        RuleResult r = fire(generate(GIFT), Map.of("transaction", txn("salary")));
        assertTrue(r.isValid());
        assertTrue(r.isDecided());
        assertEquals("Not a gift", r.getMessage());
    }

    @Test
    void likeIsCaseSensitive() {
        RuleResult r = fire(generate(GIFT), Map.of("transaction", txn("GIFT")));
        assertTrue(r.isValid());          // "GIFT" does not contain "gift": the otherwise rule allows
        assertEquals("Not a gift", r.getMessage());
    }

    @Test
    void likeHasNoWildcards() {
        String spec = GIFT.replace("\"value\":\"gift\"", "\"value\":\"g%t\"");
        assertTrue(fire(generate(spec), Map.of("transaction", txn("gift"))).isValid());       // % is not a wildcard
        assertFalse(fire(generate(spec), Map.of("transaction", txn("a g%t b"))).isValid());   // literal "g%t" found
    }

    @Test
    void nullFieldFiresNeitherLikeNorNotLike() {
        RuleResult r = fire(generate(GIFT), Map.of("transaction", txn(null)));
        assertTrue(r.isValid());
        assertFalse(r.isDecided());       // main (LIKE) and otherwise (NOT_LIKE) both false

        RuleResult noRoot = fire(generate(GIFT), new HashMap<>());
        assertFalse(noRoot.isDecided());
    }

    @Test
    void notLikeBlocksWhenTheTextIsMissing() {
        String spec = GIFT.replace("\"operator\":\"LIKE\"", "\"operator\":\"NOT_LIKE\"");
        assertFalse(fire(generate(spec), Map.of("transaction", txn("salary"))).isValid());
        RuleResult otherwise = fire(generate(spec), Map.of("transaction", txn("a gift")));
        assertTrue(otherwise.isValid());  // otherwise = LIKE
        assertTrue(otherwise.isDecided());
    }

    @Test
    void likeOnANumberFieldMatchesPlainDigits() {
        String spec = GIFT.replace("\"field\":\"transaction.remarks\",\"operator\":\"LIKE\",\"value\":\"gift\"",
                "\"field\":\"transaction.amount\",\"operator\":\"LIKE\",\"value\":\"150000\"");
        Transaction t = new Transaction(new BigDecimal("150000.00"), "BDT");
        assertFalse(fire(generate(spec), Map.of("transaction", t)).isValid());           // "150000" found

        String dot = spec.replace("\"value\":\"150000\"", "\"value\":\".00\"");
        assertTrue(fire(generate(dot), Map.of("transaction", t)).isValid());             // no ".00" in "150000"

        String numeric = spec.replace("\"value\":\"150000\"", "\"value\":500");     // a number literal is text "500"
        assertFalse(fire(generate(numeric), Map.of("transaction", t)).isValid());
    }

    @Test
    void likeOnANestedEnumPathIsNullSafe() {
        String spec = GIFT.replace("\"field\":\"transaction.remarks\",\"operator\":\"LIKE\",\"value\":\"gift\"",
                "\"field\":\"transaction.cardType\",\"operator\":\"LIKE\",\"value\":\"GOLD\"");
        Transaction gold = txn(null);
        gold.setCard(new Transaction.Card(Transaction.CardType.VISA_GOLD));
        assertFalse(fire(generate(spec), Map.of("transaction", gold)).isValid());

        Transaction classic = txn(null);
        classic.setCard(new Transaction.Card(Transaction.CardType.MASTER_CLASSIC));
        assertTrue(fire(generate(spec), Map.of("transaction", classic)).isDecided());     // otherwise allows

        RuleResult noCard = fire(generate(spec), Map.of("transaction", txn(null)));     // card null
        assertFalse(noCard.isDecided());
    }

    @Test
    void likeInsideAGroupWithDeMorgan() {
        // currency == BDT AND remarks LIKE gift ; otherwise = currency != BDT OR remarks NOT_LIKE gift
        String spec = """
                {"ruleName":"Gift BDT","flow":"TRANSFER_TRANSACTION","agendaGroup":"TRANSFER","salience":10,
                 "conditionTree":{"type":"GROUP","operator":"AND","children":[
                   {"type":"CONDITION","field":"transaction.currency","operator":"==","value":"BDT"},
                   {"type":"CONDITION","field":"transaction.remarks","operator":"LIKE","value":"gift"}]},
                 "then":{"decision":"block","message":"x"},
                 "otherwise":{"decision":"allow","message":"y"}}
                """;
        assertFalse(fire(generate(spec), Map.of("transaction", txn("gift"))).isValid());
        Transaction usd = new Transaction(BigDecimal.ONE, "USD").remarks("gift");
        assertTrue(fire(generate(spec), Map.of("transaction", usd)).isValid());
        assertTrue(fire(generate(spec), Map.of("transaction", txn("salary"))).isValid());
    }

    @Test
    void likeTextIsEscaped() {
        String spec = GIFT.replace("\"value\":\"gift\"", "\"value\":\"a \\\"q\\\" \\\\ b\"");   // a "q" \ b
        assertFalse(fire(generate(spec), Map.of("transaction", txn("x a \"q\" \\ b y"))).isValid());
        assertTrue(fire(generate(spec), Map.of("transaction", txn("a q b"))).isValid());
    }

    @Test
    void likeIsRejectedOnABooleanFieldWithAValueFieldOrWithoutText() {
        assertThrows(RuleCompilationException.class, () -> generate(GIFT.replace("transaction.remarks", "transaction.international")));
        assertThrows(RuleCompilationException.class, () -> generate(GIFT.replace("\"value\":\"gift\"", "\"valueField\":\"userLimit.active\"")));
        assertThrows(RuleCompilationException.class, () -> generate(GIFT.replace("\"value\":\"gift\"", "\"value\":\"\"")));
        assertThrows(RuleCompilationException.class, () -> generate(GIFT.replace("\"value\":\"gift\"", "\"value\":true")));
        assertThrows(RuleCompilationException.class, () -> generate(GIFT.replace(",\"value\":\"gift\"", "")));
        assertThrows(RuleCompilationException.class, () -> generate(GIFT.replace("\"operator\":\"LIKE\"", "\"operator\":\"like\"")));
        assertThrows(RuleCompilationException.class, () -> generate(GIFT.replace("\"operator\":\"LIKE\"", "\"operator\":\"CONTAINS\"")));
    }

    // ---- 4.5.6 type rules ---------------------------------------------------------------

    @Test
    void textFieldComparesWithTextField() {
        String spec = one(cf("transaction.currency", "==", "userLimit.currency"));
        assertFalse(fire(generate(spec), ctx(txn("x"), limit("BDT", null, null, null))).isValid());     // BDT == BDT
        assertTrue(fire(generate(spec), ctx(txn("x"), limit("USD", null, null, null))).isValid());      // otherwise
    }

    @Test
    void booleanFieldComparesWithBooleanField() {
        Transaction t = txn("x");
        t.setInternational(true);
        String spec = one(cf("transaction.international", "==", "userLimit.active"));
        assertFalse(fire(generate(spec), ctx(t, limit(null, null, true, null))).isValid());
        assertTrue(fire(generate(spec), ctx(t, limit(null, null, false, null))).isValid());
    }

    @Test
    void enumFieldComparesWithTheSameEnum() {
        Transaction t = txn("x");
        t.setCard(new Transaction.Card(Transaction.CardType.VISA_GOLD));
        String spec = one(cf("transaction.cardType", "==", "userLimit.cardType"));
        assertFalse(fire(generate(spec), ctx(t, limit(null, Transaction.CardType.VISA_GOLD, null, null))).isValid());
        assertTrue(fire(generate(spec), ctx(t, limit(null, Transaction.CardType.MASTER_CLASSIC, null, null))).isValid());
    }

    @Test
    void differentKindsAreRejectedWithAClearMessage() {
        RuleTypeException e = assertThrows(RuleTypeException.class,
                () -> generate(one(cf("transaction.amount", "==", "transaction.currency"))));
        assertTrue(e.getMessage().contains("transaction.amount is a number (BigDecimal)"), e.getMessage());
        assertTrue(e.getMessage().contains("transaction.currency is a text (String)"), e.getMessage());

        // a 1/0 flag is a number in Java, even if the catalog shows it as BOOLEAN
        e = assertThrows(RuleTypeException.class, () -> generate(one(cf("transaction.international", "==", "userLimit.restricted"))));
        assertTrue(e.getMessage().contains("Integer"), e.getMessage());

        // an enum with a text field, or with another enum, is not the same kind
        assertThrows(RuleTypeException.class, () -> generate(one(cf("transaction.cardType", "==", "transaction.currency"))));
    }

    @Test
    void orderOperatorsNeedNumbers() {
        RuleTypeException e = assertThrows(RuleTypeException.class, () -> generate(one(c("transaction.currency", ">", "\"BDT\""))));
        assertTrue(e.getMessage().contains("> needs numbers"), e.getMessage());
        assertThrows(RuleTypeException.class, () -> generate(one(cf("transaction.currency", "<", "userLimit.currency"))));
        assertThrows(RuleTypeException.class, () -> generate(one(c("transaction.international", ">=", "true"))));
    }

    @Test
    void literalMustFitTheField() {
        assertThrows(RuleTypeException.class, () -> generate(one(c("transaction.amount", ">", "\"abc\""))));
        assertThrows(RuleTypeException.class, () -> generate(one(c("transaction.international", "==", "1"))));
        RuleTypeException e = assertThrows(RuleTypeException.class, () -> generate(one(c("transaction.cardType", "==", "\"GOLD\""))));
        assertTrue(e.getMessage().contains("[VISA_GOLD, MASTER_CLASSIC]"), e.getMessage());
        // these stay valid
        generate(one(c("transaction.amount", ">", "\"5000\"")));                 // a number written as text
        generate(one(c("userLimit.restricted", "==", "1")));                       // 1/0 flag: a number
        generate(one(c("transaction.cardType", "==", "\"VISA_GOLD\"")));
        generate(one(c("transaction.international", "==", "true")));
    }

    @Test
    void catalogDataTypeMustFitTheJavaProperty() {
        RuleTypeException e = assertThrows(RuleTypeException.class, () -> generate(one(c("transaction.remarksWrong", "==", "5"))));
        assertTrue(e.getMessage().contains("DATA_TYPE NUMBER") && e.getMessage().contains("DATA_TYPE STRING"), e.getMessage());
    }

    @Test
    void likeComparesWithAnotherField() {
        String spec = one(cf("transaction.remarks", "LIKE", "userLimit.currency"));
        String drl = generate(spec);
        assertTrue(drl.contains("RuleOps.likeField(this[\"transaction\"], \"remarks\", this[\"userLimit\"], \"currency\")"), drl);
        assertTrue(drl.contains("RuleOps.notLikeField("), drl);                                          // otherwise
        assertFalse(fire(drl, ctx(txn("pay 500 BDT"), limit("BDT", null, null, null))).isValid());       // contains
        assertTrue(fire(drl, ctx(txn("pay 500 USD"), limit("BDT", null, null, null))).isValid());        // otherwise
        assertFalse(fire(drl, ctx(txn("pay"), limit("", null, null, null))).isDecided());                // empty: neither
        assertFalse(fire(drl, ctx(txn("pay"), limit(null, null, null, null))).isDecided());              // null: neither
        assertThrows(RuleTypeException.class, () -> generate(one(cf("transaction.remarks", "LIKE", "userLimit.active"))));
    }

    @Test
    void storedRulesCanStillBeGeneratedWithoutTheTypeCheck() {
        String bad = one(cf("transaction.amount", "==", "transaction.currency"));
        assertThrows(RuleTypeException.class, () -> generate(bad));
        String drl = generator.fromJson(bad, 1L, "TRANSFER_TRANSACTION", types, "TRANSFER", "TRANSFER_TRANSACTION.TRANSFER", false);
        assertTrue(drl.contains(").amount == ((" + Transaction.class.getCanonicalName() + ") this[\"transaction\"]).currency"), drl);
        // the check never changes the DRL of a valid rule
        assertEquals(generate(SPEC), generator.fromJson(SPEC, 1L, "TRANSFER_TRANSACTION", types, "TRANSFER",
                "TRANSFER_TRANSACTION.TRANSFER", false));
    }

    private static String one(String condition) {
        return "{\"ruleName\":\"T\",\"flow\":\"TRANSFER_TRANSACTION\",\"agendaGroup\":\"TRANSFER\",\"salience\":10,"
                + "\"conditionTree\":" + condition + ",\"then\":{\"decision\":\"block\",\"message\":\"hit\"},"
                + "\"otherwise\":{\"decision\":\"allow\",\"message\":\"miss\"}}";
    }

    private static String c(String field, String op, String valueJson) {
        return "{\"type\":\"CONDITION\",\"field\":\"" + field + "\",\"operator\":\"" + op + "\",\"value\":" + valueJson + "}";
    }

    private static String cf(String field, String op, String valueField) {
        return "{\"type\":\"CONDITION\",\"field\":\"" + field + "\",\"operator\":\"" + op + "\",\"valueField\":\"" + valueField + "\"}";
    }

    private static UserLimit limit(String currency, Transaction.CardType cardType, Boolean active, Integer restricted) {
        UserLimit l = new UserLimit(new BigDecimal("10000"));
        l.setCurrency(currency);
        l.setCardType(cardType);
        l.setActive(active);
        l.setRestricted(restricted);
        return l;
    }

    private static Map<String, Object> ctx(Transaction t, UserLimit l) {
        Map<String, Object> m = new HashMap<>();
        m.put("transaction", t);
        m.put("userLimit", l);
        return m;
    }

    private static Transaction txn(String remarks) {
        return new Transaction(new BigDecimal("100"), "BDT").remarks(remarks);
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
