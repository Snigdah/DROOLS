package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.lookup.dto.GetDepositQuote;
import com.example.droolspoc.decision.model.DepositQuote;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * DEPOSIT_OPENING - context key {@code depositQuote}.
 *
 * <p>Scenario: <b>a DTO and a single value in one method</b>:</p>
 * <pre>
 *   POSITION  PARAM_TYPE                                                  SOURCE_PROPERTY
 *   1         com.example.droolspoc.decision.lookup.dto.GetDepositQuote   (NULL)        depositType, amount copied
 *   2         java.lang.Integer                                           tenureMonths  request.getTenureMonths()
 * </pre>
 * <p>FIXED: minimum 50,000 at 9%. DPS: minimum 1,000 at 8%. Maturity = amount x (1 + rate x months / 12).</p>
 */
@Service
public class DepositQuoteLookupService {

    public DepositQuote quote(GetDepositQuote dto, Integer tenureMonths) {
        BigDecimal min;
        BigDecimal rate;
        if ("FIXED".equals(dto.getDepositType())) {
            min = new BigDecimal("50000");
            rate = new BigDecimal("9.00");
        } else if ("DPS".equals(dto.getDepositType())) {
            min = new BigDecimal("1000");
            rate = new BigDecimal("8.00");
        } else {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Unknown depositType=" + dto.getDepositType());
        }
        BigDecimal years = BigDecimal.valueOf(tenureMonths).divide(BigDecimal.valueOf(12), 6, RoundingMode.HALF_UP);
        BigDecimal maturity = dto.getAmount()
                .multiply(BigDecimal.ONE.add(rate.movePointLeft(2).multiply(years)))
                .setScale(2, RoundingMode.HALF_UP);
        return new DepositQuote(dto.getDepositType(), min, rate, maturity);
    }
}
