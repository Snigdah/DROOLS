package com.example.droolspoc.decision.service;

import com.example.droolspoc.decision.dto.DepositDecisionResult;
import com.example.droolspoc.decision.dto.DepositOpeningRequest;
import leads.ruleengine.decision.context.DecisionResults;
import leads.ruleengine.decision.service.DecisionExecutionService;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Decision flow DEPOSIT_OPENING: deposit (request data), user (overload user(String)), sourceAccount (overload
 * account(String) fed by a differently named request property), depositQuote (DTO + value), depositPolicy
 * (no argument) and holder (nested, null-safe path) - all looked up by the decision engine.
 *
 * <p>Result keys of DEPOSIT_OPENING ({@code D04_decision_flow_result.sql}) - this flow uses the DOUBLE and LONG
 * data types too:</p>
 * <pre>
 *   RESULT_KEY      DATA_TYPE  Java type
 *   approved        BOOLEAN    Boolean
 *   reason          STRING     String       (null when approved)
 *   interestRate    DOUBLE     Double
 *   maturityAmount  NUMBER     BigDecimal
 *   productCode     STRING     String
 *   tenureDays      LONG       Long
 * </pre>
 */
@Service
public class DepositDecisionService {

    private final DecisionExecutionService decisionEngine;

    // Constructor injection: the decision engine is the only dependency.
    public DepositDecisionService(DecisionExecutionService decisionEngine) {
        this.decisionEngine = decisionEngine;
    }

    /** Runs the DEPOSIT_OPENING decision and returns its result map unchanged. */
    public Map<String, Object> decide(DepositOpeningRequest request) {
        // Step 1: one call - every value the rules read is looked up by the engine.
        Map<String, Object> out = decisionEngine.execute(request);

        // Step 2: copy the values into a typed object - each property gets the result key with the same name.
        DepositDecisionResult result = DecisionResults.fill(out, new DepositDecisionResult());

        return out;
    }
}
