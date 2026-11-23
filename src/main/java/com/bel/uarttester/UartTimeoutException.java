package com.bel.uarttester;

import java.io.IOException;
import java.util.Arrays;

/**
 * Exception thrown when a UART read operation exceeds its allowed per-byte or overall timeout.
 * Preserves the awaited byte index, expected and received counts, timeout configuration,
 * and any partial bytes collected before the timeout occurred.
 */
public class UartTimeoutException extends IOException {
    private final int awaitedIndex;
    private final int expectedBytes;
    private final int receivedCount;
    private final int byteTimeoutMs;
    private final int overallTimeoutMs;
    private final byte[] partialBytes;

    public UartTimeoutException(String message, int awaitedIndex, int expectedBytes, int receivedCount,
                                int byteTimeoutMs, int overallTimeoutMs, byte[] partialBytes) {
        super(message);
        this.awaitedIndex = awaitedIndex;
        this.expectedBytes = expectedBytes;
        this.receivedCount = receivedCount;
        this.byteTimeoutMs = byteTimeoutMs;
        this.overallTimeoutMs = overallTimeoutMs;
        this.partialBytes = partialBytes != null ? partialBytes.clone() : new byte[0];
    }

    public int getAwaitedIndex() {
        return awaitedIndex;
    }

    public int getExpectedBytes() {
        return expectedBytes;
    }

    public int getReceivedCount() {
        return receivedCount;
    }

    public int getByteTimeoutMs() {
        return byteTimeoutMs;
    }

    public int getOverallTimeoutMs() {
        return overallTimeoutMs;
    }

    public byte[] getPartialBytes() {
        return partialBytes != null ? partialBytes.clone() : new byte[0];
    }

    public String getPartialHex() {
        return Template.toHex(partialBytes);
    }
}
