package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.model.CardOffer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

/**
 * CARD_ISSUANCE - context key {@code cardOffer}.
 *
 * <p>Scenario: <b>two single values, no DTO</b> (value mode):</p>
 * <pre>
 *   POSITION  PARAM_TYPE            SOURCE_PROPERTY
 *   1         java.lang.String      cardType
 *   2         java.math.BigDecimal  monthlyIncome
 * </pre>
 * <p>Credit card: limit up to 3 x monthly income; tier PLATINUM from 200,000 income, GOLD from 50,000, else
 * CLASSIC. Debit card: CLASSIC, no credit limit.</p>
 */
@Service
public class CardOfferLookupService {

    static final BigDecimal LIMIT_MULTIPLIER = new BigDecimal("3");
    static final BigDecimal PLATINUM_INCOME = new BigDecimal("200000");
    static final BigDecimal GOLD_INCOME = new BigDecimal("50000");

    public CardOffer offer(String cardType, BigDecimal monthlyIncome) {
        if ("DEBIT".equals(cardType)) {
            return new CardOffer(cardType, "CLASSIC", BigDecimal.ZERO);
        }
        if (!"CREDIT".equals(cardType)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Unknown cardType=" + cardType);
        }
        String tier = monthlyIncome.compareTo(PLATINUM_INCOME) >= 0 ? "PLATINUM"
                : monthlyIncome.compareTo(GOLD_INCOME) >= 0 ? "GOLD" : "CLASSIC";
        return new CardOffer(cardType, tier, monthlyIncome.multiply(LIMIT_MULTIPLIER));
    }
}
