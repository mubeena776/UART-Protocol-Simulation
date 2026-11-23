package com.bel.uarttester;

import java.util.Arrays;
import java.util.Objects;

/**
 * Abstract base class for UART protocol verifiers.
 * Provides a template method {@link #verify(byte[], byte[], byte[])} that enforces
 * basic input invariants and delegates payload evaluation to {@link #verifyPayload(byte[], byte[], byte[])}.
 * Also provides reusable helper methods for UART protocol developers.
 */
public abstract class BaseVerifier implements Verifier {

    @Override
    public final boolean verify(byte[] sent, byte[] received, byte[] expected) {
        if (sent == null || received == null || expected == null) {
            return false;
        }
        return verifyPayload(sent, received, expected);
    }

    /**
     * Subclasses implement this method to evaluate the exchange payload.
     * Guaranteed that sent, received, and expected are non-null.
     *
     * @param sent     the raw payload sent by the tester
     * @param received the raw payload received from the device
     * @param expected the expected payload slice
     * @return true if verification passes, false otherwise
     */
    protected abstract boolean verifyPayload(byte[] sent, byte[] received, byte[] expected);

    // ==========================================
    // Reusable helper methods for UART developers
    // ==========================================

    /**
     * Asserts that sent, received, and expected are all non-null.
     */
    protected void requireNonNull(byte[] sent, byte[] received, byte[] expected) {
        Objects.requireNonNull(sent, "sent payload must not be null");
        Objects.requireNonNull(received, "received payload must not be null");
        Objects.requireNonNull(expected, "expected payload must not be null");
    }

    /**
     * Asserts that two arrays have identical length.
     */
    protected void requireSameLength(byte[] a, byte[] b, String message) {
        if (a.length != b.length) {
            throw new IllegalArgumentException(message != null ? message
                    : String.format("Array length mismatch: %d != %d", a.length, b.length));
        }
    }

    /**
     * Asserts that the specified array has at least minLength bytes.
     */
    protected void requireMinLength(byte[] array, int minLength, String name) {
        if (array == null || array.length < minLength) {
            throw new IllegalArgumentException(String.format("%s must have at least %d bytes, got %d",
                    name, minLength, array != null ? array.length : 0));
        }
    }

    /**
     * Checks if the byte at the specified index equals the expected byte value.
     */
    protected boolean byteAtEquals(byte[] array, int index, byte expectedVal) {
        if (array == null || index < 0 || index >= array.length) {
            return false;
        }
        return array[index] == expectedVal;
    }

    /**
     * Checks if the array starts with the specified header bytes.
     */
    protected boolean hasHeader(byte[] array, byte... header) {
        if (array == null || header == null || array.length < header.length) {
            return false;
        }
        for (int i = 0; i < header.length; i++) {
            if (array[i] != header[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks if the array ends with the specified tail bytes.
     */
    protected boolean hasTail(byte[] array, byte... tail) {
        if (array == null || tail == null || array.length < tail.length) {
            return false;
        }
        int offset = array.length - tail.length;
        for (int i = 0; i < tail.length; i++) {
            if (array[offset + i] != tail[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Compares a slice of two byte arrays.
     */
    protected boolean matchRange(byte[] a, int aOffset, byte[] b, int bOffset, int length) {
        if (a == null || b == null || length < 0) return false;
        if (aOffset < 0 || bOffset < 0 || aOffset + length > a.length || bOffset + length > b.length) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            if (a[aOffset + i] != b[bOffset + i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks if two arrays are completely equal.
     */
    protected boolean exactMatch(byte[] actual, byte[] expected) {
        return Arrays.equals(actual, expected);
    }
}
