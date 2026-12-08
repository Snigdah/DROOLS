package com.example.droolspoc.lookup.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * Parameter DTO of {@code UserLookupService.user(..)} and {@code UserLookupService.userBlock(..)}.
 *
 * <p>The rule-engine library creates a new instance per request and copies every property whose name
 * also exists on the request class (here: {@code userId}). The same DTO is used by TWO methods of one
 * service - META_RULE_FLOW_LOOKUP.METHOD_NAME tells the library which one a row calls.</p>
 */
@Getter
@Setter
public class GetUser {

    /** Copied from TransactionRequest / LoanRequest / AccountCloseRequest.userId. */
    private String userId;
}
