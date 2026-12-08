package leads.ruleengine.decision.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * One value a flow's caller provides ({@code META_DECISION_FLOW_PROVIDED}): the service passes it itself in
 * {@code decisionEngine.execute(request, Map.of(targetName, value))}. There is no method - the library never looks
 * it up. The row only declares the key and the value's class, so builder rules on it get a typed cast and a
 * misspelt field is rejected when the rule is saved, and the engine can check what the caller passes.
 *
 * <p>{@link #targetName} shares one name space with {@link DecisionFlowLookup#getTargetName()}: a key of a flow is
 * either looked up or provided, never both (checked by the lookup registry).</p>
 *
 * @author K M Farhat Snigdah
 */
@Entity
@Table(name = "META_DECISION_FLOW_PROVIDED",
        uniqueConstraints = @UniqueConstraint(name = "UK_META_DEC_FLOW_PROVIDED_TARGET", columnNames = {"FLOW_ID", "TARGET_NAME"}))
public class DecisionFlowProvided {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "decision_flow_provided_seq")
    @SequenceGenerator(name = "decision_flow_provided_seq", sequenceName = "META_DECISION_FLOW_PROVIDED_SEQ", allocationSize = 1)
    private Long id;

    /** Owning flow. EAGER - small table. */
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "FLOW_ID", nullable = false)
    private DecisionFlow flow;

    /** Context-map key (and catalog root). Mandatory, unique per flow, a Java identifier. */
    @Column(name = "TARGET_NAME", nullable = false, length = 100)
    private String targetName;

    /** FQN of the class the caller passes under {@link #targetName}. */
    @Column(name = "PROVIDED_TYPE", nullable = false, length = 500)
    private String providedType;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public DecisionFlow getFlow() {
        return flow;
    }

    public void setFlow(DecisionFlow flow) {
        this.flow = flow;
    }

    public String getTargetName() {
        return targetName;
    }

    public void setTargetName(String targetName) {
        this.targetName = targetName;
    }

    public String getProvidedType() {
        return providedType;
    }

    public void setProvidedType(String providedType) {
        this.providedType = providedType;
    }
}
