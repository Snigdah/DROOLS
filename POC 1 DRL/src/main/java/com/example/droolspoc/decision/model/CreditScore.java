package com.example.droolspoc.decision.model;

/** Credit bureau score of an applicant (context key {@code creditScore}); null when the bureau has no record. */
public class CreditScore {

    private final String userId;
    private final Integer score;

    public CreditScore(String userId, Integer score) {
        this.userId = userId;
        this.score = score;
    }

    public String getUserId() {
        return userId;
    }

    public Integer getScore() {
        return score;
    }
}
