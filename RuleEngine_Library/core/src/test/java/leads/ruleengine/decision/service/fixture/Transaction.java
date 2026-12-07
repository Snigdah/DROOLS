package leads.ruleengine.decision.service.fixture;

import java.math.BigDecimal;

/** Test fixture: request data as returned by a "transaction" lookup. */
public class Transaction {
    private BigDecimal amount;
    private String currency;

    public Transaction() {
    }

    public Transaction(BigDecimal amount, String currency) {
        this.amount = amount;
        this.currency = currency;
    }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
}
