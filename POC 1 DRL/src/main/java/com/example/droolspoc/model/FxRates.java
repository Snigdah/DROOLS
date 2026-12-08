package com.example.droolspoc.model;

import java.math.BigDecimal;

/**
 * Transfer flow - context key {@code fxRates}. Returned by {@code FxRateLookupService.fxRates()}, the POC's example
 * of a lookup method with <b>no parameter at all</b> (rule-engine 4.2.0: a lookup without META_RULE_FLOW_LOOKUP_PARAM
 * rows). The values come from configuration ({@code poc.fx.*} in application.yml).
 *
 * <p>Rules read {@code fxRates.usdCapPerTxn} (catalog field).</p>
 */
public class FxRates {

    /** BDT for one USD. Informational. */
    private final BigDecimal usdBdtRate;

    /** Largest USD amount allowed in one transfer. */
    private final BigDecimal usdCapPerTxn;

    public FxRates(BigDecimal usdBdtRate, BigDecimal usdCapPerTxn) {
        this.usdBdtRate = usdBdtRate;
        this.usdCapPerTxn = usdCapPerTxn;
    }

    public BigDecimal getUsdBdtRate() {
        return usdBdtRate;
    }

    public BigDecimal getUsdCapPerTxn() {
        return usdCapPerTxn;
    }
}
