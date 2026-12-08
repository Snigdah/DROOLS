package com.example.droolspoc.lookup;

import com.example.droolspoc.model.EmiQuote;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Loan flow - context key {@code emi}.
 *
 * <p>Scenario covered (rule-engine 4.2.0): <b>only single values, no DTO</b>. Both META_RULE_FLOW_LOOKUP_PARAM rows use
 * value mode:</p>
 * <pre>
 *   POSITION  PARAM_TYPE            SOURCE_PROPERTY  argument
 *   1         java.math.BigDecimal  amount           request.getAmount()
 *   2         java.lang.Integer     tenureMonths     request.getTenureMonths()  (may be null)
 * </pre>
 * <p>{@code Integer}, not {@code int}: the request may leave {@code tenureMonths} empty, and a primitive parameter
 * cannot take null (the library would fail the request and warns about it at startup).</p>
 */
@Service
public class EmiLookupService {

    /** Flat yearly interest of this POC (10%). */
    static final BigDecimal YEARLY_RATE = new BigDecimal("0.10");

    /** Tenure used when the request has none. */
    static final int DEFAULT_TENURE = 12;

    /**
     * @param amount       loan principal
     * @param tenureMonths tenure in months, or null for {@link #DEFAULT_TENURE}
     * @return the EMI quote: total = amount x (1 + 10% x years), installment = total / months
     */
    public EmiQuote emi(BigDecimal amount, Integer tenureMonths) {
        int months = (tenureMonths == null || tenureMonths <= 0) ? DEFAULT_TENURE : tenureMonths;
        BigDecimal years = BigDecimal.valueOf(months).divide(BigDecimal.valueOf(12), 6, RoundingMode.HALF_UP);
        BigDecimal total = amount.multiply(BigDecimal.ONE.add(YEARLY_RATE.multiply(years)))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal installment = total.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
        return new EmiQuote(months, total, installment);
    }
}
