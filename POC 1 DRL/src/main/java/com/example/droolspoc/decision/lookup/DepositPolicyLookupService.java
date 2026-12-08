package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.model.DepositPolicy;
import org.springframework.stereotype.Service;

/**
 * DEPOSIT_OPENING - context key {@code depositPolicy}. Scenario: <b>a no-argument method</b> (no
 * META_DECISION_FLOW_LOOKUP_PARAM rows). Maximum tenure 120 months; a DPS needs at least 12 months.
 */
@Service
public class DepositPolicyLookupService {

    private static final DepositPolicy POLICY = new DepositPolicy(120, 12);

    public DepositPolicy policy() {
        return POLICY;
    }
}
