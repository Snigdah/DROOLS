package com.example.droolspoc.decision.model;

/** Bank-wide deposit policy (context key {@code depositPolicy}); read by a no-argument lookup. */
public class DepositPolicy {

    private final Integer maxTenureMonths;
    private final Integer dpsMinTenureMonths;

    public DepositPolicy(Integer maxTenureMonths, Integer dpsMinTenureMonths) {
        this.maxTenureMonths = maxTenureMonths;
        this.dpsMinTenureMonths = dpsMinTenureMonths;
    }

    public Integer getMaxTenureMonths() {
        return maxTenureMonths;
    }

    public Integer getDpsMinTenureMonths() {
        return dpsMinTenureMonths;
    }
}
