package com.example.droolspoc.lookup.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * Parameter DTO of {@code CustomerLookupService.customer(..)}.
 * {@code userId} is copied from {@code LoanRequest.userId}.
 */
@Getter
@Setter
public class GetCustomer {

    /** The applicant whose credit score the loan rules read. */
    private String userId;
}
