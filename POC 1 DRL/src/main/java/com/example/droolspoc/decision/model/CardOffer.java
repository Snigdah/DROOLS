package com.example.droolspoc.decision.model;

import java.math.BigDecimal;

/** The card the bank can offer for a card type and income (context key {@code cardOffer}). */
public class CardOffer {

    private final String cardType;
    /** CLASSIC, GOLD or PLATINUM. */
    private final String tier;
    /** Highest credit limit the bank grants (0 for a debit card). */
    private final BigDecimal maxLimit;

    public CardOffer(String cardType, String tier, BigDecimal maxLimit) {
        this.cardType = cardType;
        this.tier = tier;
        this.maxLimit = maxLimit;
    }

    public String getCardType() {
        return cardType;
    }

    public String getTier() {
        return tier;
    }

    public BigDecimal getMaxLimit() {
        return maxLimit;
    }
}
