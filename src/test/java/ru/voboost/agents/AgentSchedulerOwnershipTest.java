package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentSchedulerOwnershipTest {
    @Test
    void immediateCompletionCannotRunBeforeHandleRegistration() throws Exception {
        AgentScheduler scheduler = new AgentScheduler("test");
        final AgentScheduler.Task[] owned = {null};
        final AgentScheduler.Task[] completed = {null};
        final AgentScheduler.CompletionReason[] reason = {null};
        final boolean[] stepSawOwnership = {false};
        CountDownLatch complete = new CountDownLatch(1);

        scheduler.retry(
                new AgentScheduler.RetryPolicy(1, 0L),
                new AgentScheduler.RetryStep() {
                    @Override
                    public AgentScheduler.Decision step() {
                        stepSawOwnership[0] = owned[0] != null;
                        return AgentScheduler.Decision.STOP;
                    }
                },
                new AgentScheduler.TaskRegistration() {
                    @Override
                    public void registered(AgentScheduler.Task task) {
                        owned[0] = task;
                    }
                },
                new AgentScheduler.RetryCompletion() {
                    @Override
                    public void completed(
                            AgentScheduler.Task task, AgentScheduler.CompletionReason terminal) {
                        completed[0] = task;
                        reason[0] = terminal;
                        complete.countDown();
                    }
                });

        assertTrue(complete.await(2, TimeUnit.SECONDS));
        assertTrue(stepSawOwnership[0]);
        assertTrue(owned[0] == completed[0]);
        assertEquals(AgentScheduler.CompletionReason.STOPPED, reason[0]);
        assertEquals(0L, complete.getCount());
    }

    @Test
    void immediateSubmitCannotRunBeforeOwnershipAndClearsTheExactHandle() throws Exception {
        AgentScheduler scheduler = new AgentScheduler("test");
        final AgentScheduler.Task[] owned = {null};
        final AgentScheduler.Task[] completed = {null};
        final boolean[] ranAfterOwnership = {false};
        CountDownLatch complete = new CountDownLatch(1);

        scheduler.submit(
                new Runnable() {
                    @Override
                    public void run() {
                        ranAfterOwnership[0] = owned[0] != null;
                    }
                },
                new AgentScheduler.TaskRegistration() {
                    @Override
                    public void registered(AgentScheduler.Task task) {
                        owned[0] = task;
                    }
                },
                new AgentScheduler.RetryCompletion() {
                    @Override
                    public void completed(
                            AgentScheduler.Task task, AgentScheduler.CompletionReason reason) {
                        completed[0] = task;
                        assertEquals(AgentScheduler.CompletionReason.STOPPED, reason);
                        complete.countDown();
                    }
                });

        assertTrue(complete.await(2, TimeUnit.SECONDS));
        assertTrue(ranAfterOwnership[0]);
        assertTrue(owned[0] == completed[0]);
    }

    @Test
    void cancelDuringRegistrationIsVisibleBeforeSubmitAction() throws Exception {
        AgentScheduler scheduler = new AgentScheduler("test");
        final boolean[] ran = {false};
        final AgentScheduler.CompletionReason[] reason = {null};
        CountDownLatch complete = new CountDownLatch(1);

        scheduler.submit(
                new Runnable() {
                    @Override
                    public void run() {
                        ran[0] = true;
                    }
                },
                new AgentScheduler.TaskRegistration() {
                    @Override
                    public void registered(AgentScheduler.Task task) {
                        task.cancel();
                    }
                },
                new AgentScheduler.RetryCompletion() {
                    @Override
                    public void completed(
                            AgentScheduler.Task task, AgentScheduler.CompletionReason terminal) {
                        reason[0] = terminal;
                        complete.countDown();
                    }
                });

        assertTrue(complete.await(2, TimeUnit.SECONDS));
        assertFalse(ran[0]);
        assertEquals(AgentScheduler.CompletionReason.CANCELLED, reason[0]);
    }

    @Test
    void cancelDuringRetryRegistrationStillCompletesExactHandle() throws Exception {
        AgentScheduler scheduler = new AgentScheduler("test");
        final AgentScheduler.Task[] owned = {null};
        final AgentScheduler.Task[] completed = {null};
        final boolean[] ran = {false};
        final AgentScheduler.CompletionReason[] reason = {null};
        CountDownLatch complete = new CountDownLatch(1);

        scheduler.retry(
                new AgentScheduler.RetryPolicy(1, 0L),
                new AgentScheduler.RetryStep() {
                    @Override
                    public AgentScheduler.Decision step() {
                        ran[0] = true;
                        return AgentScheduler.Decision.STOP;
                    }
                },
                new AgentScheduler.TaskRegistration() {
                    @Override
                    public void registered(AgentScheduler.Task task) {
                        owned[0] = task;
                        task.cancel();
                    }
                },
                new AgentScheduler.RetryCompletion() {
                    @Override
                    public void completed(
                            AgentScheduler.Task task, AgentScheduler.CompletionReason terminal) {
                        completed[0] = task;
                        reason[0] = terminal;
                        complete.countDown();
                    }
                });

        assertTrue(complete.await(2, TimeUnit.SECONDS));
        assertFalse(ran[0]);
        assertTrue(owned[0] == completed[0]);
        assertEquals(AgentScheduler.CompletionReason.CANCELLED, reason[0]);
    }

    @Test
    void cancelInterruptsARunningSubmitAndIsReported() throws Exception {
        AgentScheduler scheduler = new AgentScheduler("test");
        final AgentScheduler.Task[] owned = {null};
        final boolean[] interrupted = {false};
        final AgentScheduler.CompletionReason[] reason = {null};
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch complete = new CountDownLatch(1);

        scheduler.submit(
                new Runnable() {
                    @Override
                    public void run() {
                        started.countDown();
                        try {
                            Thread.sleep(10_000L);
                        } catch (InterruptedException expected) {
                            interrupted[0] = true;
                            Thread.currentThread().interrupt();
                        }
                    }
                },
                new AgentScheduler.TaskRegistration() {
                    @Override
                    public void registered(AgentScheduler.Task task) {
                        owned[0] = task;
                    }
                },
                new AgentScheduler.RetryCompletion() {
                    @Override
                    public void completed(
                            AgentScheduler.Task task, AgentScheduler.CompletionReason terminal) {
                        reason[0] = terminal;
                        complete.countDown();
                    }
                });

        assertTrue(started.await(2, TimeUnit.SECONDS));
        owned[0].cancel();
        assertTrue(complete.await(2, TimeUnit.SECONDS));
        assertTrue(interrupted[0]);
        assertEquals(AgentScheduler.CompletionReason.CANCELLED, reason[0]);
    }

    @Test
    void rejectedMainPostIsObservable() {
        AgentScheduler scheduler =
                new AgentScheduler(
                        "test",
                        new AgentScheduler.MainPoster() {
                            @Override
                            public boolean post(Runnable runnable) {
                                return false;
                            }
                        });

        assertFalse(
                scheduler.runOnMainThread(
                        new Runnable() {
                            @Override
                            public void run() {}
                        }));
    }

    @Test
    void retryAndCompletionFatalFailuresEscapeWorkerBoundary() throws Exception {
        final AtomicReference<Throwable> uncaught = new AtomicReference<>();
        final CountDownLatch failures = new CountDownLatch(2);
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(
                new Thread.UncaughtExceptionHandler() {
                    @Override
                    public void uncaughtException(Thread thread, Throwable failure) {
                        uncaught.set(failure);
                        failures.countDown();
                    }
                });
        try {
            AgentScheduler scheduler = new AgentScheduler("test");
            scheduler.retry(
                    new AgentScheduler.RetryPolicy(1, 0L),
                    new AgentScheduler.RetryStep() {
                        @Override
                        public AgentScheduler.Decision step() {
                            throw new OutOfMemoryError("retry-fatal");
                        }
                    });
            scheduler.retry(
                    new AgentScheduler.RetryPolicy(1, 0L),
                    new AgentScheduler.RetryStep() {
                        @Override
                        public AgentScheduler.Decision step() {
                            return AgentScheduler.Decision.STOP;
                        }
                    },
                    null,
                    new AgentScheduler.RetryCompletion() {
                        @Override
                        public void completed(
                                AgentScheduler.Task task,
                                AgentScheduler.CompletionReason terminal) {
                            throw new ThreadDeath();
                        }
                    });

            assertTrue(failures.await(2, TimeUnit.SECONDS));
            assertTrue(
                    uncaught.get() instanceof OutOfMemoryError
                            || uncaught.get() instanceof ThreadDeath);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous);
        }
    }

    @Test
    void submitFatalFailureEscapesWorkerBoundary() throws Exception {
        final AtomicReference<Throwable> uncaught = new AtomicReference<>();
        final CountDownLatch failure = new CountDownLatch(1);
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(
                new Thread.UncaughtExceptionHandler() {
                    @Override
                    public void uncaughtException(Thread thread, Throwable value) {
                        uncaught.set(value);
                        failure.countDown();
                    }
                });
        try {
            new AgentScheduler("test")
                    .submit(
                            new Runnable() {
                                @Override
                                public void run() {
                                    throw new ThreadDeath();
                                }
                            });
            assertTrue(failure.await(2, TimeUnit.SECONDS));
            assertTrue(uncaught.get() instanceof ThreadDeath);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous);
        }
    }

    @Test
    void mainPostAndInlineActionNeverNormalizeFatalFailures() {
        AgentScheduler posting =
                new AgentScheduler(
                        "test",
                        new AgentScheduler.MainPoster() {
                            @Override
                            public boolean post(Runnable runnable) {
                                throw new OutOfMemoryError("post-fatal");
                            }
                        });
        assertThrows(
                OutOfMemoryError.class,
                new Executable() {
                    @Override
                    public void execute() {
                        posting.runOnMainThread(
                                new Runnable() {
                                    @Override
                                    public void run() {}
                                });
                    }
                });

        AgentScheduler inline =
                new AgentScheduler(
                        "test",
                        new AgentScheduler.MainPoster() {
                            @Override
                            public boolean post(Runnable runnable) {
                                runnable.run();
                                return true;
                            }
                        });
        assertThrows(
                ThreadDeath.class,
                new Executable() {
                    @Override
                    public void execute() {
                        inline.runOnMainThread(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        throw new ThreadDeath();
                                    }
                                });
                    }
                });
    }
}
