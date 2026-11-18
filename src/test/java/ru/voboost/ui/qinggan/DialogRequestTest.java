package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

class DialogRequestTest {
    @Test
    void expiryFencesEveryRetainedCallback() {
        DialogRequest request = new DialogRequest();
        assertFalse(request.isExpired());
        assertFalse(request.isTerminal());
        request.expire();
        assertFalse(request.claimTerminal());
        request.expire();
        assertTrue(request.isExpired());
        assertFalse(request.isTerminal());
    }

    @Test
    void terminalDeliveryPreventsASecondFailureOutcome() {
        DialogRequest request = new DialogRequest();
        assertTrue(request.claimTerminal());
        request.expire();
        assertFalse(request.claimTerminal());
        assertTrue(request.isTerminal());
        assertFalse(request.isExpired());
    }

    @Test
    void concurrentExpiryAndConfirmationHaveOneWinner() throws Exception {
        for (int index = 0; index < 100; index++) {
            final DialogRequest request = new DialogRequest();
            final CountDownLatch start = new CountDownLatch(1);
            final AtomicBoolean delivered = new AtomicBoolean();
            Thread confirm =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    await(start);
                                    delivered.set(request.claimTerminal());
                                }
                            });
            Thread expiry =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    await(start);
                                    request.expire();
                                }
                            });
            confirm.start();
            expiry.start();
            start.countDown();
            confirm.join(5000L);
            expiry.join(5000L);
            assertFalse(confirm.isAlive());
            assertFalse(expiry.isAlive());
            assertNotEquals(request.isExpired(), delivered.get());
            assertEquals(request.isTerminal(), delivered.get());
            assertFalse(request.claimTerminal());
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }
}
