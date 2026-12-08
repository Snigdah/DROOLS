package leads.ruleengine.decision.model;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** META_DECISION_FLOW_RESULT (4.4.1): data types, their Java types, and the DDL check list. */
class DecisionFlowResultTest {

    private static DecisionFlowResult row(String dataType) {
        DecisionFlowResult r = new DecisionFlowResult();
        r.setResultKey("k");
        r.setDataType(dataType);
        return r;
    }

    @Test
    void everyDataTypeHasItsJavaType() {
        assertThat(row("NUMBER").javaType()).isEqualTo(BigDecimal.class);
        assertThat(row("INTEGER").javaType()).isEqualTo(Integer.class);
        assertThat(row("LONG").javaType()).isEqualTo(Long.class);
        assertThat(row("DOUBLE").javaType()).isEqualTo(Double.class);
        assertThat(row("STRING").javaType()).isEqualTo(String.class);
        assertThat(row("BOOLEAN").javaType()).isEqualTo(Boolean.class);
        assertThat(row(" boolean ").javaType()).isEqualTo(Boolean.class);
    }

    @Test
    void unknownDataTypeHasNoJavaType() {
        assertThat(row("ENUM").javaType()).isNull();
        assertThat(row(null).javaType()).isNull();
    }

    @Test
    void ddlCheckAllowsExactlyTheSameDataTypes() throws Exception {
        String ddl;
        try (InputStream in = getClass().getResourceAsStream("/db/oracle/decision-schema-oracle.sql")) {
            assertThat(in).isNotNull();
            ddl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher m = Pattern.compile("CK_META_DEC_FLOW_RESULT_TYPE CHECK \\(DATA_TYPE IN \\(([^)]*)\\)\\)").matcher(ddl);
        assertThat(m.find()).isTrue();
        List<String> inDdl = new ArrayList<>();
        for (String v : m.group(1).split(",")) {
            inDdl.add(v.trim().replace("'", ""));
        }
        assertThat(inDdl).containsExactlyElementsOf(DecisionFlowResult.JAVA_TYPES.keySet());
    }
}
