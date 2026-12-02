package com.example.droolspoc;

import com.example.droolspoc.dto.AccountCloseRequest;
import com.example.droolspoc.dto.AccountCloseResponse;
import com.example.droolspoc.dto.TransactionRequest;
import com.example.droolspoc.dto.TransactionResponse;
import com.example.droolspoc.model.SettlementQuote;
import com.example.droolspoc.service.ClosureRuleService;
import com.example.droolspoc.service.SettlementService;
import com.example.droolspoc.service.TransactionRuleService;
import leads.ruleengine.core.context.RuleResult;
import leads.ruleengine.core.service.RuleExecutionService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the rule services (JUnit 5 + Mockito). The rule engine is mocked: these tests check what the
 * services hand to it and how they map its decision, not the rules themselves (run test-requests.http or
 * seed.ps1 -Test against a running app for that).
 */
class TransactionRuleServiceTest {

    @Test
    void transferPassesOnlyTheRequestAndMapsABlock() {
        // given: the engine blocks
        RuleExecutionService engine = mock(RuleExecutionService.class);
        RuleResult blocked = new RuleResult();
        blocked.block("Blocked: over limit");
        TransactionRequest request = new TransactionRequest();
        when(engine.execute(same(request))).thenReturn(blocked);

        // when
        TransactionResponse response = new TransactionRuleService(engine).validate(request);

        // then: execute(request) - no context object, no provided map
        verify(engine).execute(same(request));
        assertFalse(response.valid());
        assertTrue(response.permissionDenied());
        assertEquals("Blocked: over limit", response.message());
    }

    @Test
    void transferWithNoMatchingRuleIsValid() {
        RuleExecutionService engine = mock(RuleExecutionService.class);
        when(engine.execute(any(TransactionRequest.class))).thenReturn(new RuleResult());

        TransactionResponse response = new TransactionRuleService(engine).validate(new TransactionRequest());

        assertTrue(response.valid());
        assertFalse(response.permissionDenied());
    }

    @Test
    @SuppressWarnings("unchecked")
    void closurePassesTheSettlementAsAProvidedValue() {
        RuleExecutionService engine = mock(RuleExecutionService.class);
        when(engine.execute(any(), anyMap())).thenReturn(new RuleResult());
        AccountCloseRequest request = new AccountCloseRequest();
        request.setAccountNo("ACC-900");
        request.setEarlyClosure(true);

        AccountCloseResponse response = new ClosureRuleService(engine, new SettlementService()).validate(request);

        ArgumentCaptor<Map<String, ?>> provided = ArgumentCaptor.forClass(Map.class);
        verify(engine).execute(same(request), provided.capture());
        SettlementQuote quote = (SettlementQuote) provided.getValue().get("settlement");
        assertEquals(1, provided.getValue().size());
        assertTrue(quote.isEarlyClosure());
        assertEquals(0, new BigDecimal("500.00").compareTo(quote.getPendingCharges()));
        assertTrue(response.valid());
    }

    @Test
    void settlementWithoutEarlyClosureHasNoCharges() {
        AccountCloseRequest request = new AccountCloseRequest();   // earlyClosure null -> false
        SettlementQuote quote = new SettlementService().quote(request);
        assertFalse(quote.isEarlyClosure());
        assertEquals(0, BigDecimal.ZERO.compareTo(quote.getPendingCharges()));
    }
}
