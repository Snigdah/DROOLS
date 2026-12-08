package leads.ruleengine.decision.lookup;

import leads.ruleengine.decision.model.DecisionFlow;
import leads.ruleengine.decision.model.DecisionFlowLookup;
import leads.ruleengine.decision.model.DecisionFlowLookupParam;
import leads.ruleengine.decision.repository.DecisionFlowLookupRepository;
import leads.ruleengine.decision.repository.DecisionFlowProvidedRepository;
import leads.ruleengine.decision.repository.DecisionFlowRepository;
import leads.ruleengine.decision.service.fixture.Transaction;
import leads.ruleengine.decision.service.fixture.TransactionRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 4.2.0 - lookup methods with zero, one or many parameters (META_DECISION_FLOW_LOOKUP_PARAM): the exact method is found by
 * name + parameter types in position order, each argument is built from the request, and the row is checked.
 */
class DecisionLookupParamRegistryTest {

    /** Lookup methods of every shape. */
    public static class MultiService {
        /** DTO + two single values. */
        public String combo(Transaction dto, String userId, Integer dailyTxnCount) {
            return dto.getCurrency() + "|" + userId + "|" + dailyTxnCount;
        }

        /** Overload of combo with one single value. */
        public String combo(String userId) {
            return "one:" + userId;
        }

        /** Only single values, no DTO. */
        public BigDecimal fee(String currency, BigDecimal amount) {
            return "BDT".equals(currency) ? amount.multiply(new BigDecimal("0.01")) : BigDecimal.ZERO;
        }

        /** No parameter. */
        public String rates() {
            return "RATES";
        }
    }

    private DecisionFlowLookupRepository lookupRepo;
    private DecisionLookupRegistry registry;
    private DecisionFlow flow;

    @BeforeEach
    void setUp() {
        lookupRepo = mock(DecisionFlowLookupRepository.class);
        DecisionFlowProvidedRepository providedRepo = mock(DecisionFlowProvidedRepository.class);
        DecisionFlowRepository flowRepo = mock(DecisionFlowRepository.class);
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getClassLoader()).thenReturn(getClass().getClassLoader());
        when(context.getBeanNamesForType(eq(MultiService.class), anyBoolean(), anyBoolean()))
                .thenReturn(new String[]{"multiService"});
        when(context.getBean(MultiService.class)).thenReturn(new MultiService());

        flow = new DecisionFlow();
        flow.setId(1L);
        flow.setFlowCode("TRANSFER_TRANSACTION");
        flow.setRequestClass(TransactionRequest.class.getName());
        when(flowRepo.findAll()).thenReturn(List.of(flow));
        when(lookupRepo.findAll()).thenReturn(List.of());
        when(providedRepo.findAll()).thenReturn(List.of());
        when(lookupRepo.findByFlow_IdOrderByIdAsc(any())).thenReturn(List.of());
        when(providedRepo.findByFlow_IdOrderByIdAsc(any())).thenReturn(List.of());

