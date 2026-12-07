package com.example.droolspoc.decision.service;

import com.example.droolspoc.decision.dto.CardApplicationRequest;
import leads.ruleengine.decision.service.DecisionExecutionService;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Decision flow CARD_ISSUANCE: everything the rules read is looked up by the decision engine from the request
 * (application, user, creditScore, cardOffer, account). Six return-based rules compute the six result keys.
 */
@Service
public class CardDecisionService {

    private final DecisionExecutionService decisionEngine;

    public CardDecisionService(DecisionExecutionService decisionEngine) {
        this.decisionEngine = decisionEngine;
    }

    /**
     * rule-engine 4.5.0: the flow's result keys (DECISION_FLOW_RESULT) with the values the rules computed -
     * approved, cardTier, approvedLimit, annualFee, scoreGap, rejectReason; null when no rule gave one.
     */
    public Map<String, Object> decide(CardApplicationRequest request) {
        return decisionEngine.execute(request);
    }
}
