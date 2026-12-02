package com.example.droolspoc.lookup.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * Parameter DTO of {@code LimitLookupService.userLimit(..)}.
 *
 * <p>Two properties are copied from {@code TransactionRequest} by name: {@code userId} and
 * {@code transactionMode}. Shows that a DTO may carry more than one key.</p>
 */
@Getter
@Setter
public class GetUserLimit {

    /** Copied from TransactionRequest.userId. */
    private String userId;

    /** Copied from TransactionRequest.transactionMode (ONLINE, TRANSFER, ...). */
    private String transactionMode;
}
