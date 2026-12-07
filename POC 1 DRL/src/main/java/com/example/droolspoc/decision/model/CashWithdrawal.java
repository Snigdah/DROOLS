package com.example.droolspoc.decision.model;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** Request data of CASH_WITHDRAWAL as the rules see it (context key {@code withdrawal}), filled by property name. */
@Getter
@Setter
public class CashWithdrawal {
    private String userId;
    private String accountNo;
    private BigDecimal amount;
    private String channel;           // ATM | AGENT | BRANCH
    private String terminalId;
}
