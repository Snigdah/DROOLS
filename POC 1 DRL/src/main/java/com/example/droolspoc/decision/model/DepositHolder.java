package com.example.droolspoc.decision.model;

/**
 * The deposit holder (context key {@code holder}). {@link #getRiskBand()} is a NESTED object and may be null (no
 * credit record): the catalog path {@code holder.riskBand!.level} reads it null-safely.
 */
public class DepositHolder {

    private final String userId;
    private final String fullName;
    private final RiskBand riskBand;

    public DepositHolder(String userId, String fullName, RiskBand riskBand) {
        this.userId = userId;
        this.fullName = fullName;
        this.riskBand = riskBand;
    }

    public String getUserId() {
        return userId;
    }

    public String getFullName() {
        return fullName;
    }

    public RiskBand getRiskBand() {
        return riskBand;
    }
}
