package com.example.droolspoc.decision.service;

import com.example.droolspoc.decision.dto.CashWithdrawalRequest;
import com.example.droolspoc.decision.model.VaultPosition;
import leads.ruleengine.decision.service.DecisionExecutionService;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Decision flow CASH_WITHDRAWAL: lookups + a provided value. The service asks {@link VaultService} for the
 * terminal's cash and passes it under key {@code vault} (DECISION_FLOW_PROVIDED row, type VaultPosition):
 * <pre>
 *   decisionEngine.execute(request, Map.of("vault", position));
 * </pre>
 */
@Service
public class CashWithdrawalDecisionService {

    static final String VAULT_KEY = "vault";

    private final DecisionExecutionService decisionEngine;
    private final VaultService vaultService;

    public CashWithdrawalDecisionService(DecisionExecutionService decisionEngine, VaultService vaultService) {
        this.decisionEngine = decisionEngine;
        this.vaultService = vaultService;
    }

    /**
     * rule-engine 4.5.0: approved, reason, maxAmount, remainingWithdrawals, fee, balanceAfter (null when no rule
     * gave a value).
     */
    public Map<String, Object> decide(CashWithdrawalRequest request) {
        // Step 1: business data the service holds anyway - the terminal's cash position.
        VaultPosition position = vaultService.position(request.getTerminalId());

        // Step 2: pass it to the engine; the other keys are looked up by the engine.
        return decisionEngine.execute(request, Map.of(VAULT_KEY, position));
    }
}
