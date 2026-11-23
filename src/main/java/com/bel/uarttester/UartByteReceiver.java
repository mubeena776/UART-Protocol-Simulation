package com.bel.uarttester;

import java.io.IOException;
import java.util.Arrays;

/**
 * Dedicated UART byte receiver that reads byte-by-byte from a {@link UartPort},
 * enforcing both a configurable per-byte timeout and an overall response deadline.
 * Throws a detailed {@link UartTimeoutException} if either timeout is exceeded,
 * preserving any partial bytes already received.
 */
public class UartByteReceiver {

    /**
     * Reads the exact number of expected bytes from the port within the given timeouts.
     *
     * @param port             the UART port abstraction
     * @param expectedBytes    total number of wire bytes awaited
     * @param byteTimeoutMs    maximum allowed delay between successive bytes (or <= 0 to use overallTimeout)
     * @param overallTimeoutMs maximum total time allowed for the complete response
     * @return the complete byte array of length expectedBytes
     * @throws UartTimeoutException if per-byte or overall deadline expires
     * @throws IOException          if an I/O error or thread interruption occurs
     */
    public byte[] receive(UartPort port, int expectedBytes, int byteTimeoutMs, int overallTimeoutMs)
            throws UartTimeoutException, IOException {
        if (expectedBytes <= 0) {
            return new byte[0];
        }
        if (port == null) {
            throw new IllegalArgumentException("UartPort cannot be null");
        }

        byte[] buffer = new byte[expectedBytes];
        int count = 0;
        long overallDeadline = overallTimeoutMs > 0 ? (System.currentTimeMillis() + overallTimeoutMs) : Long.MAX_VALUE;

        while (count < expectedBytes) {
            if (Thread.currentThread().isInterrupted()) {
                throw new IOException("UART byte receive interrupted while waiting for byte " + (count + 1) + "/" + expectedBytes);
            }

            long now = System.currentTimeMillis();
            long remainingOverall = overallDeadline - now;
            if (remainingOverall <= 0) {
                byte[] partial = Arrays.copyOf(buffer, count);
                throw new UartTimeoutException(
                        String.format("Overall timeout of %d ms exceeded while awaiting byte %d/%d (received %d bytes: %s)",
                                overallTimeoutMs, count + 1, expectedBytes, count, Template.toHex(partial)),
                        count + 1, expectedBytes, count, byteTimeoutMs, overallTimeoutMs, partial);
            }

            // Calculate max wait time for this single byte
            int effectiveByteTimeout = byteTimeoutMs > 0 ? (int) Math.min((long) byteTimeoutMs, remainingOverall) : (int) remainingOverall;
            if (effectiveByteTimeout <= 0) {
                effectiveByteTimeout = 1;
            }

            byte[] single = port.read(1, effectiveByteTimeout);
            if (single == null || single.length == 0) {
                long afterRead = System.currentTimeMillis();
                byte[] partial = Arrays.copyOf(buffer, count);
                if (afterRead >= overallDeadline) {
                    throw new UartTimeoutException(
                            String.format("Overall timeout of %d ms exceeded while awaiting byte %d/%d (received %d bytes: %s)",
                                    overallTimeoutMs, count + 1, expectedBytes, count, Template.toHex(partial)),
                            count + 1, expectedBytes, count, byteTimeoutMs, overallTimeoutMs, partial);
                } else {
                    throw new UartTimeoutException(
                            String.format("Byte timeout of %d ms exceeded awaiting byte %d/%d (received %d bytes: %s)",
                                    byteTimeoutMs, count + 1, expectedBytes, count, Template.toHex(partial)),
                            count + 1, expectedBytes, count, byteTimeoutMs, overallTimeoutMs, partial);
                }
            }

            buffer[count++] = single[0];
        }

        return buffer;
    }
}
