package com.example.droolspoc.lookup;

import com.example.droolspoc.lookup.dto.GetProduct;
import com.example.droolspoc.model.Product;
import com.example.droolspoc.model.RiskProfile;
import com.example.droolspoc.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Transfer flow - context key {@code riskProfile}.
 *
 * <p>Scenario covered (rule-engine 4.2.0): <b>one method, four parameters, DTO and single values mixed</b>.
 * The library builds each argument from {@code TransactionRequest}, as the method's META_RULE_FLOW_LOOKUP_PARAM rows
 * say:</p>
 * <pre>
 *   POSITION  PARAM_TYPE                                   SOURCE_PROPERTY  argument
 *   1         com.example.droolspoc.lookup.dto.GetProduct  (NULL)           new GetProduct(), sourceAccount copied by name
 *   2         java.lang.String                             userId           request.getUserId()  - parameter is named customerId
 *   3         java.lang.String                             channel          request.getChannel()
 *   4         java.math.BigDecimal                         amount           request.getAmount()
 * </pre>
 * <p>Row 2 shows that the parameter name does not matter: SOURCE_PROPERTY maps {@code userId} of the request to
 * the {@code customerId} parameter.</p>
 */
@Service
public class RiskLookupService {

    /** Score at and above which the profile is HIGH. A VELOCITY rule blocks it. */
    static final int HIGH = 90;

    private static final BigDecimal LARGE_AMOUNT = new BigDecimal("100000");

    private final ProductRepository productRepository;

    // Constructor injection: the product row gives the debit-restricted flag.
    public RiskLookupService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    /**
     * @param product    DTO mode - {@code sourceAccount} copied from the request
     * @param customerId value mode - the request's {@code userId}
     * @param channel    value mode - the request's {@code channel} (may be null)
     * @param amount     value mode - the request's {@code amount}
     * @return the risk profile; never null (an unknown account simply adds no points)
     */
    @Transactional(readOnly = true)
    public RiskProfile riskProfile(GetProduct product, String customerId, String channel, BigDecimal amount) {
        int score = 0;

        // Step 1: channel risk.
        if ("AGENT".equals(channel)) {
            score += 40;
        } else if ("ONLINE".equals(channel)) {
            score += 20;
        }

        // Step 2: a debit-restricted source account.
        boolean debitRestricted = productRepository.findBySourceAccount(product.getSourceAccount())
                .map(Product::getDrRes)
                .map(flag -> flag == 1)
                .orElse(false);
        if (debitRestricted) {
            score += 30;
        }

        // Step 3: a large amount.
        if (amount != null && amount.compareTo(LARGE_AMOUNT) >= 0) {
            score += 30;
        }

        String level = score >= HIGH ? "HIGH" : score >= 50 ? "MEDIUM" : "LOW";
        return new RiskProfile(customerId, score, level, amount);
    }
}
