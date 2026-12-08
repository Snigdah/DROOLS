package com.example.droolspoc.decision.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * The CASH_WITHDRAWAL result as a typed object, filled with {@code DecisionResults.fill(..)}. Only the keys the
 * service needs are declared: result keys without a property (maxAmount, balanceAfter) are simply ignored.
 */
@Getter
@Setter
public class CashWithdrawalDecisionResult {
    private Boolean approved;              // BOOLEAN
    private String reason;                 // STRING, null when approved
    private BigDecimal fee;                // NUMBER
    private Integer remainingWithdrawals;  // INTEGER
    private String terminalType;           // STRING, 4.5.5: rule "Terminal type" uses LIKE on withdrawal.terminalId
}
