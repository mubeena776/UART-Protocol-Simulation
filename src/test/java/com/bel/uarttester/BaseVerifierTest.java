package com.bel.uarttester;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BaseVerifierTest {

    // Concrete test verifier extending BaseVerifier
    public static class DummyCustomVerifier extends BaseVerifier {
        public DummyCustomVerifier() {}

        @Override
        protected boolean verifyPayload(byte[] sent, byte[] received, byte[] expected) {
            return hasHeader(received, (byte) 0xAA) && exactMatch(received, expected);
        }
    }

    // Custom verifier that throws a RuntimeException during verification
    public static class ThrowingCustomVerifier extends BaseVerifier {
        public ThrowingCustomVerifier() {}

        @Override
        protected boolean verifyPayload(byte[] sent, byte[] received, byte[] expected) {
            throw new IllegalStateException("Intentional verifier failure for testing");
        }
    }

    // Custom verifier missing a no-arg constructor
    public static class NoNoArgConstructorVerifier extends BaseVerifier {
        public NoNoArgConstructorVerifier(String parameter) {}

        @Override
        protected boolean verifyPayload(byte[] sent, byte[] received, byte[] expected) {
            return true;
        }
    }

    // Concrete verifier testing all helper methods
    public static class HelperTestVerifier extends BaseVerifier {
        @Override
        protected boolean verifyPayload(byte[] sent, byte[] received, byte[] expected) {
            requireNonNull(sent, received, expected);
            requireSameLength(sent, received, "Lengths must match");
            requireMinLength(received, 2, "received");
            boolean byte0 = byteAtEquals(received, 0, (byte) 0x10);
            boolean hdr = hasHeader(received, (byte) 0x10, (byte) 0x20);
            boolean tail = hasTail(received, (byte) 0x30, (byte) 0x40);
            boolean range = matchRange(received, 0, expected, 0, 2);
            return byte0 && hdr && tail && range;
        }
    }

    @Test
    void rejectsNullInputsInTemplateMethod() {
        DummyCustomVerifier v = new DummyCustomVerifier();
        assertFalse(v.verify(null, new byte[]{0x01}, new byte[]{0x01}));
        assertFalse(v.verify(new byte[]{0x01}, null, new byte[]{0x01}));
        assertFalse(v.verify(new byte[]{0x01}, new byte[]{0x01}, null));
    }

    @Test
    void delegatesToVerifyPayload() {
        DummyCustomVerifier v = new DummyCustomVerifier();
        byte[] sent = new byte[]{(byte) 0xAA, 0x01};
        byte[] expected = new byte[]{(byte) 0xAA, 0x01};
        byte[] received = new byte[]{(byte) 0xAA, 0x01};
        assertTrue(v.verify(sent, received, expected));

        byte[] badHdr = new byte[]{(byte) 0xBB, 0x01};
        assertFalse(v.verify(sent, badHdr, expected));
    }

    @Test
    void helperMethodsWorkCorrectly() {
        HelperTestVerifier v = new HelperTestVerifier();
        byte[] sent = new byte[]{0x10, 0x20, 0x30, 0x40};
        byte[] received = new byte[]{0x10, 0x20, 0x30, 0x40};
        byte[] expected = new byte[]{0x10, 0x20, 0x30, 0x40};
        assertTrue(v.verify(sent, received, expected));

        // Length mismatch triggers requireSameLength exception
        assertThrows(IllegalArgumentException.class, () ->
                v.verify(new byte[]{0x10}, received, expected));

        // Short received array triggers requireMinLength exception
        assertThrows(IllegalArgumentException.class, () ->
                v.verify(new byte[]{0x10}, new byte[]{0x10}, expected));
    }

    @Test
    void reflectionLoadingValidSubclass() {
        Verifier v = TestRunner.verifierFor(DummyCustomVerifier.class.getName());
        assertNotNull(v);
        assertTrue(v instanceof DummyCustomVerifier);
    }

    @Test
    void reflectionLoadingRejectsNonExistentClass() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> TestRunner.verifierFor("com.bel.NonExistentVerifier"));
        assertTrue(ex.getMessage().contains("Unknown verifier"));
    }

    @Test
    void reflectionLoadingRejectsNonVerifierClass() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> TestRunner.verifierFor("java.lang.String"));
        assertTrue(ex.getMessage().contains("does not implement Verifier"));
    }

    @Test
    void reflectionLoadingRejectsAbstractClass() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> TestRunner.verifierFor(BaseVerifier.class.getName()));
        assertTrue(ex.getMessage().contains("is abstract and cannot be instantiated"));
    }

    @Test
    void reflectionLoadingRejectsMissingNoArgConstructor() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> TestRunner.verifierFor(NoNoArgConstructorVerifier.class.getName()));
        assertTrue(ex.getMessage().contains("must have a public no-arg constructor"));
    }

    @Test
    void throwingCustomVerifierSurfacesException() {
        ThrowingCustomVerifier v = new ThrowingCustomVerifier();
        assertThrows(IllegalStateException.class, () ->
                v.verify(new byte[]{0x01}, new byte[]{0x01}, new byte[]{0x01}));
    }
}
