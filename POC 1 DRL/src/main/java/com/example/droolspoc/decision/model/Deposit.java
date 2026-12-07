package com.example.droolspoc.decision.model;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** Request data of DEPOSIT_OPENING as the rules see it (context key {@code deposit}), filled by property name. */
@Getter
@Setter
public class Deposit {
    private String userId;
    private String sourceAccountNo;
    private BigDecimal amount;
    private Integer tenureMonths;
    private String depositType;       // FIXED | DPS
    private String nomineeName;
}
