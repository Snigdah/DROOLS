package com.example.droolspoc.model;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Transfer data, context key {@code transaction}. Also the parameter DTO of
 * {@code TransactionLookupService.transaction(..)}: the rule engine fills it from {@code TransactionRequest}
 * by property name (every field below has the same name there) and the method returns it.
 */
@Getter
@Setter
public class Transaction {

    private String sourceAccount;
    private String sourceBranch;
    private String destinationAccount;
    private BigDecimal amount;
    private String debitCredit;      // DR | CR
    private String currency;
    private BigDecimal exchangeRate;
    private String remarks;
    private String userId;
    private String transactionMode;  // TRANSFER | CREDIT
    private String channel;          // ATM | POS | ONLINE | BRANCH | AGENT
    private String country;          // destination country: BD, US, UK, AE, SG, OTHER
    private Integer dailyTxnCount;   // number of transfers the user already made today
}
