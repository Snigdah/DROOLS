package com.example.droolspoc.decision.model;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Request data of CARD_ISSUANCE as the rules see it (context key {@code application}). The decision engine fills it
 * from {@code CardApplicationRequest} by property name (DTO mode) and {@code CardApplicationLookupService} returns it.
 */
@Getter
@Setter
public class CardApplication {
    private String userId;
    private String accountNo;
    private String cardType;          // DEBIT | CREDIT
    private BigDecimal requestedLimit;
    private BigDecimal monthlyIncome;
    private String deliveryChannel;
}
