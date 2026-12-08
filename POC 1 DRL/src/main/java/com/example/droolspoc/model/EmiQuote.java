package com.example.droolspoc.model;

import java.math.BigDecimal;

/**
 * Loan flow - context key {@code emi}. Returned by {@code EmiLookupService.emi(BigDecimal, Integer)}, the POC's
 * example of a lookup method whose parameters are <b>only single values, no DTO</b> (rule-engine 4.2.0, value
 * mode: each META_RULE_FLOW_LOOKUP_PARAM row has a SOURCE_PROPERTY).
 *
 * <p>Rules read {@code emi.monthlyInstallment} (catalog field).</p>
 */
public class EmiQuote {

    /** Loan tenure the quote was computed for (12 when the request had none). */
    private final Integer tenureMonths;

    /** Principal plus flat interest. */
    private final BigDecimal totalPayable;

    /** {@link #totalPayable} divided by {@link #tenureMonths}, rounded to 2 decimals. */
    private final BigDecimal monthlyInstallment;

    public EmiQuote(Integer tenureMonths, BigDecimal totalPayable, BigDecimal monthlyInstallment) {
        this.tenureMonths = tenureMonths;
        this.totalPayable = totalPayable;
        this.monthlyInstallment = monthlyInstallment;
    }

    public Integer getTenureMonths() {
        return tenureMonths;
    }

    public BigDecimal getTotalPayable() {
        return totalPayable;
    }

    public BigDecimal getMonthlyInstallment() {
        return monthlyInstallment;
    }
}
