package com.bel.uarttester;

import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Standardized single-line event logger outputting to console and log file.
 * Format: timestamp | SOURCE | EVENT | full hex bytes | detail
 * All transmitted and received payloads are logged completely without truncation.
 */
public class TestLog implements AutoCloseable {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private final Writer file;

    public static String runLogPath(String baseDir) {
        return Paths.get(baseDir, "logs", "run-" + LocalDate.now() + ".log").toString();
    }

    public static String deviceLogPath(String baseDir) {
        return Paths.get(baseDir, "logs", "device-" + LocalDate.now() + ".log").toString();
    }

    public TestLog(String path) throws IOException {
        if (Paths.get(path).getParent() != null) {
            Files.createDirectories(Paths.get(path).getParent());
        }
        this.file = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(path, true), StandardCharsets.UTF_8));
    }

    public void start(String templateName) {
        String line = "RUN START " + templateName;
        System.out.println(line);
        writeLine(line);
    }

    public void log(String source, String event, byte[] bytes, String detail) {
        String hex = Template.toHex(bytes);
        String line = String.format("%s | %-6s | %-7s | %s",
                LocalDateTime.now().format(TIME), source, event, hex);
        if (detail != null && !detail.trim().isEmpty()) {
            line = line + " | " + detail.trim();
        }
        System.out.println(line);
        writeLine(line);
    }

    public void log(String source, String event, String detail) {
        log(source, event, null, detail);
    }

    public void log(String event, byte[] bytes, String detail) {
        log("TESTER", event, bytes, detail);
    }

    private synchronized void writeLine(String line) {
        try {
            file.write(line);
            file.write(System.lineSeparator());
            file.flush();
        } catch (IOException e) {
            throw new RuntimeException("Failed to write to log file: " + e.getMessage(), e);
        }
    }

    @Override
    public void close() throws IOException {
        file.close();
    }
}
