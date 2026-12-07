package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.model.Deposit;
import org.springframework.stereotype.Service;

/** DEPOSIT_OPENING - request data as a lookup (context key {@code deposit}); one DTO parameter. */
@Service
public class DepositLookupService {

    /** @param dto filled by the engine from {@code DepositOpeningRequest} */
    public Deposit deposit(Deposit dto) {
        return dto;
    }
}
