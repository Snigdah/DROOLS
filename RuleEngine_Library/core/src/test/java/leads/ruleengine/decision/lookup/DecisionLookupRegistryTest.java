package leads.ruleengine.decision.lookup;

import leads.ruleengine.decision.model.DecisionFlow;
import leads.ruleengine.decision.model.DecisionFlowLookup;
import leads.ruleengine.decision.model.DecisionFlowLookupParam;
import leads.ruleengine.decision.model.DecisionFlowProvided;
import leads.ruleengine.decision.repository.DecisionFlowLookupRepository;
import leads.ruleengine.decision.repository.DecisionFlowProvidedRepository;
import leads.ruleengine.decision.repository.DecisionFlowRepository;
import leads.ruleengine.decision.service.fixture.Transaction;
import leads.ruleengine.decision.service.fixture.TransactionRequest;
import leads.ruleengine.decision.service.fixture.UserLimit;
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
 * META_DECISION_FLOW_LOOKUP + META_DECISION_FLOW_PROVIDED resolution: both tables feed one key space per flow, provided rows need
 * only a loadable class, lookup rows a real bean method.
 */
class DecisionLookupRegistryTest {

    /** A lookup service the registry can resolve (it is never called here). */
    public static class LimitService {
        public UserLimit userLimit(Transaction dto) {
            return new UserLimit(BigDecimal.TEN);
        }
    }

    private DecisionFlowLookupRepository lookupRepo;
    private DecisionFlowProvidedRepository providedRepo;
    private DecisionLookupRegistry registry;
    private DecisionFlow flow;

    @BeforeEach
    void setUp() {
        lookupRepo = mock(DecisionFlowLookupRepository.class);
        providedRepo = mock(DecisionFlowProvidedRepository.class);
        DecisionFlowRepository flowRepo = mock(DecisionFlowRepository.class);
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getClassLoader()).thenReturn(getClass().getClassLoader());
        when(context.getBeanNamesForType(eq(LimitService.class), anyBoolean(), anyBoolean()))
                .thenReturn(new String[]{"limitService"});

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

    @Test
    void providedRowNeedsOnlyALoadableClass() {
        DecisionLookupRegistry.Resolution r = registry.check(provided(null, "settlement", UserLimit.class.getName()));
        assertEquals("settlement", r.root());
        assertSame(UserLimit.class, r.type());
        assertTrue(r.lookup() == null && r.provided() != null);
    }

    @Test
    void providedRowWithUnknownClassIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> registry.check(provided(null, "settlement", "com.example.NoSuchClass")));
    }

    @Test
    void lookupRowResolvesMethodAndCopyPlan() {
        DecisionLookupRegistry.Resolution r = registry.check(lookup(null, "userLimit"));
        assertSame(UserLimit.class, r.type());
        assertEquals(1, r.lookup().arguments().size());
        assertEquals(ArgumentPlan.Mode.DTO, r.lookup().arguments().get(0).mode());
        assertTrue(r.lookup().arguments().get(0).readProperties().contains("amount"));
    }

    @Test
    void providedKeyMayNotRepeatALookupKey() {
        when(lookupRepo.findByFlow_IdOrderByIdAsc(1L)).thenReturn(List.of(lookup(10L, "userLimit")));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> registry.check(provided(null, "userLimit", UserLimit.class.getName())));
        assertTrue(e.getMessage().contains("already used"), e.getMessage());
    }

    @Test
    void lookupKeyMayNotRepeatAProvidedKey() {
        when(providedRepo.findByFlow_IdOrderByIdAsc(1L)).thenReturn(List.of(provided(20L, "userLimit", UserLimit.class.getName())));
        assertThrows(IllegalArgumentException.class, () -> registry.check(lookup(null, "userLimit")));
    }

    @Test
    void startupBuildsBothKindsIntoOneFlowView() {
        when(lookupRepo.findAll()).thenReturn(List.of(lookup(10L, "userLimit")));
        when(providedRepo.findAll()).thenReturn(List.of(provided(20L, "settlement", UserLimit.class.getName())));
        registry.init();
        FlowLookups fl = registry.forFlow(1L);
        assertEquals(1, fl.lookups().size());
        assertTrue(fl.provided().containsKey("settlement"));
        assertEquals(2, fl.types().size());
        assertTrue(fl.isLookupKey("userLimit"));
    }

    @Test
    void startupFailsOnAnInvalidProvidedRow() {
        when(providedRepo.findAll()).thenReturn(List.of(provided(20L, "bad-name", UserLimit.class.getName())));
        assertThrows(IllegalStateException.class, () -> registry.init());
    }

    // ---- helpers ------------------------------------------------------------------------

    private DecisionFlowLookup lookup(Long id, String target) {
        DecisionFlowLookup row = new DecisionFlowLookup();
        row.setId(id);
        row.setFlow(flow);
        row.setServiceClass(LimitService.class.getName());
        row.setMethodName("userLimit");
        row.addParam(new DecisionFlowLookupParam(1, Transaction.class.getName(), null));
        row.setTargetName(target);
        return row;
    }

    private DecisionFlowProvided provided(Long id, String target, String type) {
        DecisionFlowProvided row = new DecisionFlowProvided();
        row.setId(id);
        row.setFlow(flow);
        row.setTargetName(target);
        row.setProvidedType(type);
        return row;
    }
}
