package com.example.droolspoc.lookup;

import com.example.droolspoc.model.FxRates;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Transfer flow - context key {@code fxRates}.
 *
 * <p>Scenario covered (rule-engine 4.2.0): <b>a lookup method with no parameter</b>. Its META_RULE_FLOW_LOOKUP row has
 * no META_RULE_FLOW_LOOKUP_PARAM rows, so the library calls {@code fxRates()} with nothing from the request. A real
 * service would read a rate table or a treasury API here; the POC reads configuration.</p>
 */
@Service
public class FxRateLookupService {

    private final FxRates rates;

    // Constructor injection of the configured values (application.yml, poc.fx.*).
    public FxRateLookupService(@Value("${poc.fx.usd-bdt-rate:120.00}") BigDecimal usdBdtRate,
                               @Value("${poc.fx.usd-cap-per-txn:1000}") BigDecimal usdCapPerTxn) {
        this.rates = new FxRates(usdBdtRate, usdCapPerTxn);
    }

    /** @return today's FX settings; the same object for every request */
    public FxRates fxRates() {
        return rates;
    }
}
