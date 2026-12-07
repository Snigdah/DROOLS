package com.example.droolspoc.decision.model;

/** Risk band of a holder, derived from the credit score: LOW (score 650 or more) or HIGH. */
public class RiskBand {

    private final String level;
    private final Integer creditScore;

    public RiskBand(String level, Integer creditScore) {
        this.level = level;
        this.creditScore = creditScore;
    }

    public String getLevel() {
        return level;
    }

    public Integer getCreditScore() {
        return creditScore;
    }
}
