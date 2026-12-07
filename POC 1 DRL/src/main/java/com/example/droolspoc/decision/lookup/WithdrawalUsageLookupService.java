package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.lookup.dto.GetWithdrawalUsage;
import com.example.droolspoc.decision.model.WithdrawalUsage;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;

/**
 * CASH_WITHDRAWAL - context key {@code usage}: today's withdrawals of the customer. One DTO parameter
 * ({@link GetWithdrawalUsage}, userId + accountNo copied by name). A real service would query the day's
 * transactions; the POC keeps a fixed table: USER-004 has already made 5 withdrawals today.
 */
@Service
public class WithdrawalUsageLookupService {

    static final Map<String, WithdrawalUsage> TODAY = Map.of(
            "USER-004", new WithdrawalUsage("USER-004", 5, new BigDecimal("30000")));

    public WithdrawalUsage usage(GetWithdrawalUsage dto) {
        return TODAY.getOrDefault(dto.getUserId(), new WithdrawalUsage(dto.getUserId(), 0, BigDecimal.ZERO));
    }
}
