package com.example.droolspoc.decision.lookup.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Parameter DTO (position 1) of {@code DepositQuoteLookupService.quote(GetDepositQuote, Integer)}: depositType and
 * amount copied from the request. The tenure comes as a single value (position 2).
 */
@Getter
@Setter
public class GetDepositQuote {
    private String depositType;
    private BigDecimal amount;
}
