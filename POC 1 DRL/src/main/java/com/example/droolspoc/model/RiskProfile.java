package com.example.droolspoc.model;

import java.math.BigDecimal;

/**
 * Transfer flow - context key {@code riskProfile}. Computed by {@code RiskLookupService.riskProfile(..)}, the
 * POC's example of a lookup method with <b>several parameters that mix DTOs and single values</b>
 * (rule-engine 4.2.0, META_RULE_FLOW_LOOKUP_PARAM).
 *
 * <p>Rules read {@code riskProfile.score} (catalog field) - the higher, the riskier.</p>
 */
public class RiskProfile {

    /** The customer the profile was computed for (the request's {@code userId}, passed as {@code customerId}). */
    private final String customerId;

    /** 0..100. AGENT channel +40, ONLINE +20, debit-restricted account +30, amount of 100,000 or more +30. */
    private final Integer score;

    /** LOW (below 50), MEDIUM (50..89), HIGH (90 and above). */
    private final String level;

    /** The amount the score was computed for. */
    private final BigDecimal amount;

    public RiskProfile(String customerId, Integer score, String level, BigDecimal amount) {
        this.customerId = customerId;
        this.score = score;
        this.level = level;
        this.amount = amount;
    }

    public String getCustomerId() {
        return customerId;
    }

    public Integer getScore() {
        return score;
    }

    public String getLevel() {
        return level;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
