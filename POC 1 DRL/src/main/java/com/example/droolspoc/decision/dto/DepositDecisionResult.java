package com.example.droolspoc.decision.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * The DEPOSIT_OPENING result as a typed object, filled with {@code DecisionResults.fill(..)}. This flow also
 * uses the DOUBLE and LONG data types.
 */
@Getter
@Setter
public class DepositDecisionResult {
    private Boolean approved;           // BOOLEAN
    private String reason;              // STRING, null when approved
    private Double interestRate;        // DOUBLE
    private BigDecimal maturityAmount;  // NUMBER
    private String productCode;         // STRING
    private Long tenureDays;            // LONG
}
