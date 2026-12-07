package com.example.droolspoc.decision.service;

import com.example.droolspoc.decision.model.VaultPosition;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Cash available per terminal. Stands in for the cash-management system the withdrawal service talks to anyway;
 * its answer goes to the decision engine as a PROVIDED value, never looked up by the engine.
 * An unknown terminal fails in the service itself (422), before the engine is called.
 */
@Service
public class VaultService {

    static final Map<String, BigDecimal> AVAILABLE = Map.of(
            "ATM-01", new BigDecimal("10000"),
            "ATM-02", new BigDecimal("200000"),
            "AGENT-01", new BigDecimal("3000000"),
            "BRANCH-01", new BigDecimal("5000000"));

    public VaultPosition position(String terminalId) {
        BigDecimal available = AVAILABLE.get(terminalId);
        if (available == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Unknown terminalId=" + terminalId);
        }
        return new VaultPosition(terminalId, available);
    }
}
