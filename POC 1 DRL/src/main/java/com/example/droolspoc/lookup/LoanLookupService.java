package com.example.droolspoc.lookup;

import com.example.droolspoc.model.Loan;
import org.springframework.stereotype.Service;

/**
 * Loan flow - puts the loan application (request data) into the context under key {@code loan}.
 * Same pattern as {@link TransactionLookupService}: the library fills the DTO, the method returns it.
 */
@Service
public class LoanLookupService {

    /**
     * @param dto a {@link Loan} filled from {@code LoanRequest} (userId, amount, tenureMonths, purpose)
     * @return the same object
     */
    public Loan loan(Loan dto) {
        return dto;
    }
}
