package com.bel.uarttester;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainSqlTest {
    @TempDir
    Path tempDir;

    @Test
    void validatesReadOnlyQueriesCorrectly() {
        assertEquals("SELECT * FROM results", Main.validateReadOnlyQuery("SELECT * FROM results"));
        assertEquals("SELECT * FROM results", Main.validateReadOnlyQuery("SELECT * FROM results;"));
        assertEquals("PRAGMA table_info(results)", Main.validateReadOnlyQuery("PRAGMA table_info(results)"));
        assertEquals("EXPLAIN SELECT 1", Main.validateReadOnlyQuery("EXPLAIN SELECT 1"));
    }

    @Test
    void rejectsDisallowedWriteAndDdlStatements() {
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("INSERT INTO results VALUES(1)"));
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("UPDATE results SET verdict='PASS'"));
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("DELETE FROM results"));
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("DROP TABLE results"));
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("ALTER TABLE results ADD COLUMN evil TEXT"));
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("CREATE TABLE evil(id INT)"));
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("ATTACH DATABASE 'foo' AS bar"));
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("DETACH DATABASE bar"));
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("VACUUM"));
    }

    @Test
    void rejectsMultiStatementQueries() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> Main.validateReadOnlyQuery("SELECT * FROM results; DROP TABLE results;"));
        assertTrue(ex.getMessage().contains("Multi-statement"));
    }

    @Test
    void rejectsEmptyQuery() {
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery("   "));
        assertThrows(IllegalArgumentException.class, () -> Main.validateReadOnlyQuery(null));
    }

    @Test
    void executesSelectQueryAndRendersTable() throws Exception {
        Path db = tempDir.resolve("test-sql.db");
        try (ResultStore store = new ResultStore(db.toString())) {
            store.save("my-template", 1, "TC-01", new byte[]{0x01, 0x02}, new byte[]{0x10, 0x20}, "10 20", 0.5, true, "");
            store.save("my-template", 2, "TC-02", new byte[]{0x03, 0x04}, new byte[]{0x30, 0x40}, "30 40", 0.6, true, "");
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream orig = System.out;
        try {
            System.setOut(new PrintStream(out));
            Main.executeReadOnlySql("SELECT id, template, array_no, test_case_id, verdict FROM results ORDER BY id ASC", db.toString());
        } finally {
            System.setOut(orig);
        }

        String output = out.toString();
        assertTrue(output.contains("id"));
        assertTrue(output.contains("template"));
        assertTrue(output.contains("array_no"));
        assertTrue(output.contains("test_case_id"));
        assertTrue(output.contains("TC-01"));
        assertTrue(output.contains("TC-02"));
        assertTrue(output.contains("(2 rows)"));
    }

    @Test
    void rejectsNonExistentDatabase() {
        Path db = tempDir.resolve("does-not-exist.db");
        assertThrows(IllegalArgumentException.class,
                () -> Main.executeReadOnlySql("SELECT 1", db.toString()));
    }
}
