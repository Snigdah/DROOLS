package com.example.droolspoc.service;

import com.example.droolspoc.dto.LoanRequest;
import com.example.droolspoc.dto.LoanResponse;
import leads.ruleengine.core.context.RuleResult;
import leads.ruleengine.core.service.RuleExecutionService;
import org.springframework.stereotype.Service;

/**
 * Loan flow (LOAN_APPLICATION).
 *
 * <p>The library builds the context from 4 services: {@code LoanLookupService.loan} (request data),
 * {@code CustomerLookupService.customer}, {@code UserLookupService.user} - the same user lookup the
 * transfer flow uses, registered again for this flow - and {@code EmiLookupService.emi(amount, tenureMonths)}
 * (4.2: two single values from the request, no DTO).</p>
 *
 * <p>Scenario covered: <b>skip unused lookups</b>. The flow also has a {@code userBlock} lookup row, but no
 * active loan rule reads {@code userBlock.*}, so with {@code rule-engine.lookups.skip-unused=true} the
 * library never calls it. Activate a rule that reads it and the lookup starts running - no code change.</p>
 */
@Service
public class LoanRuleService {

    private final RuleExecutionService ruleEngine;

    public LoanRuleService(RuleExecutionService ruleEngine) {
        this.ruleEngine = ruleEngine;
    }

    public LoanResponse validate(LoanRequest request) {
        RuleResult result = ruleEngine.execute(request);
        return new LoanResponse(result.isValid(), result.isPermissionDenied(), result.getMessage());
    }
}
