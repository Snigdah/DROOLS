package leads.ruleengine.decision.service.fixture;

import java.math.BigDecimal;

/** Test fixture: a looked-up per-user limit. */
public class UserLimit {
    private BigDecimal limit;

    public UserLimit() {
    }

    public UserLimit(BigDecimal limit) {
        this.limit = limit;
    }

    public BigDecimal getLimit() { return limit; }
    public void setLimit(BigDecimal limit) { this.limit = limit; }
}
