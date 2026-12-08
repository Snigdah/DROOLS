package leads.ruleengine.decision.service.fixture;

import java.math.BigDecimal;

/** Test fixture: a looked-up per-user limit. */
public class UserLimit {
    private BigDecimal limit;
    /** 4.5.6 type-rule tests: a text, an enum, a true/false and a 1/0 flag stored as a number. */
    private String currency;
    private Transaction.CardType cardType;
    private Boolean active;
    private Integer restricted;

    public UserLimit() {
    }

    public UserLimit(BigDecimal limit) {
        this.limit = limit;
    }

    public BigDecimal getLimit() { return limit; }
    public void setLimit(BigDecimal limit) { this.limit = limit; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Transaction.CardType getCardType() { return cardType; }
    public void setCardType(Transaction.CardType cardType) { this.cardType = cardType; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
    public Integer getRestricted() { return restricted; }
    public void setRestricted(Integer restricted) { this.restricted = restricted; }
}
