package com.example.droolspoc.decision.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * The CARD_ISSUANCE result as a typed object. Filled from the decision engine's result map with
 * {@code DecisionResults.fill(out, new CardDecisionResult())}: each property gets the value of the result key
 * with the same name. Property types are the Java types of the keys' DATA_TYPE (no conversion).
 */
@Getter
@Setter
public class CardDecisionResult {
    private Boolean approved;          // BOOLEAN
    private String cardTier;           // STRING
    private BigDecimal approvedLimit;  // NUMBER
    private BigDecimal annualFee;      // NUMBER
    private Integer scoreGap;          // INTEGER, null for a DEBIT card
    private String rejectReason;       // STRING, null when approved
}
