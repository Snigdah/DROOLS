package com.example.droolspoc.decision.service;

import com.example.droolspoc.decision.dto.CashWithdrawalDecisionResult;
import com.example.droolspoc.decision.dto.CashWithdrawalRequest;
import com.example.droolspoc.decision.model.VaultPosition;
import leads.ruleengine.decision.context.DecisionResults;
import leads.ruleengine.decision.service.DecisionExecutionService;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Decision flow CASH_WITHDRAWAL: lookups + a provided value. The service asks {@link VaultService} for the
 * terminal's cash and passes it under key {@code vault} (META_DECISION_FLOW_PROVIDED row, type VaultPosition):
 * <pre>
 *   decisionEngine.execute(request, Map.of("vault", position));
 * </pre>
 *
 * <p>Result keys of CASH_WITHDRAWAL ({@code D04_decision_flow_result.sql}):</p>
 * <pre>
 *   RESULT_KEY            DATA_TYPE  Java type
 *   approved              BOOLEAN    Boolean
 *   reason                STRING     String       (null when approved)
 *   maxAmount             NUMBER     BigDecimal
 *   remainingWithdrawals  INTEGER    Integer
 *   fee                   NUMBER     BigDecimal
 *   balanceAfter          NUMBER     BigDecimal
 *   terminalType          STRING     String       (4.5.5: terminalId LIKE "ATM" / LIKE "AGENT")
 * </pre>
 */
@Service
public class CashWithdrawalDecisionService {

    static final String VAULT_KEY = "vault";

    private final DecisionExecutionService decisionEngine;
    private final VaultService vaultService;

    // Constructor injection: the decision engine and the service that knows the terminal's cash.
    public CashWithdrawalDecisionService(DecisionExecutionService decisionEngine, VaultService vaultService) {
        this.decisionEngine = decisionEngine;
        this.vaultService = vaultService;
    }

    /** Runs the CASH_WITHDRAWAL decision and returns its result map unchanged. */
    public Map<String, Object> decide(CashWithdrawalRequest request) {
        // Step 1: business data the service holds anyway - the terminal's cash position.
        VaultPosition position = vaultService.position(request.getTerminalId());

        // Step 2: pass it to the engine; the other keys are looked up by the engine.
        Map<String, Object> out = decisionEngine.execute(request, Map.of(VAULT_KEY, position));

        // Step 3: copy the values into a typed object - each property gets the result key with the same name.
        CashWithdrawalDecisionResult result = DecisionResults.fill(out, new CashWithdrawalDecisionResult());

        return out;
    }
}
