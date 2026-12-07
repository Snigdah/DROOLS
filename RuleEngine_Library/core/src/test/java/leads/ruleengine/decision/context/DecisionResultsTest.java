package leads.ruleengine.decision.context;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link DecisionResults}: copying the result map of {@code decisionEngine.execute(..)} into a service's object.
 */
class DecisionResultsTest {

    /** A service's own result class: some keys of the flow, one extra property, one primitive. */
    public static class CardDecision {
        private Boolean approved;
        private String cardTier;
        private BigDecimal approvedLimit;
        private Integer scoreGap;
        private String rejectReason = "untouched-if-key-missing";
        private String note = "not a result key";
        private int primitiveGap = 7;

        public Boolean getApproved() { return approved; }
        public void setApproved(Boolean approved) { this.approved = approved; }
        public String getCardTier() { return cardTier; }
        public void setCardTier(String cardTier) { this.cardTier = cardTier; }
        public BigDecimal getApprovedLimit() { return approvedLimit; }
        public void setApprovedLimit(BigDecimal approvedLimit) { this.approvedLimit = approvedLimit; }
        public Integer getScoreGap() { return scoreGap; }
        public void setScoreGap(Integer scoreGap) { this.scoreGap = scoreGap; }
        public String getRejectReason() { return rejectReason; }
        public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
        public String getNote() { return note; }
        public void setNote(String note) { this.note = note; }
        public int getPrimitiveGap() { return primitiveGap; }
        public void setPrimitiveGap(int primitiveGap) { this.primitiveGap = primitiveGap; }
    }

    /** A property whose type does not match its key (NUMBER keys are BigDecimal). */
    public static class WrongType {
        private Integer approvedLimit;
        public Integer getApprovedLimit() { return approvedLimit; }
        public void setApprovedLimit(Integer approvedLimit) { this.approvedLimit = approvedLimit; }
    }

    /** No public no-arg constructor. */
    public static class NoDefaultCtor {
        public NoDefaultCtor(String x) { }
    }

    private static Map<String, Object> cardResult() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("approved", true);
        m.put("cardTier", "PLATINUM");
        m.put("approvedLimit", new BigDecimal("500000"));
        m.put("annualFee", new BigDecimal("5000"));   // no property for it -> ignored
        m.put("scoreGap", 50);
        return Collections.unmodifiableMap(m);         // execute(..) returns a read-only map
    }

    @Test
    void matchingKeysAreSetOthersAreIgnoredOrLeftAlone() {
        CardDecision d = new CardDecision();

        CardDecision same = DecisionResults.fill(cardResult(), d);

        assertSame(d, same);
        assertTrue(d.getApproved());
        assertEquals("PLATINUM", d.getCardTier());
        assertEquals(new BigDecimal("500000"), d.getApprovedLimit());
        assertEquals(50, d.getScoreGap());
        assertEquals("untouched-if-key-missing", d.getRejectReason());   // no key -> unchanged
        assertEquals("not a result key", d.getNote());
    }

    @Test
    void aNullValueIsSetButNotIntoAPrimitive() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("scoreGap", null);
        m.put("rejectReason", null);
        m.put("primitiveGap", null);
        CardDecision d = new CardDecision();
        d.setScoreGap(1);

        DecisionResults.fill(m, d);

        assertNull(d.getScoreGap());
        assertNull(d.getRejectReason());
        assertEquals(7, d.getPrimitiveGap());   // null into int: default kept
    }

    @Test
    void wrapperIntoPrimitiveIsFine() {
        CardDecision d = DecisionResults.fill(Map.of("primitiveGap", 42), new CardDecision());
        assertEquals(42, d.getPrimitiveGap());
    }

    @Test
    void toCreatesTheObject() {
        CardDecision d = DecisionResults.to(cardResult(), CardDecision.class);
        assertEquals("PLATINUM", d.getCardTier());
        assertFalse(d.getApproved() == null);
    }

    @Test
    void aTypeMismatchIsRejectedWithBothTypes() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> DecisionResults.fill(cardResult(), new WrongType()));
        assertTrue(e.getMessage().contains("approvedLimit"));
        assertTrue(e.getMessage().contains("BigDecimal"));
        assertTrue(e.getMessage().contains("Integer"));
    }

    @Test
    void toNeedsANoArgConstructor() {
        assertThrows(IllegalArgumentException.class, () -> DecisionResults.to(cardResult(), NoDefaultCtor.class));
    }
}
