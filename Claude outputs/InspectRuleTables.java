import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.*;

/**
 * Read-only dump of the rule-engine tables (SELECT only, nothing is changed).
 * Run with run_inspect.bat; output goes to rule_tables_output.txt next to this file.
 */
public class InspectRuleTables {

    public static void main(String[] args) throws Exception {
        String url = env("DB_URL", "jdbc:oracle:thin:@//192.168.20.77:1521/microcubepdb");
        String user = env("DB_USERNAME", "sentinel");
        String pass = env("DB_PASSWORD", "sentinel");
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);

        try (Connection c = DriverManager.getConnection(url, user, pass)) {
            c.setReadOnly(true);
            dump(out, c, "META_RULE_FLOW", "SELECT * FROM META_RULE_FLOW ORDER BY ID");
            dump(out, c, "DEFN_RULE_GROUP", "SELECT * FROM DEFN_RULE_GROUP ORDER BY NVL(FLOW_ID, 0), ORDER_NO");
            dump(out, c, "META_RULE_FIELD_CATALOG", "SELECT * FROM META_RULE_FIELD_CATALOG ORDER BY NVL(FLOW_ID, 0), ID");
            dump(out, c, "DEFN_RULE_DEFINITION", "SELECT * FROM DEFN_RULE_DEFINITION ORDER BY GROUP_ID, ID");
            dump(out, c, "META_RULE_FLOW_LOOKUP exists?",
                    "SELECT TABLE_NAME FROM USER_TABLES WHERE TABLE_NAME = 'META_RULE_FLOW_LOOKUP'");
            dump(out, c, "COLUMNS",
                    "SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, DATA_LENGTH, NULLABLE FROM USER_TAB_COLUMNS "
                  + "WHERE TABLE_NAME IN ('META_RULE_FLOW','DEFN_RULE_GROUP','DEFN_RULE_DEFINITION','META_RULE_FIELD_CATALOG','META_RULE_FLOW_LOOKUP') "
                  + "ORDER BY TABLE_NAME, COLUMN_ID");
            dump(out, c, "CONSTRAINTS",
                    "SELECT TABLE_NAME, CONSTRAINT_NAME, CONSTRAINT_TYPE, SEARCH_CONDITION_VC FROM USER_CONSTRAINTS "
                  + "WHERE TABLE_NAME IN ('META_RULE_FLOW','DEFN_RULE_GROUP','DEFN_RULE_DEFINITION','META_RULE_FIELD_CATALOG','META_RULE_FLOW_LOOKUP') "
                  + "AND CONSTRAINT_NAME NOT LIKE 'SYS_%' ORDER BY TABLE_NAME, CONSTRAINT_NAME");
            dump(out, c, "SEQUENCES",
                    "SELECT SEQUENCE_NAME, LAST_NUMBER FROM USER_SEQUENCES WHERE SEQUENCE_NAME LIKE 'RULE_%' ORDER BY 1");
        }
        out.println("\n===== DONE =====");
    }

    /** Prints every row as "COLUMN: value" lines, so long CLOBs (SOURCE_JSON, DRL_TEXT) stay readable. */
    private static void dump(PrintStream out, Connection c, String title, String sql) {
        out.println("\n===== " + title + " =====");
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            ResultSetMetaData md = rs.getMetaData();
            int rows = 0;
            while (rs.next()) {
                rows++;
                out.println("--- row " + rows);
                for (int i = 1; i <= md.getColumnCount(); i++) {
                    out.println("  " + md.getColumnName(i) + ": " + rs.getString(i));
                }
            }
            out.println("(" + rows + " rows)");
        } catch (SQLException e) {
            out.println("ERROR: " + e.getMessage());
        }
    }

    private static String env(String name, String def) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? def : v;
    }
}
