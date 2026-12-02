import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs one of the SQL scripts in this folder against the Oracle DB from CMD (no SQL Developer needed).
 * Use through run_sql.bat:  run_sql.bat 04_upgrade_to_4_0_0.sql
 *
 * <p>Script format it understands (the format of the scripts here): a PL/SQL block starts with DECLARE or
 * BEGIN and ends with a line holding only "/"; any other statement ends with ";" at the end of a line.
 * Lines starting with "--" outside a statement are skipped. SELECT results are printed. The first error
 * stops the script; statements before it stay applied (each DDL commits in Oracle anyway).</p>
 */
public class RunSql {

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.out.println("usage: run_sql.bat <script.sql>");
            System.exit(2);
        }
        String url = env("DB_URL", "jdbc:oracle:thin:@//192.168.20.77:1521/microcubepdb");
        String user = env("DB_USERNAME", "sentinel");
        String pass = env("DB_PASSWORD", "sentinel");

        List<String> statements = split(Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8));
        System.out.println("Script " + args[0] + ": " + statements.size() + " statement(s) on " + url + " as " + user);

        try (Connection c = DriverManager.getConnection(url, user, pass)) {
            c.setAutoCommit(false);
            int n = 0;
            for (String sql : statements) {
                n++;
                String head = sql.replaceAll("\\s+", " ");
                System.out.println("\n[" + n + "] " + (head.length() > 110 ? head.substring(0, 110) + " ..." : head));
                try (Statement st = c.createStatement()) {
                    if (head.toUpperCase().startsWith("SELECT")) {
                        print(st.executeQuery(sql));
                    } else if (head.equalsIgnoreCase("COMMIT")) {
                        c.commit();
                        System.out.println("    committed");
                    } else {
                        int rows = st.executeUpdate(sql);
                        System.out.println("    ok" + (rows > 0 ? " (" + rows + " row(s))" : ""));
                    }
                } catch (SQLException e) {
                    c.rollback();
                    System.out.println("    ERROR: " + e.getMessage().trim());
                    System.out.println("\nSTOPPED at statement " + n + ". Uncommitted rows were rolled back.");
                    System.exit(1);
                }
            }
            c.commit();
        }
        System.out.println("\nDONE");
    }

    /** Splits a script into statements (see class comment). */
    static List<String> split(List<String> lines) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean block = false;
        for (String line : lines) {
            String t = line.trim();
            if (cur.length() == 0) {
                if (t.isEmpty() || t.startsWith("--")) {
                    continue;
                }
                String u = t.toUpperCase();
                block = u.startsWith("DECLARE") || u.startsWith("BEGIN");
            }
            if (block) {
                if (t.equals("/")) {
                    out.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(line).append('\n');
                }
            } else {
                cur.append(line).append('\n');
                if (t.endsWith(";")) {
                    String s = cur.toString().trim();
                    out.add(s.substring(0, s.length() - 1));
                    cur.setLength(0);
                }
            }
        }
        if (cur.toString().trim().length() > 0) {
            out.add(cur.toString().trim());
        }
        return out;
    }

    private static void print(ResultSet rs) throws SQLException {
        ResultSetMetaData md = rs.getMetaData();
        StringBuilder h = new StringBuilder("    ");
        for (int i = 1; i <= md.getColumnCount(); i++) {
            h.append(String.format("%-24s", md.getColumnLabel(i)));
        }
        System.out.println(h);
        while (rs.next()) {
            StringBuilder r = new StringBuilder("    ");
            for (int i = 1; i <= md.getColumnCount(); i++) {
                r.append(String.format("%-24s", rs.getString(i)));
            }
            System.out.println(r);
        }
    }

    private static String env(String name, String def) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? def : v;
    }
}
