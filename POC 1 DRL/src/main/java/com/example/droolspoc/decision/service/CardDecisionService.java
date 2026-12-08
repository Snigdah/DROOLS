package com.example.droolspoc.decision.service;

import com.example.droolspoc.decision.dto.CardDecisionResult;
import com.example.droolspoc.decision.dto.CardApplicationRequest;
import leads.ruleengine.decision.context.DecisionResults;
import leads.ruleengine.decision.service.DecisionExecutionService;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Decision flow CARD_ISSUANCE: everything the rules read is looked up by the decision engine from the request
 * (application, user, creditScore, cardOffer, account). Six return-based rules compute the six result keys.
 *
 * <p><b>How to read the result</b> (rule-engine 4.5.x): {@code decisionEngine.execute(..)} returns a
 * {@code Map<String, Object>} with one entry per {@code META_DECISION_FLOW_RESULT} row of the flow. The map key is
 * the {@code RESULT_KEY}; the value has the Java type of its {@code DATA_TYPE}, or is {@code null} when no rule
 * gave a value. The result keys of CARD_ISSUANCE (seeded by {@code D04_decision_flow_result.sql}):</p>
 * <pre>
 *   RESULT_KEY     DATA_TYPE  Java type
 *   approved       BOOLEAN    Boolean
 *   cardTier       STRING     String
 *   approvedLimit  NUMBER     BigDecimal   (always BigDecimal, also for whole numbers)
 *   annualFee      NUMBER     BigDecimal
 *   scoreGap       INTEGER    Integer      (null for a DEBIT card)
 *   rejectReason   STRING     String       (null when approved)
 * </pre>
 */
@Service
public class CardDecisionService {

    private final DecisionExecutionService decisionEngine;

    // Constructor injection: the decision engine is the only dependency.
    public CardDecisionService(DecisionExecutionService decisionEngine) {
        this.decisionEngine = decisionEngine;
    }

    /**
     * Runs the CARD_ISSUANCE decision and returns its result map unchanged (the controller sends it as JSON).
     * The typed reads below show how a service uses the values in its own code.
     */
    public Map<String, Object> decide(CardApplicationRequest request) {
        // Step 1: one call - the engine routes by request class, runs the lookups and the rules.
        Map<String, Object> out = decisionEngine.execute(request);

        // Step 2: copy the values into a typed object - each property gets the result key with the same name.
        CardDecisionResult result = DecisionResults.fill(out, new CardDecisionResult());

        return out;
    }
}
