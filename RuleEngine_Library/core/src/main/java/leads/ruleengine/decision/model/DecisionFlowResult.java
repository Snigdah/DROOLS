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

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One key of a decision flow's result ({@code META_DECISION_FLOW_RESULT}, 4.4.1): the name a value will be returned
 * under and its data type. A flow has any number of them (one-to-many from {@link DecisionFlow}).
 * Developer-seeded, like the lookups and the field catalog.
 *
 * <p><b>4.5.0:</b> {@code decisionEngine.execute(..)} returns a {@code Map<String, Object>} with exactly these
 * keys, each value of the Java type of its {@link #dataType} ({@link #JAVA_TYPES}) or {@code null}. Every decision
 * rule computes one key ({@code DEFN_DECISION_DEFINITION.RESULT_ID}); since 4.5.2 a key may have several rules but only
 * one ACTIVE rule, and a key no active rule gives a value to is {@code null}. {@code GET /admin/decision/flows/{flowCode}/results} lists the keys
 * with the rule that computes each.</p>
 *
 * @author K M Farhat Snigdah
 */
@Entity
@Table(name = "META_DECISION_FLOW_RESULT",
        uniqueConstraints = @UniqueConstraint(name = "UK_META_DEC_FLOW_RESULT_KEY", columnNames = {"FLOW_ID", "RESULT_KEY"}))
public class DecisionFlowResult {

    public static final String NUMBER = "NUMBER";
    public static final String INTEGER = "INTEGER";
    public static final String LONG = "LONG";
    public static final String DOUBLE = "DOUBLE";
    public static final String STRING = "STRING";
    public static final String BOOLEAN = "BOOLEAN";

    /** The allowed {@link #dataType} values and the Java type each one is returned as (same set as the DB check). */
    public static final Map<String, Class<?>> JAVA_TYPES;

    static {
        Map<String, Class<?>> m = new LinkedHashMap<>();
        m.put(NUMBER, BigDecimal.class);
        m.put(INTEGER, Integer.class);
        m.put(LONG, Long.class);
        m.put(DOUBLE, Double.class);
        m.put(STRING, String.class);
        m.put(BOOLEAN, Boolean.class);
        JAVA_TYPES = java.util.Collections.unmodifiableMap(m);
    }

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "decision_flow_result_seq")
    @SequenceGenerator(name = "decision_flow_result_seq", sequenceName = "META_DECISION_FLOW_RESULT_SEQ", allocationSize = 1)
    private Long id;

    /** Owning flow. EAGER - small table. */
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "FLOW_ID", nullable = false)
    private DecisionFlow flow;

    /** Key the value is returned under. Mandatory, unique per flow, a Java identifier. */
    @Column(name = "RESULT_KEY", nullable = false, length = 100)
    private String resultKey;

    /** One of {@link #JAVA_TYPES}' keys: NUMBER, INTEGER, LONG, DOUBLE, STRING, BOOLEAN. */
    @Column(name = "DATA_TYPE", nullable = false, length = 20)
    private String dataType;

    /** The Java type values of this key have, or {@code null} for an unknown data type. */
    public Class<?> javaType() {
        return dataType == null ? null : JAVA_TYPES.get(dataType.trim().toUpperCase());
    }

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

    public String getResultKey() {
        return resultKey;
    }

    public void setResultKey(String resultKey) {
        this.resultKey = resultKey;
    }

    public String getDataType() {
        return dataType;
    }

    public void setDataType(String dataType) {
        this.dataType = dataType;
    }
}
