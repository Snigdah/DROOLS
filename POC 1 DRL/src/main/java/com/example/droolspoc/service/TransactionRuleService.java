package com.example.droolspoc.service;

import com.example.droolspoc.dto.TransactionRequest;
import com.example.droolspoc.dto.TransactionResponse;
import leads.ruleengine.core.context.RuleResult;
import leads.ruleengine.core.service.RuleExecutionService;
import org.springframework.stereotype.Service;

/**
 * Transfer flow (TRANSFER_TRANSACTION).
 *
 * <p><b>rule-engine 4.x:</b> no context class and no {@code buildContext()} any more. The service hands
 * the request to the library; the library</p>
 * <ol>
 *   <li>routes {@code TransactionRequest} to the flow (META_RULE_FLOW.REQUEST_CLASS),</li>
 *   <li>runs the flow's META_RULE_FLOW_LOOKUP rows in parallel on virtual threads - here 6 services, 7 methods:
 *       {@code TransactionLookupService.transaction}, {@code LimitLookupService.userLimit},
 *       {@code ProductLookupService.product}, {@code UserLookupService.user},
 *       {@code UserLookupService.userBlock}, {@code RiskLookupService.riskProfile} (4.2: a DTO and three
 *       single values) and {@code FxRateLookupService.fxRates} (4.2: no parameter) - building each argument
 *       as its META_RULE_FLOW_LOOKUP_PARAM rows say, and skipping any whose key no active rule reads,</li>
 *   <li>fires SECURITY, TRANSFER, VELOCITY, COMPLIANCE in order and returns the decision.</li>
 * </ol>
 * <p>A lookup that throws (unknown user, no limit, unknown account -> HTTP 422) stops the request at once
 * and its exception reaches the caller unchanged.</p>
 */
@Service
public class TransactionRuleService {

    private final RuleExecutionService ruleEngine;

    public TransactionRuleService(RuleExecutionService ruleEngine) {
        this.ruleEngine = ruleEngine;
    }

    public TransactionResponse validate(TransactionRequest request) {
        // Everything the rules read is looked up by the library from the request.
        RuleResult result = ruleEngine.execute(request);
        return new TransactionResponse(result.isValid(), result.isPermissionDenied(), result.getMessage());
    }
}
