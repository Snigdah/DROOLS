package leads.ruleengine.decision.lookup;

import leads.ruleengine.decision.service.fixture.Transaction;
import leads.ruleengine.decision.service.fixture.TransactionRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One argument of a lookup method: DTO mode (copy by name) or value mode (one request property), 4.2.0. */
class ArgumentPlanTest {

    private static TransactionRequest request() {
        TransactionRequest r = new TransactionRequest();
        r.setUserId("USER-001");
        r.setCurrency("BDT");
        r.setAmount(new BigDecimal("2500"));
        return r;   // dailyTxnCount stays null
    }

    @Test
    void dtoModeCopiesSameNamedProperties() throws Exception {
        ArgumentPlan plan = ArgumentPlan.of(1, TransactionRequest.class, Transaction.class, null);
        assertEquals(ArgumentPlan.Mode.DTO, plan.mode());
        Transaction t = assertInstanceOf(Transaction.class, plan.resolve(request(), "F", "transaction"));
        assertEquals("BDT", t.getCurrency());
        assertEquals(new BigDecimal("2500"), t.getAmount());
        assertTrue(plan.readProperties().containsAll(List.of("amount", "currency")));
    }

    @Test
    void valueModePassesTheRequestProperty() throws Exception {
        ArgumentPlan plan = ArgumentPlan.of(2, TransactionRequest.class, String.class, "userId");
        assertEquals(ArgumentPlan.Mode.VALUE, plan.mode());
        assertEquals("USER-001", plan.resolve(request(), "F", "x"));
        assertEquals(List.of("userId"), plan.readProperties());
        assertTrue(plan.warnings().isEmpty());
    }

    @Test
    void valueModeWrapperMayBeNull() throws Exception {
        ArgumentPlan plan = ArgumentPlan.of(1, TransactionRequest.class, Integer.class, "dailyTxnCount");
        assertNull(plan.resolve(request(), "F", "x"));
    }

    @Test
    void primitiveFromWrapperWarnsAndFailsOnNull() {
        ArgumentPlan plan = ArgumentPlan.of(1, TransactionRequest.class, int.class, "dailyTxnCount");
        assertEquals(1, plan.warnings().size());
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> plan.resolve(request(), "TRANSFER", "count"));
        assertTrue(e.getMessage().contains("cannot be null"), e.getMessage());
    }

    @Test
    void simpleTypeWithoutSourcePropertyIsRejected() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ArgumentPlan.of(1, TransactionRequest.class, String.class, null));
        assertTrue(e.getMessage().contains("simple type"), e.getMessage());
    }

    @Test
    void unknownSourcePropertyIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> ArgumentPlan.of(1, TransactionRequest.class, String.class, "employeeId"));
    }

    @Test
    void incompatibleTypeIsRejectedWithoutConversion() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ArgumentPlan.of(1, TransactionRequest.class, Integer.class, "userId"));
        assertTrue(e.getMessage().contains("no conversion"), e.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> ArgumentPlan.of(1, TransactionRequest.class, long.class, "dailyTxnCount"));   // no widening
    }

    @Test
    void nestedPathIsNotASourceProperty() {
        assertThrows(IllegalArgumentException.class,
                () -> ArgumentPlan.of(1, TransactionRequest.class, String.class, "customer.employeeId"));
    }
}
