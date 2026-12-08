package com.example.droolspoc.decision.controller;

import com.example.droolspoc.decision.dto.CardApplicationRequest;
import com.example.droolspoc.decision.dto.CashWithdrawalRequest;
import com.example.droolspoc.decision.dto.DepositOpeningRequest;
import com.example.droolspoc.decision.service.CardDecisionService;
import com.example.droolspoc.decision.service.CashWithdrawalDecisionService;
import com.example.droolspoc.decision.service.DepositDecisionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * The three decision-engine flows of the POC (rule-engine 4.5.0, {@code decisionEngine.execute}). Each endpoint
 * returns the flow's result map (META_DECISION_FLOW_RESULT keys, null when no rule gave a value).
 */
@RestController
@RequestMapping("/api/decisions")
public class DecisionController {

    private final CardDecisionService cardDecisionService;
    private final CashWithdrawalDecisionService cashWithdrawalDecisionService;
    private final DepositDecisionService depositDecisionService;

    public DecisionController(CardDecisionService cardDecisionService,
                              CashWithdrawalDecisionService cashWithdrawalDecisionService,
                              DepositDecisionService depositDecisionService) {
        this.cardDecisionService = cardDecisionService;
        this.cashWithdrawalDecisionService = cashWithdrawalDecisionService;
        this.depositDecisionService = depositDecisionService;
    }

    @PostMapping("/card-issuance")
    public ResponseEntity<Map<String, Object>> cardIssuance(@Valid @RequestBody CardApplicationRequest request) {
        return ResponseEntity.ok(cardDecisionService.decide(request));
    }

    @PostMapping("/cash-withdrawal")
    public ResponseEntity<Map<String, Object>> cashWithdrawal(@Valid @RequestBody CashWithdrawalRequest request) {
        return ResponseEntity.ok(cashWithdrawalDecisionService.decide(request));
    }

    @PostMapping("/deposit-opening")
    public ResponseEntity<Map<String, Object>> depositOpening(@Valid @RequestBody DepositOpeningRequest request) {
        return ResponseEntity.ok(depositDecisionService.decide(request));
    }
}
