package com.example.droolspoc.decision.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Card issuance payload (decision flow CARD_ISSUANCE). Routed by its class name through META_DECISION_FLOW.REQUEST_CLASS.
 * {@code cardType} and {@code monthlyIncome} feed the card offer as single values (value mode);
 * {@code userId} and {@code accountNo} fill parameter DTOs by name.
 */
@Getter
@Setter
public class CardApplicationRequest {

    @NotBlank(message = "userId is required")
    private String userId;

    /** Account the card is linked to. */
    @NotBlank(message = "accountNo is required")
    private String accountNo;

    /** DEBIT or CREDIT. */
    @NotBlank(message = "cardType is required")
    private String cardType;

    /** Credit limit the customer asks for (0 for a debit card). */
    @NotNull(message = "requestedLimit is required")
    @PositiveOrZero(message = "requestedLimit must be 0 or more")
    private BigDecimal requestedLimit;

    @NotNull(message = "monthlyIncome is required")
    @Positive(message = "monthlyIncome must be greater than 0")
    private BigDecimal monthlyIncome;

    /** BRANCH or COURIER (informational). */
    private String deliveryChannel;
}
