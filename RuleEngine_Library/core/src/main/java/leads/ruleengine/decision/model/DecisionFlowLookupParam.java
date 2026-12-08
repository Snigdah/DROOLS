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
 * One parameter of a lookup method ({@code META_DECISION_FLOW_LOOKUP_PARAM}, 4.2.0). A lookup has zero or more of these,
 * ordered by {@link #position}; together their {@link #paramType}s are the exact parameter list of the method.
 *
 * <p>How the library fills the argument depends only on {@link #sourceProperty}:</p>
 * <ul>
 *   <li><b>{@code SOURCE_PROPERTY} NULL - DTO mode:</b> the library creates a new {@link #paramType} (public
 *       no-arg constructor) and copies every request property with the same name into it, exactly as in 4.0/4.1.
 *       Simple types ({@code int}, {@code Integer}, {@code String}, {@code BigDecimal}, dates, enums, ...)
 *       cannot be filled this way and are rejected.</li>
 *   <li><b>{@code SOURCE_PROPERTY} set - value mode:</b> the library reads that top-level property of the request
 *       ({@code request.getEmployeeId()}) and passes its value as the argument. The property's type must be
 *       assignable to {@link #paramType}; there is no conversion.</li>
 * </ul>
 *
 * <p>Example - {@code getStudent(GetStudent, Integer userId, GetProfile, String shift)}:</p>
 * <pre>
 *   POSITION  PARAM_TYPE                      SOURCE_PROPERTY
 *   1         com.x.GetStudent                (null)        -&gt; new GetStudent(), same-named copy
 *   2         java.lang.Integer               employeeId    -&gt; request.getEmployeeId()
 *   3         com.x.GetProfile                (null)        -&gt; new GetProfile(), same-named copy
 *   4         java.lang.String                shift         -&gt; request.getShift()
 * </pre>
 *
 * @author K M Farhat Snigdah
 */
@Entity
@Table(name = "META_DECISION_FLOW_LOOKUP_PARAM",
        uniqueConstraints = @UniqueConstraint(name = "UK_META_DEC_FLOW_LOOKUP_PARAM_POS",
                columnNames = {"LOOKUP_ID", "PARAM_POSITION"}))
public class DecisionFlowLookupParam {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "decision_flow_lookup_param_seq")
    @SequenceGenerator(name = "decision_flow_lookup_param_seq", sequenceName = "META_DECISION_FLOW_LOOKUP_PARAM_SEQ", allocationSize = 1)
    private Long id;

    /** Owning lookup. The database deletes parameters with their lookup (ON DELETE CASCADE). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "LOOKUP_ID", nullable = false)
    private DecisionFlowLookup lookup;

    /** 1-based position in the method's parameter list. Positions of one lookup are 1..n without gaps. */
    @Column(name = "PARAM_POSITION", nullable = false)
    private Integer position;

    /**
     * The parameter type exactly as declared on the method: a fully qualified class name
     * ({@code java.lang.Integer}, {@code com.x.GetStudent}) or a primitive name ({@code int}, {@code long}, ...).
     */
    @Column(name = "PARAM_TYPE", nullable = false, length = 500)
    private String paramType;

    /** Request property that supplies the value (value mode), or null for DTO mode. Top-level property name only. */
    @Column(name = "SOURCE_PROPERTY", length = 100)
    private String sourceProperty;

    public DecisionFlowLookupParam() {
    }

    public DecisionFlowLookupParam(Integer position, String paramType, String sourceProperty) {
        this.position = position;
        this.paramType = paramType;
        this.sourceProperty = sourceProperty;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public DecisionFlowLookup getLookup() {
        return lookup;
    }

    public void setLookup(DecisionFlowLookup lookup) {
        this.lookup = lookup;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }

    public String getParamType() {
        return paramType;
    }

    public void setParamType(String paramType) {
        this.paramType = paramType;
    }

    public String getSourceProperty() {
        return sourceProperty;
    }

    public void setSourceProperty(String sourceProperty) {
        this.sourceProperty = sourceProperty;
    }
}
