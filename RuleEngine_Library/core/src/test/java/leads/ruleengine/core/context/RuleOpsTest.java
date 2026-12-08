package leads.ruleengine.core.context;

import leads.ruleengine.core.service.fixture.Transaction;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link RuleOps}: the LIKE / NOT_LIKE helper of the generated rules (4.5.5). */
class RuleOpsTest {

    @Test
    void likeIsCaseSensitiveContains() {
        assertTrue(RuleOps.like("Eid gift for mom", "gift"));
        assertTrue(RuleOps.like("gift", "gift"));
        assertFalse(RuleOps.like("GIFT", "gift"));
        assertFalse(RuleOps.like("salary", "gift"));
        assertTrue(RuleOps.notLike("salary", "gift"));
        assertFalse(RuleOps.notLike("a gift", "gift"));
    }

    @Test
    void noWildcards() {
        assertFalse(RuleOps.like("gift", "g%t"));
        assertFalse(RuleOps.like("gift", "g_ft"));
        assertTrue(RuleOps.like("50% off", "50%"));
    }

    @Test
    void nullIsFalseForBoth() {
        assertFalse(RuleOps.like(null, "gift"));
        assertFalse(RuleOps.notLike(null, "gift"));
        assertFalse(RuleOps.like("gift", null));
        assertFalse(RuleOps.notLike("gift", null));
    }

    @Test
    void numbersAreMatchedAsPlainDigits() {
        assertEquals("150000", RuleOps.text(new BigDecimal("150000.00")));
        assertEquals("1000", RuleOps.text(new BigDecimal("1E+3")));
        assertEquals("2.5", RuleOps.text(new BigDecimal("2.50")));
        assertEquals("10000", RuleOps.text(10000));
        assertTrue(RuleOps.like(new BigDecimal("150000.00"), "1500"));
        assertFalse(RuleOps.like(new BigDecimal("150000.00"), ".00"));
        assertEquals("VISA_GOLD", RuleOps.text(Transaction.CardType.VISA_GOLD));
        assertNull(RuleOps.text(null));
    }

    @Test
    void pathIsReadNullSafely() {
        Transaction t = new Transaction(new BigDecimal("100"), "BDT").remarks("a gift");
        assertTrue(RuleOps.like(t, "remarks", "gift"));
        assertFalse(RuleOps.like(t, "card!.type", "GOLD"));      // card null
        assertFalse(RuleOps.notLike(t, "card!.type", "GOLD"));
        t.setCard(new Transaction.Card(Transaction.CardType.VISA_GOLD));
        assertTrue(RuleOps.like(t, "card!.type", "GOLD"));
        assertTrue(RuleOps.notLike(t, "card.type", "CLASSIC"));
        assertTrue(RuleOps.like("root itself", "", "itself"));
        assertFalse(RuleOps.like(null, "remarks", "gift"));
    }

    @Test
    void likeFieldComparesTwoValues() {
        Transaction t = new Transaction(new BigDecimal("150000.00"), "BDT").remarks("pay 150000 BDT");
        assertTrue(RuleOps.likeField(t, "remarks", t, "currency"));
        assertTrue(RuleOps.likeField(t, "remarks", t, "amount"));          // number as plain digits
        assertFalse(RuleOps.notLikeField(t, "remarks", t, "currency"));
        t.setCurrency("");
        assertFalse(RuleOps.likeField(t, "remarks", t, "currency"));        // empty right side counts as missing
        assertFalse(RuleOps.notLikeField(t, "remarks", t, "currency"));
        t.setCurrency(null);
        assertFalse(RuleOps.likeField(t, "remarks", t, "currency"));
        assertFalse(RuleOps.notLikeField(t, "remarks", t, "currency"));
    }
}
