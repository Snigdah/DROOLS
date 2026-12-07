package com.example.droolspoc.decision.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Cash withdrawal payload (decision flow CASH_WITHDRAWAL). {@code terminalId} is not used by any lookup: the service
 * resolves the terminal's cash position itself and passes it as the provided value {@code vault}.
 */
@Getter
@Setter
public class CashWithdrawalRequest {

    @NotBlank(message = "userId is required")
    private String userId;

    @NotBlank(message = "accountNo is required")
    private String accountNo;

    @NotNull(message = "amount is required")
    @Positive(message = "amount must be greater than 0")
    private BigDecimal amount;

    /** ATM, AGENT or BRANCH. */
    @NotBlank(message = "channel is required")
    private String channel;

    /** ATM / agent outlet / branch till the cash comes from, e.g. ATM-01. */
    @NotBlank(message = "terminalId is required")
    private String terminalId;
}
