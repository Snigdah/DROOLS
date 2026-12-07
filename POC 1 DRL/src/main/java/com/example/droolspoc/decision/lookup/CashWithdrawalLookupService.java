package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.model.CashWithdrawal;
import org.springframework.stereotype.Service;

/** CASH_WITHDRAWAL - request data as a lookup (context key {@code withdrawal}); one DTO parameter. */
@Service
public class CashWithdrawalLookupService {

    /** @param dto filled by the engine from {@code CashWithdrawalRequest} */
    public CashWithdrawal withdrawal(CashWithdrawal dto) {
        return dto;
    }
}
