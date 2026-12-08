package leads.ruleengine.decision.context;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link DecisionValues#as(Object, String)} - converting a computed value to the result key's DATA_TYPE.
 * 4.5.1: a number into a STRING key is written as plain text.
 */
class DecisionValuesTest {

    enum Tier { GOLD }

    @Test
    void numberIntoStringIsPlainTextWithoutTrailingZeros() {
        assertEquals("150000", DecisionValues.as(new BigDecimal("150000.00"), "STRING"));
        assertEquals("1000", DecisionValues.as(new BigDecimal("1E+3"), "STRING"));
        assertEquals("2.5", DecisionValues.as(new BigDecimal("2.50"), "STRING"));
        assertEquals("0", DecisionValues.as(new BigDecimal("0.000"), "STRING"));
        assertEquals("-12.75", DecisionValues.as(new BigDecimal("-12.750"), "STRING"));
        assertEquals("42", DecisionValues.as(42, "STRING"));
        assertEquals("0.1", DecisionValues.as(0.1d, "STRING"));
    }

    @Test
    void otherValuesIntoString() {
        assertEquals("GOLD", DecisionValues.as("GOLD", "STRING"));
        assertEquals("GOLD", DecisionValues.as(Tier.GOLD, "STRING"));
        assertEquals("true", DecisionValues.as(Boolean.TRUE, "STRING"));
        assertNull(DecisionValues.as(null, "STRING"));
    }

    @Test
    void numberKeysAreUnchanged() {
        assertEquals(new BigDecimal("150000.00"), DecisionValues.as(new BigDecimal("150000.00"), "NUMBER"));
        assertEquals(3, DecisionValues.as(new BigDecimal("2.5"), "INTEGER"));
        assertEquals(-3L, DecisionValues.as(new BigDecimal("-2.5"), "LONG"));
        assertEquals(2.5d, DecisionValues.as(new BigDecimal("2.5"), "DOUBLE"));
        assertNull(DecisionValues.as("abc", "NUMBER"));
        assertNull(DecisionValues.as(1, "BOOLEAN"));
    }

    // ---- 4.5.5 LIKE / NOT_LIKE ------------------------------------------------------------------

    @Test
    void likeIsCaseSensitiveContainsAndNullIsFalseForBoth() {
        assertTrue(DecisionValues.like("Eid gift", "gift"));
        assertFalse(DecisionValues.like("GIFT", "gift"));
        assertTrue(DecisionValues.notLike("salary", "gift"));
        assertFalse(DecisionValues.like(null, "gift"));
        assertFalse(DecisionValues.notLike(null, "gift"));
        assertFalse(DecisionValues.like("gift", "g%t"));
    }

    @Test
    void likeMatchesNumbersAndEnumsAsText() {
        assertTrue(DecisionValues.like(new BigDecimal("150000.00"), "150000"));
        assertFalse(DecisionValues.like(new BigDecimal("150000.00"), ".00"));
        assertTrue(DecisionValues.like(Tier.GOLD, "OLD"));
    }

    @Test
    void likeReadsThePathNullSafely() {
        assertTrue(DecisionValues.like("text", "", "ex"));
        assertFalse(DecisionValues.like(null, "a!.b", "x"));
        assertFalse(DecisionValues.notLike(null, "a!.b", "x"));
    }

    @Test
    void likeFieldComparesTwoValues() {
        assertTrue(DecisionValues.likeField("ATM-02", "", "ATM", ""));
        assertTrue(DecisionValues.notLikeField("ATM-02", "", "AGENT", ""));
        assertFalse(DecisionValues.likeField("ATM-02", "", "", ""));
        assertFalse(DecisionValues.notLikeField("ATM-02", "", "", ""));
        assertFalse(DecisionValues.likeField(null, "", "ATM", ""));
        assertTrue(DecisionValues.likeField(new BigDecimal("150000.00"), "", new BigDecimal("1500"), ""));
    }
}
