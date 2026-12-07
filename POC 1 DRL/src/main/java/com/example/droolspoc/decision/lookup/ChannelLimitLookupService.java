package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.model.ChannelLimit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Map;

/**
 * CASH_WITHDRAWAL - context key {@code channelLimit}. One value parameter: SOURCE_PROPERTY {@code channel}.
 * An unknown channel is a business error: 422, the request stops before any rule runs (fail fast).
 */
@Service
public class ChannelLimitLookupService {

    static final Map<String, BigDecimal> PER_TXN_LIMIT = Map.of(
            "ATM", new BigDecimal("20000"),
            "AGENT", new BigDecimal("50000"),
            "BRANCH", new BigDecimal("2000000"));

    public ChannelLimit limit(String channel) {
        BigDecimal limit = PER_TXN_LIMIT.get(channel);
        if (limit == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Unknown channel=" + channel);
        }
        return new ChannelLimit(channel, limit);
    }
}
