package com.example.droolspoc.service;

import com.example.droolspoc.dto.AccountCloseRequest;
import com.example.droolspoc.model.SettlementQuote;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Computes the closure settlement. Stands in for business logic a service already runs before it asks
 * the rule engine - the result is handed to the engine as a provided value instead of being looked up.
 */
@Service
public class SettlementService {

    /** Early-closure fee of this POC. */
    static final BigDecimal EARLY_CLOSURE_FEE = new BigDecimal("500.00");

    /**
     * @param request the closure request; {@code earlyClosure = true} adds the early-closure fee
     * @return the settlement quote the closure rules read as {@code settlement.*}
     */
    public SettlementQuote quote(AccountCloseRequest request) {
        boolean early = Boolean.TRUE.equals(request.getEarlyClosure());
        BigDecimal charges = early ? EARLY_CLOSURE_FEE : BigDecimal.ZERO;
        return new SettlementQuote(early, charges, "BDT");
    }
}
