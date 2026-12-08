package com.example.droolspoc.service;

import com.example.droolspoc.dto.AccountCloseRequest;
import com.example.droolspoc.dto.AccountCloseResponse;
import com.example.droolspoc.model.SettlementQuote;
import leads.ruleengine.core.context.RuleResult;
import leads.ruleengine.core.service.RuleExecutionService;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Account-closure flow (ACCOUNT_CLOSURE).
 *
 * <p>Scenario covered: <b>lookups + a provided value</b>. The library looks up {@code account}
 * ({@code AccountLookupService}) and {@code user} ({@code UserLookupService.user(String)} - 4.2: an overload,
 * called with the request's userId as a single value); the service adds a value it
 * computed itself, the {@link SettlementQuote}, under key {@code settlement}:</p>
 * <pre>
 *   ruleEngine.execute(request, Map.of("settlement", quote));
 * </pre>
 * <p>The key must be declared in META_RULE_FLOW_PROVIDED (TARGET_NAME settlement, PROVIDED_TYPE SettlementQuote).
 * Passing an undeclared key, a key that is a lookup, or another type fails with IllegalArgumentException.</p>
 */
@Service
public class ClosureRuleService {

    /** TARGET_NAME of the closure flow's META_RULE_FLOW_PROVIDED row. */
    static final String SETTLEMENT_KEY = "settlement";

    private final RuleExecutionService ruleEngine;
    private final SettlementService settlementService;

    public ClosureRuleService(RuleExecutionService ruleEngine, SettlementService settlementService) {
        this.ruleEngine = ruleEngine;
        this.settlementService = settlementService;
    }

    public AccountCloseResponse validate(AccountCloseRequest request) {
        // Step 1: business logic the service runs anyway - compute the settlement.
        SettlementQuote quote = settlementService.quote(request);

        // Step 2: pass it to the engine; account and user are still looked up by the library.
        RuleResult result = ruleEngine.execute(request, Map.of(SETTLEMENT_KEY, quote));

        return new AccountCloseResponse(result.isValid(), result.isPermissionDenied(), result.getMessage());
    }
}