        registry = new DecisionLookupRegistry(lookupRepo, providedRepo, flowRepo, context);
    }

    private static TransactionRequest request() {
        TransactionRequest r = new TransactionRequest();
        r.setUserId("USER-001");
        r.setCurrency("BDT");
        r.setAmount(new BigDecimal("2500"));
        r.setDailyTxnCount(3);
        return r;
    }

    @Test
    void dtoAndValuesAreBuiltInPositionOrder() throws Exception {
        DecisionLookupRegistry.Resolution r = registry.check(lookup(null, "combo", "combo",
                p(1, Transaction.class.getName(), null),
                p(2, "java.lang.String", "userId"),
                p(3, "java.lang.Integer", "dailyTxnCount")));
        assertEquals(3, r.lookup().method().getParameterCount());
        assertSame(String.class, r.type());
        assertEquals("BDT|USER-001|3", r.lookup().invoke(request()));
    }

    @Test
    void positionsMayBeStoredOutOfOrder() throws Exception {
        DecisionLookupRegistry.Resolution r = registry.check(lookup(null, "fee", "fee",
                p(2, "java.math.BigDecimal", "amount"),
                p(1, "java.lang.String", "currency")));
        assertEquals(new BigDecimal("25.00"), r.lookup().invoke(request()));
    }

    @Test
    void overloadIsChosenByParameterTypes() throws Exception {
        DecisionLookupRegistry.Resolution r = registry.check(lookup(null, "combo", "comboOne",
                p(1, "java.lang.String", "userId")));
        assertEquals(1, r.lookup().method().getParameterCount());
        assertEquals("one:USER-001", r.lookup().invoke(request()));
    }

    @Test
    void noArgumentMethodHasNoParameterRows() throws Exception {
        DecisionLookupRegistry.Resolution r = registry.check(lookup(null, "rates", "rates"));
        assertTrue(r.lookup().arguments().isEmpty());
        assertEquals("RATES", r.lookup().invoke(request()));
    }

    @Test
    void wrongTypeListNamesTheMethodsThatExist() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> registry.check(lookup(null, "combo", "combo", p(1, "java.lang.Long", "dailyTxnCount"))));
        assertTrue(e.getMessage().contains("has no public method combo(Long)"), e.getMessage());
        assertTrue(e.getMessage().contains("Found: combo(String), combo(Transaction, String, Integer)"), e.getMessage());
    }

    @Test
    void positionGapIsRejected() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> registry.check(lookup(null, "fee", "fee",
                        p(1, "java.lang.String", "currency"),
                        p(3, "java.math.BigDecimal", "amount"))));
        assertTrue(e.getMessage().contains("without gaps"), e.getMessage());
    }

    @Test
    void simpleTypeNeedsASourceProperty() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> registry.check(lookup(null, "combo", "comboOne", p(1, "java.lang.String", null))));
        assertTrue(e.getMessage().contains("simple type"), e.getMessage());
    }

    @Test
    void sameSignatureTwiceInOneFlowIsRejected() {
        when(lookupRepo.findByFlow_IdOrderByIdAsc(1L)).thenReturn(List.of(
                lookup(10L, "fee", "fee", p(1, "java.lang.String", "currency"), p(2, "java.math.BigDecimal", "amount"))));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> registry.check(lookup(null, "fee", "fee2",
                        p(1, "java.lang.String", "currency"), p(2, "java.math.BigDecimal", "amount"))));
        assertTrue(e.getMessage().contains("already registered"), e.getMessage());
    }

    @Test
    void startupResolvesEveryShape() {
        when(lookupRepo.findAll()).thenReturn(List.of(
                lookup(10L, "combo", "combo", p(1, Transaction.class.getName(), null),
                        p(2, "java.lang.String", "userId"), p(3, "java.lang.Integer", "dailyTxnCount")),
                lookup(11L, "fee", "fee", p(1, "java.lang.String", "currency"), p(2, "java.math.BigDecimal", "amount")),
                lookup(12L, "rates", "rates")));
        registry.init();
        FlowLookups fl = registry.forFlow(1L);
        assertEquals(3, fl.lookups().size());
        assertSame(BigDecimal.class, fl.types().get("fee"));
    }

    // ---- helpers ------------------------------------------------------------------------

    private DecisionFlowLookup lookup(Long id, String method, String target, DecisionFlowLookupParam... params) {
        DecisionFlowLookup row = new DecisionFlowLookup();
        row.setId(id);
        row.setFlow(flow);
        row.setServiceClass(MultiService.class.getName());
        row.setMethodName(method);
        row.setTargetName(target);
        for (DecisionFlowLookupParam p : params) {
            row.addParam(p);
        }
        return row;
    }

    private static DecisionFlowLookupParam p(int position, String type, String source) {
        return new DecisionFlowLookupParam(position, type, source);
    }
}
