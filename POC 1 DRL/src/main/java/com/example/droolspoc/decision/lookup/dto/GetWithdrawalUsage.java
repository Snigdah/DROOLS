package com.example.droolspoc.decision.lookup.dto;

import lombok.Getter;
import lombok.Setter;

/** Parameter DTO of {@code WithdrawalUsageLookupService.usage(..)}: userId and accountNo copied from the request. */
@Getter
@Setter
public class GetWithdrawalUsage {
    private String userId;
    private String accountNo;
}
