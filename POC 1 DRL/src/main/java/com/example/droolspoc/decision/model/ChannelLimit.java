package com.example.droolspoc.decision.model;

import java.math.BigDecimal;

/** Per-transaction cash limit of a channel (context key {@code channelLimit}). */
public class ChannelLimit {

    private final String channel;
    private final BigDecimal perTxnLimit;

    public ChannelLimit(String channel, BigDecimal perTxnLimit) {
        this.channel = channel;
        this.perTxnLimit = perTxnLimit;
    }

    public String getChannel() {
        return channel;
    }

    public BigDecimal getPerTxnLimit() {
        return perTxnLimit;
    }
}
