package com.bel.uarttester;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Locale;

/**
 * Executes a UART test template by chunking byte arrays, applying framing and checksums,
 * transmitting via UartPort and UartByteReceiver, measuring round-trip latency,
 * and verifying responses against rules or custom verifiers.
 */
public class TestRunner {
    private final UartPort port;
    private final Verifier verifier;
    private final TestLog log;
    private final ResultStore store;

    public TestRunner(UartPort port, Verifier verifier, TestLog log, ResultStore store) {
        this.port = port;
        this.verifier = verifier;
        this.log = log;
        this.store = store;
    }

    public boolean run(Template t) {
        FrameBuffer buffer = new FrameBuffer(t.arraySize);
        FrameCodec codec = t.codec();
        UartByteReceiver receiver = new UartByteReceiver();
        int totalArrays = t.send.length / t.arraySize;
        int readWireSize = codec.wireSize(t.arraySize);
        int arrayNo = 1;
        boolean allPassed = true;

        log.log("TESTER", "INFO", null, "Starting test: " + t.name + " (" + totalArrays + " array" + (totalArrays > 1 ? "s" : "") + ")");

        for (byte b : t.send) {
            if (buffer.add(b)) {
                String tcId = String.format("TC-%02d", arrayNo);
                byte[] arrayToSend = buffer.take();
                byte[] wireToSend = codec.encode(arrayToSend);
                int offset = (arrayNo - 1) * t.arraySize;
                byte[] expectedSlice = Arrays.copyOfRange(t.expect, offset, offset + t.arraySize);
                String expectedHex = Template.toExpectHex(t.expectPattern, offset, t.arraySize);

                log.log("TESTER", "SEND", wireToSend, "Array " + arrayNo + "/" + totalArrays + " (" + tcId + ")");

                long startNano = System.nanoTime();
                port.write(wireToSend);
                byte[] rawReply = null;
                String failReason = null;
                try {
                    rawReply = receiver.receive(port, readWireSize, t.byteTimeoutMs, t.timeoutMs);
                } catch (UartTimeoutException e) {
                    rawReply = e.getPartialBytes();
                    if (rawReply == null || rawReply.length == 0) {
                        rawReply = new byte[0];
                        failReason = "timeout: no reply within " + t.timeoutMs + " ms";
                    } else {
                        failReason = "short reply: " + rawReply.length + " of " + readWireSize + " bytes";
                    }
                } catch (Exception e) {
                    rawReply = new byte[0];
                    failReason = "I/O error: " + e.getMessage();
                    log.log("TESTER", "ERROR", null, "I/O error on Array " + arrayNo + "/" + totalArrays + " (" + tcId + "): " + e.getMessage());
                    throw new RuntimeException("UART I/O failure on array " + arrayNo + " (" + tcId + "): " + e.getMessage(), e);
                }
                long endNano = System.nanoTime();
                double latencyMs = (endNano - startNano) / 1_000_000.0;

                log.log("TESTER", "RECEIVE", rawReply, "Array " + arrayNo + "/" + totalArrays + " (" + tcId + ")");

                byte[] receivedPayload = null;
                if (failReason == null) {
                    if (rawReply.length != readWireSize) {
                        failReason = "short reply: " + rawReply.length + " of " + readWireSize + " bytes";
                    } else {
                        try {
                            receivedPayload = codec.decode(rawReply);
                        } catch (FrameCodec.FrameException e) {
                            failReason = "bad frame: " + e.getMessage();
                        }
                    }
                }

                boolean pass = false;
                if (failReason == null && receivedPayload != null && receivedPayload.length == t.arraySize) {
                    try {
                        if (verifier instanceof ExactMatchVerifier emv) {
                            pass = emv.verifyPattern(receivedPayload, t.expectPattern, offset, t.arraySize);
                        } else {
                            pass = verifier.verify(arrayToSend, receivedPayload, expectedSlice);
                        }
                        if (!pass) failReason = diffDetail(receivedPayload, t.expectPattern, offset, t.arraySize);
                    } catch (RuntimeException e) {
                        log.log("TESTER", "ERROR", null, "Custom verifier exception on Array " + arrayNo + "/" + totalArrays + " (" + tcId + "): " + e.getMessage());
                        allPassed = false;
                        throw new RuntimeException("Custom verifier failed on array " + arrayNo + " (" + tcId + "): " + e.getMessage(), e);
                    }
                }
                if (!pass) allPassed = false;

                String lat = String.format(Locale.US, "%.2f", latencyMs);
                String failString = "FAIL - " + failReason;
                String verdict = pass ? "PASS (" + lat + " ms)" : failString + " (" + lat + " ms)";
                String detail = pass ? "" : failString;
                byte[] logBytes = receivedPayload != null ? receivedPayload : rawReply;
                log.log("TESTER", "RESULT", logBytes, "Array " + arrayNo + "/" + totalArrays + " (" + tcId + "): " + verdict);

                if (store != null) {
                    try {
                        store.save(t.name, arrayNo, tcId, arrayToSend, logBytes, expectedHex, latencyMs, pass, detail);
                    } catch (Exception e) {
                        log.log("TESTER", "ERROR", null, "Failed to persist array " + arrayNo + " (" + tcId + ") result: " + e.getMessage());
                        allPassed = false;
                        throw new RuntimeException("SQLite persistence failure on array " + arrayNo + " (" + tcId + "): " + e.getMessage(), e);
                    }
                }
                arrayNo++;
            }
        }
        log.log("TESTER", "RESULT", null, allPassed ? "ALL ARRAYS PASSED" : "TEST FAILED");
        return allPassed;
    }

    static String diffDetail(byte[] received, int[] expectPattern, int offset, int len) {
        int diffCount = 0, firstIdx = -1;
        StringBuilder positions = new StringBuilder();
        for (int i = 0; i < len; i++) {
            if (expectPattern[offset + i] < 0) continue; // skip ?? wildcard
            if ((received[i] & 0xFF) != expectPattern[offset + i]) {
                if (firstIdx < 0) firstIdx = i;
                if (diffCount < 5) {
                    if (diffCount > 0) positions.append(", ");
                    positions.append(String.format("byte %d: expected %02X, got %02X",
                            i, expectPattern[offset + i], received[i] & 0xFF));
                }
                diffCount++;
            }
        }
        if (diffCount == 0) return "content mismatch";
        String msg = diffCount + " of " + len + " bytes differ; first at " + positions;
        if (diffCount > 5) msg += " ...";
        return msg;
    }

    public static Verifier verifierFor(String name) {
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Verifier name cannot be empty");
        String clean = name.trim();
        if ("NIBBLE_SWAP".equalsIgnoreCase(clean)) return new NibbleSwapVerifier();
        if ("EXACT_MATCH".equalsIgnoreCase(clean)) return new ExactMatchVerifier();
        try {
            Class<?> clazz = Class.forName(clean);
            if (!Verifier.class.isAssignableFrom(clazz)) {
                throw new IllegalArgumentException("Class " + clean + " does not implement Verifier");
            }
            if (Modifier.isAbstract(clazz.getModifiers())) {
                throw new IllegalArgumentException("Verifier class " + clean + " is abstract and cannot be instantiated");
            }
            return (Verifier) clazz.getDeclaredConstructor().newInstance();
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("Unknown verifier: " + clean, e);
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException("Verifier class " + clean + " must have a public no-arg constructor", e);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Cannot instantiate verifier " + clean + ": " + e.getMessage(), e);
        }
    }
}
