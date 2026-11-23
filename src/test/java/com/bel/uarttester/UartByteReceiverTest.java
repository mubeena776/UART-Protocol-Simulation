package com.bel.uarttester;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class UartByteReceiverTest {

    // Controllable fake UartPort simulating trickle and delays
    static class FakeUartPort implements UartPort {
        private final byte[] stream;
        private int readIndex = 0;
        private final int byteDelayMs;
        private volatile boolean closed = false;

        FakeUartPort(byte[] stream, int byteDelayMs) {
            this.stream = stream != null ? stream : new byte[0];
            this.byteDelayMs = byteDelayMs;
        }

        @Override
        public void write(byte[] bytes) {}

        @Override
        public byte[] read(int size, int timeoutMs) {
            if (closed || readIndex >= stream.length) {
                if (timeoutMs > 0) {
                    try { Thread.sleep(Math.min(timeoutMs, 20)); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                }
                return new byte[0];
            }
            if (byteDelayMs > 0) {
                if (byteDelayMs > timeoutMs) {
                    try { Thread.sleep(timeoutMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                    return new byte[0];
                }
                try { Thread.sleep(byteDelayMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
            int available = Math.min(size, stream.length - readIndex);
            byte[] out = new byte[available];
            System.arraycopy(stream, readIndex, out, 0, available);
            readIndex += available;
            return out;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    @Test
    void receivesFullPayloadImmediately() throws Exception {
        byte[] data = new byte[]{0x11, 0x22, 0x33, 0x44};
        FakeUartPort port = new FakeUartPort(data, 0);
        UartByteReceiver receiver = new UartByteReceiver();

        byte[] result = receiver.receive(port, 4, 100, 500);
        assertArrayEquals(data, result);
    }

    @Test
    void receivesDelayedReplyWithinTimeout() throws Exception {
        byte[] data = new byte[]{0x01, 0x02, 0x03};
        // 10ms delay per byte, timeout is 50ms per byte, overall 200ms
        FakeUartPort port = new FakeUartPort(data, 10);
        UartByteReceiver receiver = new UartByteReceiver();

        byte[] result = receiver.receive(port, 3, 50, 200);
        assertArrayEquals(data, result);
    }

    @Test
    void firstByteTimeoutThrowsWithZeroReceived() {
        FakeUartPort port = new FakeUartPort(new byte[0], 0);
        UartByteReceiver receiver = new UartByteReceiver();

        UartTimeoutException ex = assertThrows(UartTimeoutException.class,
                () -> receiver.receive(port, 4, 30, 100));

        assertEquals(1, ex.getAwaitedIndex());
        assertEquals(4, ex.getExpectedBytes());
        assertEquals(0, ex.getReceivedCount());
        assertEquals(0, ex.getPartialBytes().length);
    }

    @Test
    void middleByteTimeoutPreservesPartialBytes() {
        byte[] data = new byte[]{0x0A, 0x0B}; // Port only has 2 bytes out of 4 expected
        FakeUartPort port = new FakeUartPort(data, 0);
        UartByteReceiver receiver = new UartByteReceiver();

        UartTimeoutException ex = assertThrows(UartTimeoutException.class,
                () -> receiver.receive(port, 4, 30, 200));

        assertEquals(3, ex.getAwaitedIndex()); // Timed out waiting for 3rd byte
        assertEquals(4, ex.getExpectedBytes());
        assertEquals(2, ex.getReceivedCount());
        assertArrayEquals(new byte[]{0x0A, 0x0B}, ex.getPartialBytes());
        assertTrue(ex.getMessage().contains("0A 0B"));
    }

    @Test
    void overallTimeoutExceededThrowsException() {
        byte[] data = new byte[]{0x01, 0x02, 0x03, 0x04};
        // 40ms delay per byte. 4 bytes * 40ms = 160ms, but overall deadline is 70ms!
        FakeUartPort port = new FakeUartPort(data, 40);
        UartByteReceiver receiver = new UartByteReceiver();

        UartTimeoutException ex = assertThrows(UartTimeoutException.class,
                () -> receiver.receive(port, 4, 100, 70));

        assertTrue(ex.getReceivedCount() < 4);
        assertNotNull(ex.getPartialBytes());
    }

    @Test
    void threadInterruptionThrowsIOException() {
        FakeUartPort port = new FakeUartPort(new byte[0], 50);
        UartByteReceiver receiver = new UartByteReceiver();
        Thread.currentThread().interrupt();

        try {
            assertThrows(IOException.class, () -> receiver.receive(port, 4, 100, 500));
        } finally {
            Thread.interrupted(); // Clear interrupt status
        }
    }

    @Test
    void handlesZeroExpectedBytesGracefully() throws Exception {
        FakeUartPort port = new FakeUartPort(new byte[0], 0);
        UartByteReceiver receiver = new UartByteReceiver();
        byte[] result = receiver.receive(port, 0, 100, 500);
        assertEquals(0, result.length);
    }
}
