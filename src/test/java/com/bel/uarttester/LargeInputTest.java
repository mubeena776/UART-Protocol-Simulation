package com.bel.uarttester;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LargeInputTest {
    @TempDir
    Path tempDir;

    @Test
    void handles1024BytePayload() throws Exception {
        byte[] raw = new byte[1024];
        byte[] exp = new byte[1024];
        for (int i = 0; i < 1024; i++) {
            raw[i] = (byte) (i & 0x7F);
            exp[i] = NibbleSwapVerifier.swap(raw[i]);
        }
        Properties p = new Properties();
        p.setProperty("name", "large-1024");
        p.setProperty("port", "COM5");
        p.setProperty("baud", "9600");
        p.setProperty("dataBits", "8");
        p.setProperty("parity", "none");
        p.setProperty("stopBits", "1");
        p.setProperty("arraySize", "1024");
        p.setProperty("send", Template.toHex(raw));
        p.setProperty("expect", Template.toHex(exp));
        p.setProperty("verify", "NIBBLE_SWAP");
        p.setProperty("device", "NIBBLE_SWAP");
        p.setProperty("timeoutMs", "2000");

        Path tpl = tempDir.resolve("large-1024.properties");
        p.store(Files.newOutputStream(tpl), null);

        Template t = Template.load(tpl.toString());
        assertTrue(Main.run(t, true, tempDir.toString()));

        Path db = tempDir.resolve("data").resolve("results.db");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT sent, received, expected FROM results WHERE template='large-1024'")) {
            assertTrue(rs.next());
            assertEquals(1024 * 3 - 1, rs.getString("sent").length());
            assertEquals(1024 * 3 - 1, rs.getString("received").length());
            assertEquals(1024 * 3 - 1, rs.getString("expected").length());
        }
    }

    @Test
    void rejects300ByteArraySizeWith1ByteFrameLength() {
        Properties p = new Properties();
        p.setProperty("port", "COM5");
        p.setProperty("baud", "9600");
        p.setProperty("dataBits", "8");
        p.setProperty("parity", "none");
        p.setProperty("stopBits", "1");
        p.setProperty("arraySize", "300");
        p.setProperty("frameLength", "true");
        byte[] dummy = new byte[300];
        p.setProperty("send", Template.toHex(dummy));
        p.setProperty("expect", Template.toHex(dummy));
        p.setProperty("verify", "EXACT_MATCH");
        p.setProperty("timeoutMs", "1000");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> new Template(p));
        assertTrue(ex.getMessage().contains("arraySize"));
        assertTrue(ex.getMessage().contains("cannot exceed 255"));
    }

    @Test
    void handles1MBAcross10Arrays() throws Exception {
        // 10 arrays * 100,000 bytes = 1,000,000 bytes
        int arraySize = 100_000;
        int totalArrays = 10;
        byte[] sendData = new byte[arraySize * totalArrays];
        byte[] expData = new byte[arraySize * totalArrays];
        for (int i = 0; i < sendData.length; i++) {
            sendData[i] = (byte) (i & 0xFF);
            expData[i] = (byte) (i & 0xFF);
        }

        Properties p = new Properties();
        p.setProperty("name", "1mb-test");
        p.setProperty("port", "COM5");
        p.setProperty("baud", "115200");
        p.setProperty("dataBits", "8");
        p.setProperty("parity", "none");
        p.setProperty("stopBits", "1");
        p.setProperty("arraySize", String.valueOf(arraySize));
        p.setProperty("send", Template.toHex(sendData));
        p.setProperty("expect", Template.toHex(expData));
        p.setProperty("verify", "EXACT_MATCH");
        p.setProperty("device", "ECHO");
        p.setProperty("timeoutMs", "5000");

        Path tpl = tempDir.resolve("1mb-test.properties");
        p.store(Files.newOutputStream(tpl), null);

        Template t = Template.load(tpl.toString());
        assertTrue(Main.run(t, true, tempDir.toString()));

        Path db = tempDir.resolve("data").resolve("results.db");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT count(*) as cnt FROM results WHERE template='1mb-test'")) {
            assertTrue(rs.next());
            assertEquals(10, rs.getInt("cnt"));
        }
    }

    @Test
    void stressTestResultStoreBatchCommit20000Arrays() throws Exception {
        Path db = tempDir.resolve("stress.db");
        try (ResultStore store = new ResultStore(db.toString())) {
            byte[] sent = new byte[]{0x01, 0x02};
            byte[] rec = new byte[]{0x10, 0x20};
            for (int i = 1; i <= 20000; i++) {
                store.save("stress", i, String.format("TC-%02d", i), sent, rec, "10 20", 0.01, true, "");
            }
        }

        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT count(*) as cnt FROM results")) {
            assertTrue(rs.next());
            assertEquals(20000, rs.getInt("cnt"));
        }
    }
}
