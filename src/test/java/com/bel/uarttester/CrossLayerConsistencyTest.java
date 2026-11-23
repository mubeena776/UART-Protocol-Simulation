package com.bel.uarttester;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CrossLayerConsistencyTest {
    @TempDir
    Path tempDir;

    @Test
    void multiArrayExchangeMatchesAcrossLogsDatabaseAndCsv() throws Exception {
        // Run a 3-array template
        Properties p = new Properties();
        p.setProperty("name", "cross-check");
        p.setProperty("port", "COM5");
        p.setProperty("baud", "9600");
        p.setProperty("dataBits", "8");
        p.setProperty("parity", "none");
        p.setProperty("stopBits", "1");
        p.setProperty("arraySize", "4");
        // 3 arrays of 4 bytes:
        p.setProperty("send", "01 02 03 04 05 06 07 08 09 0A 0B 0C");
        p.setProperty("expect", "10 20 30 40 50 60 70 80 90 A0 B0 C0");
        p.setProperty("verify", "NIBBLE_SWAP");
        p.setProperty("device", "NIBBLE_SWAP");
        p.setProperty("timeoutMs", "1000");

        Path tplFile = tempDir.resolve("cross-check.properties");
        p.store(Files.newOutputStream(tplFile), null);

        Template tpl = Template.load(tplFile.toString());
        boolean success = Main.run(tpl, true, tempDir.toString());
        assertTrue(success, "Template run should succeed");

        Path runLog = Path.of(TestLog.runLogPath(tempDir.toString()));
        assertTrue(Files.exists(runLog), "Run log must exist");
        List<String> logLines = Files.readAllLines(runLog);

        // Verify TC-01, TC-02, TC-03 in log
        assertTrue(logLines.stream().anyMatch(l -> l.contains("SEND") && l.contains("Array 1/3 (TC-01)")));
        assertTrue(logLines.stream().anyMatch(l -> l.contains("RECEIVE") && l.contains("Array 1/3 (TC-01)")));
        assertTrue(logLines.stream().anyMatch(l -> l.contains("RESULT") && l.contains("Array 1/3 (TC-01): PASS")));

        assertTrue(logLines.stream().anyMatch(l -> l.contains("SEND") && l.contains("Array 2/3 (TC-02)")));
        assertTrue(logLines.stream().anyMatch(l -> l.contains("RECEIVE") && l.contains("Array 2/3 (TC-02)")));
        assertTrue(logLines.stream().anyMatch(l -> l.contains("RESULT") && l.contains("Array 2/3 (TC-02): PASS")));

        assertTrue(logLines.stream().anyMatch(l -> l.contains("SEND") && l.contains("Array 3/3 (TC-03)")));
        assertTrue(logLines.stream().anyMatch(l -> l.contains("RECEIVE") && l.contains("Array 3/3 (TC-03)")));
        assertTrue(logLines.stream().anyMatch(l -> l.contains("RESULT") && l.contains("Array 3/3 (TC-03): PASS")));

        // Verify SQLite rows
        Path dbPath = tempDir.resolve("data").resolve("results.db");
        assertTrue(Files.exists(dbPath), "SQLite database must exist");

        String runId;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT run_id, array_no, test_case_id, sent, received, expected, verdict FROM results ORDER BY id ASC")) {

            // Array 1
            assertTrue(rs.next());
            runId = rs.getString("run_id");
            assertEquals(1, rs.getInt("array_no"));
            assertEquals("TC-01", rs.getString("test_case_id"));
            assertEquals("01 02 03 04", rs.getString("sent"));
            assertEquals("10 20 30 40", rs.getString("received"));
            assertEquals("10 20 30 40", rs.getString("expected"));
            assertEquals("PASS", rs.getString("verdict"));

            // Array 2
            assertTrue(rs.next());
            assertEquals(runId, rs.getString("run_id"));
            assertEquals(2, rs.getInt("array_no"));
            assertEquals("TC-02", rs.getString("test_case_id"));
            assertEquals("05 06 07 08", rs.getString("sent"));
            assertEquals("50 60 70 80", rs.getString("received"));
            assertEquals("50 60 70 80", rs.getString("expected"));
            assertEquals("PASS", rs.getString("verdict"));

            // Array 3
            assertTrue(rs.next());
            assertEquals(runId, rs.getString("run_id"));
            assertEquals(3, rs.getInt("array_no"));
            assertEquals("TC-03", rs.getString("test_case_id"));
            assertEquals("09 0A 0B 0C", rs.getString("sent"));
            assertEquals("90 A0 B0 C0", rs.getString("received"));
            assertEquals("90 A0 B0 C0", rs.getString("expected"));
            assertEquals("PASS", rs.getString("verdict"));
        }

        // Export to CSV and verify cross-layer match
        Path csvPath = tempDir.resolve("out.csv");
        int exported = ResultStore.exportCsv(dbPath, csvPath);
        assertEquals(3, exported);

        List<String> csvLines = Files.readAllLines(csvPath);
        assertEquals(4, csvLines.size()); // Header + 3 rows
        assertEquals("id,run_id,timestamp,template,array_no,test_case_id,sent,received,expected,latency_ms,verdict,detail", csvLines.get(0));

        // Row 1
        assertTrue(csvLines.get(1).contains("," + runId + ","));
        assertTrue(csvLines.get(1).contains(",1,TC-01,01 02 03 04,10 20 30 40,10 20 30 40,"));
        assertTrue(csvLines.get(1).contains(",PASS,"));

        // Row 2
        assertTrue(csvLines.get(2).contains("," + runId + ","));
        assertTrue(csvLines.get(2).contains(",2,TC-02,05 06 07 08,50 60 70 80,50 60 70 80,"));
        assertTrue(csvLines.get(2).contains(",PASS,"));

        // Row 3
        assertTrue(csvLines.get(3).contains("," + runId + ","));
        assertTrue(csvLines.get(3).contains(",3,TC-03,09 0A 0B 0C,90 A0 B0 C0,90 A0 B0 C0,"));
        assertTrue(csvLines.get(3).contains(",PASS,"));
    }
}
