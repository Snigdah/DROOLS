package leads.ruleengine.decision.lookup;

import leads.ruleengine.decision.service.fixture.TransactionRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Request -> parameter DTO copy by property name (design 4.4). */
class CopyPlanTest {

    public static class GetUserLimit {
        private String userId;
        private String transactionMode;   // not in the request -> stays null, reported as missing
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        public String getTransactionMode() { return transactionMode; }
        public void setTransactionMode(String transactionMode) { this.transactionMode = transactionMode; }
    }

    public static class WithPrimitive {
        private int dailyTxnCount = 7;
        public int getDailyTxnCount() { return dailyTxnCount; }
        public void setDailyTxnCount(int dailyTxnCount) { this.dailyTxnCount = dailyTxnCount; }
    }

    public static class WrongType {
        private Long userId;
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
    }

    public static class NoDefaultConstructor {
        public NoDefaultConstructor(String x) { }
    }

    @Test
    void copiesMatchingNamesAndReportsMissing() throws Exception {
        CopyPlan plan = CopyPlan.build(TransactionRequest.class, GetUserLimit.class);
        TransactionRequest req = new TransactionRequest();
        req.setUserId("USER-001");
        req.setAmount(new BigDecimal("20000"));

        GetUserLimit dto = (GetUserLimit) plan.apply(req);

        assertEquals("USER-001", dto.getUserId());
        assertNull(dto.getTransactionMode());
        assertEquals(java.util.List.of("userId"), plan.copied());
        assertTrue(plan.missing().contains("transactionMode"));
    }

    @Test
    void nullWrapperLeavesPrimitiveAtDefault() throws Exception {
        CopyPlan plan = CopyPlan.build(TransactionRequest.class, WithPrimitive.class);
        WithPrimitive dto = (WithPrimitive) plan.apply(new TransactionRequest());   // dailyTxnCount null
        assertEquals(7, dto.getDailyTxnCount());

        TransactionRequest req = new TransactionRequest();
        req.setDailyTxnCount(3);
        assertEquals(3, ((WithPrimitive) plan.apply(req)).getDailyTxnCount());
    }

    @Test
    void incompatibleTypeIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> CopyPlan.build(TransactionRequest.class, WrongType.class));
    }

    @Test
    void dtoNeedsNoArgConstructor() {
        assertThrows(IllegalArgumentException.class,
                () -> CopyPlan.build(TransactionRequest.class, NoDefaultConstructor.class));
    }
}
