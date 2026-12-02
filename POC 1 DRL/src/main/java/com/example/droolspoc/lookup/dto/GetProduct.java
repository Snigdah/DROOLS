package com.example.droolspoc.lookup.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * Parameter DTO of {@code ProductLookupService.product(..)}.
 * {@code sourceAccount} is copied from {@code TransactionRequest.sourceAccount}.
 */
@Getter
@Setter
public class GetProduct {

    /** The debit account whose product flags (debit-restricted, ...) the rules read. */
    private String sourceAccount;
}
