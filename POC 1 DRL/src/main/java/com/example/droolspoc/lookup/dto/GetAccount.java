package com.example.droolspoc.lookup.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * Parameter DTO of {@code AccountLookupService.account(..)}.
 * {@code accountNo} is copied from {@code AccountCloseRequest.accountNo}.
 */
@Getter
@Setter
public class GetAccount {

    /** The account the customer wants to close. */
    private String accountNo;
}
