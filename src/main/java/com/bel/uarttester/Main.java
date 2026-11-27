package com.bel.uarttester;

import com.fazecast.jSerialComm.SerialPort;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * CLI entry point for UART tests, batch runs, port listing, result viewing,
 * CSV export, and read-only SQL querying.
 */
public class Main {
    private static final Pattern DISALLOWED_SQL = Pattern.compile(
            "\\b(INSERT|UPDATE|DELETE|DROP|ALTER|CREATE|REPLACE|TRUNCATE|ATTACH|DETACH|VACUUM|REINDEX)\\b",
            Pattern.CASE_INSENSITIVE);

    public static void main(String[] args) {
        String outDir = System.getProperty("uarttester.out", ".");
        if (args.length < 1) {
            usage();
        }

        if ("ports".equalsIgnoreCase(args[0])) {
            SerialPort[] ports = SerialPort.getCommPorts();
            if (ports.length == 0)
                System.out.println("No serial ports detected.");
            else
                for (SerialPort p : ports)
                    System.out.println(p.getSystemPortName() + " - " + p.getDescriptivePortName());
            System.exit(0);
        }

        if ("export".equalsIgnoreCase(args[0])) {
            if (args.length < 2 || args.length > 3)
                usage();
            Path csv = Paths.get(args[1]);
            Path db = Paths.get(args.length == 3 ? args[2] : Paths.get(outDir, "data", "results.db").toString());
            try {
                int n = ResultStore.exportCsv(db, csv);
                System.out.println("Exported " + n + " rows to " + csv);
                System.exit(0);
            } catch (Exception e) {
                System.err.println("Export error: " + e.getMessage());
                System.exit(2);
            }
        }

        if ("results".equalsIgnoreCase(args[0])) {
            if (args.length > 2)
                usage();
            String db = args.length >= 2 ? args[1] : Paths.get(outDir, "data", "results.db").toString();
            try {
                ResultStore.printLastResults(db, 20);
                System.exit(0);
            } catch (Exception e) {
                System.err.println("Error reading results: " + e.getMessage());
                System.exit(2);
            }
        }

        if ("sql".equalsIgnoreCase(args[0])) {
            handleSql(args, outDir);
            System.exit(0);
        }

        if (args.length > 2) {
            usage();
        }

        boolean loopback = args.length >= 2 && "loopback".equalsIgnoreCase(args[1]);
        if (args.length == 2 && !loopback) {
            System.err.println("Unknown argument: " + args[1] + " (expected 'loopback')");
            System.exit(2);
        }

        Path target = Paths.get(args[0]);
        if (Files.isDirectory(target)) {
            try {
                System.exit(BatchRunner.run(target, loopback, outDir));
            } catch (Exception e) {
                System.err.println("Batch error: " + e.getMessage());
                System.exit(2);
            }
        }

        try {
            Template t = Template.load(args[0]);
            System.exit(run(t, loopback, outDir) ? 0 : 1);
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            try (TestLog errLog = new TestLog(TestLog.runLogPath(outDir))) {
                errLog.log("TESTER", "ERROR", null, e.getMessage());
            } catch (Exception ignored) {
            }
            System.exit(2);
        }
    }

    private static void handleSql(String[] args, String outDir) {
        if (args.length < 2) {
            System.err.println("Usage: Main sql \"<QUERY>\" [db-path] or Main sql \"<QUERY>\" --db <db-path>");
            System.exit(2);
        }

        String query = null;
        String dbPath = Paths.get(outDir, "data", "results.db").toString();

        if (args.length == 2) {
            query = args[1];
        } else if (args.length == 3) {
            if ("--db".equalsIgnoreCase(args[1])) {
                query = args[2];
            } else {
                query = args[1];
                dbPath = args[2];
            }
        } else if (args.length == 4) {
            if ("--db".equalsIgnoreCase(args[1])) {
                dbPath = args[2];
                query = args[3];
            } else if ("--db".equalsIgnoreCase(args[2])) {
                query = args[1];
                dbPath = args[3];
            } else {
                System.err.println("Usage: Main sql \"<QUERY>\" [--db <db-path>]");
                System.exit(2);
            }
        } else {
            System.err.println("Usage: Main sql \"<QUERY>\" [--db <db-path>]");
            System.exit(2);
        }

        try {
            executeReadOnlySql(query, dbPath);
        } catch (Exception e) {
            System.err.println("SQL execution error: " + e.getMessage());
            System.exit(2);
        }
    }

    public static void executeReadOnlySql(String rawQuery, String dbPath) throws SQLException {
        String cleanQuery = validateReadOnlyQuery(rawQuery);
        Path path = Paths.get(dbPath);
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("Database file does not exist: " + dbPath);
        }

