package com.bel.uarttester;

import java.util.Arrays;

/**
 * Verifier for the 0A -> A0 rule: each byte's two hex digits (nibbles) swap
 * places. Extends {@link BaseVerifier}.
 */
public class NibbleSwapVerifier extends BaseVerifier {

    @Override
    protected boolean verifyPayload(byte[] sent, byte[] received, byte[] expected) {
        if (received.length != sent.length) {
            return false;
        }
        for (int i = 0; i < sent.length; i++) {
            if (received[i] != swap(sent[i])) {
                return false;
            }
        }
        return Arrays.equals(received, expected);
    }

    static byte swap(byte b) {
        int v = b & 0xFF;
        return (byte) (((v & 0x0F) << 4) | (v >> 4));
    }
}
