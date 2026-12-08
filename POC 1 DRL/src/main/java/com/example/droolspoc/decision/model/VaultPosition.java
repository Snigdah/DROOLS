package com.example.droolspoc.decision.model;

import java.math.BigDecimal;

/**
 * Cash available at the terminal the money comes from. Not looked up: {@code CashWithdrawalDecisionService} gets it
 * from {@code VaultService} and passes it as the provided value {@code vault} (META_DECISION_FLOW_PROVIDED).
 */
public class VaultPosition {

    private final String terminalId;
    private final BigDecimal available;

    public VaultPosition(String terminalId, BigDecimal available) {
        this.terminalId = terminalId;
        this.available = available;
    }

    public String getTerminalId() {
        return terminalId;
    }

    public BigDecimal getAvailable() {
        return available;
    }
}
