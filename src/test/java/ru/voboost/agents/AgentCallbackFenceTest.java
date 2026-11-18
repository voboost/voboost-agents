package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentCallbackFenceTest {
    @Test
    void stopDrainsEnteredCallbackBeforeReplacementCanMutate() throws Exception {
        AgentCallbackFence fence = new AgentCallbackFence();
        fence.open();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean staleMutation = new AtomicBoolean();
        Thread callback =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try (AgentCallbackFence.Ticket ignored = fence.enter()) {
                                    entered.countDown();
                                    await(release);
                                    staleMutation.set(true);
                                }
                            }
                        });
        callback.start();
        assertTrue(entered.await(1, TimeUnit.SECONDS));

        AtomicBoolean stopReturned = new AtomicBoolean();
        Thread stop =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                fence.closeAndDrain();
                                stopReturned.set(true);
                            }
                        });
        stop.start();
        Thread.sleep(20L);
        assertFalse(stopReturned.get());
        assertNull(fence.enter());
        release.countDown();
        stop.join(1000L);
        callback.join(1000L);
        assertTrue(staleMutation.get());
        assertTrue(stopReturned.get());
    }

    @Test
    void reentrantStopFailsImmediatelyInsteadOfDeadlocking() {
        AgentCallbackFence fence = new AgentCallbackFence();
        fence.open();
        try (AgentCallbackFence.Ticket ignored = fence.enter()) {
            assertThrows(
                    IllegalStateException.class,
                    new Executable() {
                        @Override
                        public void execute() {
                            fence.closeAndDrain();
                        }
                    });
        }
        fence.closeAndDrain();
    }

    @Test
    void reverseUnhookCanCloseAdmissionBeforeEnteredCallbackDrains() throws Exception {
        AgentCallbackFence fence = new AgentCallbackFence();
        fence.open();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread callback =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try (AgentCallbackFence.Ticket ignored = fence.enter()) {
                                    entered.countDown();
                                    await(release);
                                }
                            }
                        });
        callback.start();
        assertTrue(entered.await(1, TimeUnit.SECONDS));
        fence.close();
        assertNull(fence.enter());
        Thread drain =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                fence.drain();
                            }
                        });
        drain.start();
        Thread.sleep(20L);
        assertTrue(drain.isAlive());
        release.countDown();
        drain.join(1000L);
        callback.join(1000L);
        assertFalse(drain.isAlive());
    }

    @Test
    void internallyHandledTerminalCallbackClosesAdmissionForLaterCallbacks() {
        AgentCallbackFence fence = new AgentCallbackFence();
        fence.open();
        try (AgentCallbackFence.Ticket ignored = fence.enter()) {
            fence.close();
        }
        assertNull(fence.enter());
        fence.drain();
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(1, TimeUnit.SECONDS)) throw new AssertionError("timeout");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError(failure);
        }
    }
}
