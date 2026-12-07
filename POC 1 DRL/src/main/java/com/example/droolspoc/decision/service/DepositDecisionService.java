package com.example.droolspoc.decision.service;

import com.example.droolspoc.decision.dto.DepositOpeningRequest;
import leads.ruleengine.decision.service.DecisionExecutionService;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Decision flow DEPOSIT_OPENING: deposit (request data), user (overload user(String)), sourceAccount (overload
 * account(String) fed by a differently named request property), depositQuote (DTO + value), depositPolicy
 * (no argument) and holder (nested, null-safe path) - all looked up by the decision engine.
 */
@Service
public class DepositDecisionService {

    private final DecisionExecutionService decisionEngine;

    public DepositDecisionService(DecisionExecutionService decisionEngine) {
        this.decisionEngine = decisionEngine;
    }

    /**
     * rule-engine 4.5.0: approved, reason, interestRate, maturityAmount, productCode, tenureDays (null when no
     * rule gave a value).
     */
    public Map<String, Object> decide(DepositOpeningRequest request) {
        return decisionEngine.execute(request);
    }
}
