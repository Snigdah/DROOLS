package com.example.droolspoc.decision.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Term deposit opening payload (decision flow DEPOSIT_OPENING). The source account is looked up through the
 * overload {@code AccountLookupService.account(String)} with SOURCE_PROPERTY {@code sourceAccountNo}: the request
 * property and the parameter have different names.
 */
@Getter
@Setter
public class DepositOpeningRequest {

    @NotBlank(message = "userId is required")
    private String userId;

    /** Account the deposit is funded from. */
    @NotBlank(message = "sourceAccountNo is required")
    private String sourceAccountNo;

    @NotNull(message = "amount is required")
    @Positive(message = "amount must be greater than 0")
    private BigDecimal amount;

    @NotNull(message = "tenureMonths is required")
    @Positive(message = "tenureMonths must be greater than 0")
    private Integer tenureMonths;

    /** FIXED (fixed deposit) or DPS (monthly savings scheme). */
    @NotBlank(message = "depositType is required")
    private String depositType;

    private String nomineeName;
}