        String sqliteUri = Paths.get(dbPath).toAbsolutePath().toUri().toString();
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + sqliteUri + "?mode=ro");
             Statement stmt = conn.createStatement()) {
            try (Statement guard = conn.createStatement()) { guard.execute("PRAGMA query_only=ON"); }
            stmt.setQueryTimeout(3);
            try (ResultSet rs = stmt.executeQuery(cleanQuery)) {

            ResultSetMetaData meta = rs.getMetaData();
            int colCount = meta.getColumnCount();
            List<String> headers = new ArrayList<>();
            List<Integer> colWidths = new ArrayList<>();

            for (int i = 1; i <= colCount; i++) {
                String label = meta.getColumnLabel(i);
                headers.add(label);
                colWidths.add(label.length());
            }

            List<List<String>> rows = new ArrayList<>();
            while (rs.next()) {
                List<String> row = new ArrayList<>();
                for (int i = 1; i <= colCount; i++) {
                    String val = rs.getString(i);
                    if (val == null) val = "NULL";
                    row.add(val);
                    if (val.length() > colWidths.get(i - 1)) {
                        colWidths.set(i - 1, val.length());
                    }
                }
                rows.add(row);
            }

            // Print table header
            StringBuilder headerLine = new StringBuilder();
            StringBuilder sepLine = new StringBuilder();
            for (int i = 0; i < colCount; i++) {
                if (i > 0) {
                    headerLine.append(" | ");
                    sepLine.append("-+-");
                }
                headerLine.append(String.format("%-" + colWidths.get(i) + "s", headers.get(i)));
                sepLine.append("-".repeat(colWidths.get(i)));
            }
            System.out.println(headerLine);
            System.out.println(sepLine);

            // Print rows
            for (List<String> row : rows) {
                StringBuilder rowLine = new StringBuilder();
                for (int i = 0; i < colCount; i++) {
                    if (i > 0) rowLine.append(" | ");
                    rowLine.append(String.format("%-" + colWidths.get(i) + "s", row.get(i)));
                }
                System.out.println(rowLine);
            }
            System.out.println("(" + rows.size() + (rows.size() == 1 ? " row)" : " rows)"));
            }
        }
    }

    public static String validateReadOnlyQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.trim().isEmpty()) {
            throw new IllegalArgumentException("SQL query cannot be empty");
        }
        String q = rawQuery.trim();
        if (q.contains("--") || q.contains("/*") || q.contains("*/")) {
            throw new IllegalArgumentException("SQL comments are not permitted in read-only mode");
        }
        int semiIdx = q.indexOf(';');
        if (semiIdx >= 0) {
            if (!q.substring(semiIdx + 1).trim().isEmpty()) {
                throw new IllegalArgumentException("Multi-statement queries are strictly disallowed");
            }
            q = q.substring(0, semiIdx).trim();
        }
        String upper = q.toUpperCase(java.util.Locale.ROOT);
        if (upper.startsWith("SELECT ")) {
            // SELECT is executed on a SQLite read-only connection with query_only enabled.
            return q;
        }
        if (upper.matches("PRAGMA\\s+(TABLE_INFO|TABLE_XINFO|INDEX_LIST|INDEX_INFO|INDEX_XINFO|FOREIGN_KEY_LIST|DATABASE_LIST|COMPILE_OPTIONS|USER_VERSION)(\\s*\\([^;]*\\))?")) {
            return q;
        }
        if (upper.matches("EXPLAIN\\s+(QUERY\\s+PLAN\\s+)?SELECT\\s+.*")) {
            return q;
        }
        throw new IllegalArgumentException("Only SELECT, safe introspection PRAGMAs, and EXPLAIN SELECT are permitted");
    }

    private static void usage() {
        System.err.println("Usage: Main <template|dir> [loopback] | ports | results [db] | export <file.csv> [db] | sql \"<QUERY>\" [--db <db>]");
        System.exit(2);
    }

    public static boolean run(Template template, boolean loopback) throws Exception {
        return run(template, loopback, System.getProperty("uarttester.out", "."));
    }

    public static boolean run(Template t, boolean loopback, String baseDir) throws Exception {
        String logPath = TestLog.runLogPath(baseDir);
        String devLogPath = TestLog.deviceLogPath(baseDir);
        String dbPath = Paths.get(baseDir, "data", "results.db").toString();

        try (TestLog log = new TestLog(logPath); ResultStore store = new ResultStore(dbPath)) {
            log.start(t.name);
            log.log("TESTER", "INFO", null, "Template loaded: " + t.name + " from " + t.source);
            if ((t.baudTiming || !loopback) && t.timeoutMs < t.roundTripWireTimeMs()) {
                log.log("TESTER", "WARN", null, String.format(java.util.Locale.US,
                        "timeoutMs (%d ms) is shorter than round-trip wire time (%.2f ms)", t.timeoutMs,
                        t.roundTripWireTimeMs()));
            }
            DeviceSimulator sim = null;
            Thread simThread = null;
            TestLog deviceLog = null;
            UartPort testPort;
            UartPort simPort = null;

            if (loopback) {
                deviceLog = new TestLog(devLogPath);
                LoopbackUartPort[] pair = LoopbackUartPort.pair();
                testPort = pair[0];
                simPort = pair[1];
                if (t.baudTiming) {
                    pair[0].setBaudRate(t.baud, t.dataBits, t.parity, t.stopBits);
                    pair[1].setBaudRate(t.baud, t.dataBits, t.parity, t.stopBits);
                }
                sim = new DeviceSimulator(simPort, t, deviceLog);
                simThread = new Thread(sim, "device-simulator");
                simThread.start();
                log.log("TESTER", "INFO", null, "Loopback simulator started (" + t.device + ")");
            } else {
                testPort = new SerialUartPort(t);
                log.log("TESTER", "INFO", null, "Serial port opened: " + t.port);
            }

            try {
                TestRunner runner = new TestRunner(testPort, TestRunner.verifierFor(t.verify), log, store);
                return runner.run(t);
            } finally {
                if (sim != null) {
                    sim.stop();
                    simPort.close();
                    simThread.join(1000);
                    log.log("TESTER", "INFO", null, "Simulator stopped");
                }
                testPort.close();
                log.log("TESTER", "INFO", null, "Port closed");
                if (deviceLog != null)
                    deviceLog.close();
            }
        }
    }
}
