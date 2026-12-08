package leads.ruleengine.decision.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.ArrayList;
import java.util.List;

/**
 * One lookup of a flow ({@code META_DECISION_FLOW_LOOKUP}): {@link #serviceClass} + {@link #methodName} + the ordered
 * {@link #params} (child table {@code META_DECISION_FLOW_LOOKUP_PARAM}, 4.2.0) name a method on a Spring bean of the
 * consuming service. The library builds every argument from the request (a DTO filled by matching property
 * names, or one request property's value - see {@link DecisionFlowLookupParam}), calls the method and stores the
 * result under {@link #targetName} in the context map.
 *
 * <p>A lookup with no parameter rows calls a no-argument method. Up to 4.1 the single parameter lived in the
 * column {@code PARAM_DTO}; the 4.2.0 migration moves it to one parameter row (position 1, DTO mode).</p>
 *
 * <p>Values the caller passes itself ({@code execute(request, provided)}) are declared in the separate table
 * {@code META_DECISION_FLOW_PROVIDED} ({@link DecisionFlowProvided}) - they have no method.</p>
 *
 * <p>{@link #targetName} is mandatory and unique per flow, across BOTH tables (checked by the lookup registry;
 * the database enforces it per table): it is the key in the context map and the first segment of every
 * catalog {@code drlPath} that reads the value. The library never derives a name from a return type.</p>
 *
 * @author K M Farhat Snigdah
 */
@Entity
@Table(name = "META_DECISION_FLOW_LOOKUP",
        uniqueConstraints = @UniqueConstraint(name = "UK_META_DEC_FLOW_LOOKUP_TARGET", columnNames = {"FLOW_ID", "TARGET_NAME"}))
public class DecisionFlowLookup {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "decision_flow_lookup_seq")
    @SequenceGenerator(name = "decision_flow_lookup_seq", sequenceName = "META_DECISION_FLOW_LOOKUP_SEQ", allocationSize = 1)
    private Long id;

    /** Owning flow. A lookup always belongs to exactly one flow. EAGER - small table. */
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "FLOW_ID", nullable = false)
    private DecisionFlow flow;

    /** FQN of the Spring bean class holding the method. */
    @Column(name = "SERVICE_CLASS", nullable = false, length = 500)
    private String serviceClass;

    /** Name of the method in {@link #serviceClass}. */
    @Column(name = "METHOD_NAME", nullable = false, length = 200)
    private String methodName;

    /**
     * The method's parameters, in declaration order. Saved and deleted with the lookup. EAGER - a handful of
     * rows per lookup, read once when the registry is built.
     */
    @OneToMany(mappedBy = "lookup", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    private List<DecisionFlowLookupParam> params = new ArrayList<>();

    /** Context-map key (and catalog root). Mandatory, unique per flow, a Java identifier. */
    @Column(name = "TARGET_NAME", nullable = false, length = 100)
    private String targetName;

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

    public String getServiceClass() {
        return serviceClass;
    }

    public void setServiceClass(String serviceClass) {
        this.serviceClass = serviceClass;
    }

    public String getMethodName() {
        return methodName;
    }

    public void setMethodName(String methodName) {
        this.methodName = methodName;
    }

    /** The parameters in position order (never null). */
    public List<DecisionFlowLookupParam> getParams() {
        return params;
    }

    /** Replace the parameters; each one is linked back to this lookup. */
    public void setParams(List<DecisionFlowLookupParam> newParams) {
        List<DecisionFlowLookupParam> copy = newParams == null ? List.of() : new ArrayList<>(newParams);
        this.params.clear();
        copy.forEach(this::addParam);
    }

    /** Append one parameter and link it back to this lookup. */
    public void addParam(DecisionFlowLookupParam param) {
        param.setLookup(this);
        this.params.add(param);
    }

    public String getTargetName() {
        return targetName;
    }

    public void setTargetName(String targetName) {
        this.targetName = targetName;
    }
}
