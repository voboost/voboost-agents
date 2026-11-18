package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentScheduler;

class KeyboardMainThreadReadinessTest {
    private static final class Queue extends AgentScheduler {
        Runnable pending;
        int posts;

        @Override
        public boolean runOnMainThread(Runnable action) {
            pending = action;
            posts++;
            return true;
        }

        void run() {
            Runnable action = pending;
            pending = null;
            action.run();
        }
    }

    @Test
    void oneQueuedProbeNeverWaitsAndOnlyMainExecutesTheLazyConstructor() {
        KeyboardMainThreadReadiness readiness = new KeyboardMainThreadReadiness();
        Queue queue = new Queue();
        AtomicReference<Thread> owner = new AtomicReference<>();
        Runnable lazy =
                new Runnable() {
                    public void run() {
                        owner.set(Thread.currentThread());
                    }
                };
        for (int i = 0; i < 100; i++) {
            assertThrows(
                    KeyboardContractRuntime.ReadinessUnavailableException.class,
                    new Executable() {
                        public void execute() {
                            readiness.probe(queue, lazy);
                        }
                    });
        }
        assertEquals(1, queue.posts);
        assertNull(owner.get());
        queue.run();
        assertSame(Thread.currentThread(), owner.get());
        readiness.probe(queue, lazy);
        assertEquals(1, queue.posts);
    }

    @Test
    void stopBeforeMainDispatchCancelsTheLazyConstructorWithoutJoiningTheLooper() {
        KeyboardMainThreadReadiness readiness = new KeyboardMainThreadReadiness();
        Queue queue = new Queue();
        AtomicInteger calls = new AtomicInteger();
        assertThrows(
                KeyboardContractRuntime.ReadinessUnavailableException.class,
                new Executable() {
                    public void execute() {
                        readiness.probe(
                                queue,
                                new Runnable() {
                                    public void run() {
                                        calls.incrementAndGet();
                                    }
                                });
                    }
                });
        readiness.close();
        queue.run();
        assertEquals(0, calls.get());
        assertThrows(
                KeyboardContractRuntime.ReadinessUnavailableException.class,
                new Executable() {
                    public void execute() {
                        readiness.probe(
                                queue,
                                new Runnable() {
                                    public void run() {
                                        calls.incrementAndGet();
                                    }
                                });
                    }
                });
        assertEquals(1, queue.posts);
    }

    @Test
    void missingHostCanRetryButOrdinaryFailureIsDeliveredToWorker() {
        KeyboardMainThreadReadiness readiness = new KeyboardMainThreadReadiness();
        Queue queue = new Queue();
        Runnable absent =
                new Runnable() {
                    public void run() {
                        throw new KeyboardContractRuntime.ReadinessUnavailableException("absent");
                    }
                };
        assertThrows(
                KeyboardContractRuntime.ReadinessUnavailableException.class,
                new Executable() {
                    public void execute() {
                        readiness.probe(queue, absent);
                    }
                });
        queue.run();
        RuntimeException failure = new IllegalStateException("host-failure");
        assertThrows(
                KeyboardContractRuntime.ReadinessUnavailableException.class,
                new Executable() {
                    public void execute() {
                        readiness.probe(
                                queue,
                                new Runnable() {
                                    public void run() {
                                        throw failure;
                                    }
                                });
                    }
                });
        queue.run();
        assertSame(
                failure,
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            public void execute() {
                                readiness.probe(queue, absent);
                            }
                        }));
    }

    @Test
    void stopDuringMainActionFencesCompletionAndNeverWaitsForWorker() {
        KeyboardMainThreadReadiness readiness = new KeyboardMainThreadReadiness();
        Queue queue = new Queue();
        assertThrows(
                KeyboardContractRuntime.ReadinessUnavailableException.class,
                new Executable() {
                    public void execute() {
                        readiness.probe(
                                queue,
                                new Runnable() {
                                    public void run() {
                                        readiness.close();
                                    }
                                });
                    }
                });
        queue.run();
        assertThrows(
                KeyboardContractRuntime.ReadinessUnavailableException.class,
                new Executable() {
                    public void execute() {
                        readiness.probe(
                                queue,
                                new Runnable() {
                                    public void run() {
                                        fail("closed");
                                    }
                                });
                    }
                });
        assertEquals(1, queue.posts);
    }
}
