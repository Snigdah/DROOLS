package leads.ruleengine.decision.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

/**
 * The flow master <b>and</b> the router - one row per flow.
 *
 * <p>Routing is 1:1 - one request DTO class maps to exactly one flow - so the routing key
 * ({@code requestClass}) lives here as a UNIQUE column rather than in a separate mapping table.
 * The consuming service calls {@code execute(context, <RequestClass>.class, ...)}; the engine
 * looks the class name up here to find the flow, then runs the flow's groups.</p>
 *
 * <p>The flow's context entries are rows of {@code DECISION_FLOW_LOOKUP} (lookups) and {@code DECISION_FLOW_PROVIDED}
 * (values the caller passes).
 * {@code factType} is a 3.x leftover: nullable and not read since 4.0.0.</p>
 *
 * <p>Developer-managed: flows are seeded by the DBA / startup, never created by end users.</p>
 *
 * @author K M Farhat Snigdah
 */
@Entity
@Table(name = "DECISION_FLOW")
public class DecisionFlow {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "decision_flow_seq")
    @SequenceGenerator(name = "decision_flow_seq", sequenceName = "DECISION_FLOW_SEQ", allocationSize = 1)
    private Long id;

    /** Stable flow code, e.g. {@code TRANSFER_TRANSACTION}. Unique. */
    @Column(name = "FLOW_CODE", nullable = false, unique = true, length = 255)
    private String flowCode;

    /** Fully-qualified request DTO class - the execute() routing key. Unique, 1:1 with the flow. */
    @Column(name = "REQUEST_CLASS", unique = true, length = 500)
    private String requestClass;

    /**
     * 3.x: fully-qualified context class the flow's rules matched on. Since 4.0.0 not read (the rule fact is
     * the context map); nullable, kept for migration, to be dropped in a later release.
     */
    @Column(name = "FACT_TYPE", length = 500)
    private String factType;

    /** Friendly label for the UI, e.g. {@code Transfer Transaction}. */
    @Column(name = "LABEL", length = 255)
    private String label;

    @Column(name = "ACTIVE", nullable = false)
    private boolean active = true;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFlowCode() {
        return flowCode;
    }

    public void setFlowCode(String flowCode) {
        this.flowCode = flowCode;
    }

    public String getRequestClass() {
        return requestClass;
    }

    public void setRequestClass(String requestClass) {
        this.requestClass = requestClass;
    }

    public String getFactType() {
        return factType;
    }

    public void setFactType(String factType) {
        this.factType = factType;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
