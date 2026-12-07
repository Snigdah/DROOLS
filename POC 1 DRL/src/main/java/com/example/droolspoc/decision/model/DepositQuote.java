package com.example.droolspoc.decision.model;

import java.math.BigDecimal;

/** Product terms for a deposit type, amount and tenure (context key {@code depositQuote}). */
public class DepositQuote {

    private final String depositType;
    private final BigDecimal minAmount;
    private final BigDecimal ratePercent;
    private final BigDecimal maturityAmount;

    public DepositQuote(String depositType, BigDecimal minAmount, BigDecimal ratePercent, BigDecimal maturityAmount) {
        this.depositType = depositType;
        this.minAmount = minAmount;
        this.ratePercent = ratePercent;
        this.maturityAmount = maturityAmount;
    }

    public String getDepositType() {
        return depositType;
    }

    public BigDecimal getMinAmount() {
        return minAmount;
    }

    public BigDecimal getRatePercent() {
        return ratePercent;
    }

    public BigDecimal getMaturityAmount() {
        return maturityAmount;
    }
}
