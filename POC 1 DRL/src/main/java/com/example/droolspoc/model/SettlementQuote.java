package com.example.droolspoc.model;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Closure flow - a value the SERVICE computes before it calls the rule engine and passes in:
 * {@code ruleEngine.execute(request, Map.of("settlement", quote))}.
 *
 * <p>Scenario covered: <b>provided value</b>. META_RULE_FLOW_PROVIDED holds its row
 * (TARGET_NAME {@code settlement}, PROVIDED_TYPE {@code com.example.droolspoc.model.SettlementQuote}) - no method; the
 * library never looks it up, it only checks that the caller passed this type under this key. Because the
 * type is declared, catalog field {@code settlement.pendingCharges} is checked against this class when a
 * rule is saved.</p>
 *
 * <p>Not a JPA entity - it lives in {@code model} only because the rule-facing types are kept together.</p>
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SettlementQuote {

    /** True when the customer closes before the account's minimum term. */
    private boolean earlyClosure;

    /** Charges the customer must pay before the account can be closed. */
    private BigDecimal pendingCharges;

    /** Currency of {@link #pendingCharges}. */
    private String currency;
}
