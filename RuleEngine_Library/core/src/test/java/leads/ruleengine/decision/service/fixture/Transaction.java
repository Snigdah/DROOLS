package leads.ruleengine.decision.service.fixture;

import java.math.BigDecimal;

/** Test fixture: request data as returned by a "transaction" lookup. */
public class Transaction {
    private BigDecimal amount;
    private String currency;
    /** 4.5.5 LIKE tests: free text, a boolean (LIKE must reject it) and a nested object. */
    private String remarks;
    private Boolean international;
    private Card card;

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
    public String getRemarks() { return remarks; }
    public void setRemarks(String remarks) { this.remarks = remarks; }
    public Boolean getInternational() { return international; }
    public void setInternational(Boolean international) { this.international = international; }
    public Card getCard() { return card; }
    public void setCard(Card card) { this.card = card; }

    /** Builder-style helper for the LIKE tests. */
    public Transaction remarks(String remarks) {
        this.remarks = remarks;
        return this;
    }

    /** Nested object, for a {@code transaction.card!.type} path. */
    public static class Card {
        private CardType type;

        public Card() {
        }

        public Card(CardType type) {
            this.type = type;
        }

        public CardType getType() { return type; }
        public void setType(CardType type) { this.type = type; }
    }

    /** An enum field: LIKE matches its name. */
    public enum CardType { VISA_GOLD, MASTER_CLASSIC }
}
