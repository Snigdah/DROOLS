package com.example.droolspoc.model;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Loan application data, context key {@code loan}. Also the parameter DTO of
 * {@code LoanLookupService.loan(..)}: the rule engine fills it from {@code LoanRequest} by property name
 * (userId, amount, tenureMonths, purpose) and the method returns it.
 */
@Getter
@Setter
public class Loan {

    private String userId;
    private BigDecimal amount;
    private Integer tenureMonths;
    private String purpose;
}
