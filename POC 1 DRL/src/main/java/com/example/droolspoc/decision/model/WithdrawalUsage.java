package com.example.droolspoc.decision.model;

import java.math.BigDecimal;

/** What the customer already withdrew today (context key {@code usage}). */
public class WithdrawalUsage {

    private final String userId;
    private final Integer countToday;
    private final BigDecimal withdrawnToday;

    public WithdrawalUsage(String userId, Integer countToday, BigDecimal withdrawnToday) {
        this.userId = userId;
        this.countToday = countToday;
        this.withdrawnToday = withdrawnToday;
    }

    public String getUserId() {
        return userId;
    }

    public Integer getCountToday() {
        return countToday;
    }

    public BigDecimal getWithdrawnToday() {
        return withdrawnToday;
    }
}
