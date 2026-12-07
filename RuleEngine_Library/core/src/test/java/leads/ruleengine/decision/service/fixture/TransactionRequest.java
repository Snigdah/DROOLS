package leads.ruleengine.decision.service.fixture;

import java.math.BigDecimal;

/** Test fixture: the request a service receives. */
public class TransactionRequest {
    private String userId;
    private BigDecimal amount;
    private String currency;
    private Integer dailyTxnCount;

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Integer getDailyTxnCount() { return dailyTxnCount; }
    public void setDailyTxnCount(Integer dailyTxnCount) { this.dailyTxnCount = dailyTxnCount; }
}
