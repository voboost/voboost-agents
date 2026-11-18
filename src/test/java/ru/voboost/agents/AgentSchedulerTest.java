package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentScheduler.CompletionReason;
import ru.voboost.agents.AgentScheduler.Decision;
import ru.voboost.agents.AgentScheduler.RetryCompletion;
import ru.voboost.agents.AgentScheduler.RetryPolicy;
import ru.voboost.agents.AgentScheduler.RetryStep;
import ru.voboost.agents.AgentScheduler.Task;
import ru.voboost.agents.AgentScheduler.TaskRegistration;

/**
 * JVM tests for AgentScheduler worker paths. The android Looper paths of runOnMainThreadAndWait
 * cannot run under android.jar stubs and are deliberately not exercised here; retry/submit cover
 * their full decision matrices through real worker threads, and runOnMainThread goes through the
 * package-private MainPoster seam.
 */
class AgentSchedulerTest {
    private static final RetryPolicy IMMEDIATE = new RetryPolicy(4, 1L);

    /** Runs the runnable immediately on the calling thread, recording the acceptance. */
    private static final class InlinePoster implements AgentScheduler.MainPoster {
        final AtomicReference<Runnable> posted = new AtomicReference<>();
        boolean accept = true;
        boolean throwOnPost = false;

        @Override
        public boolean post(Runnable runnable) {
            if (throwOnPost) throw new IllegalStateException("poster-unavailable");
            posted.set(runnable);
            if (!accept) return false;
            runnable.run();
            return true;
        }
    }

    private static final class RecordingStep implements AgentScheduler.RetryStep {
        final AtomicInteger attempts = new AtomicInteger();
        volatile int stopOnAttempt = -1;
        volatile Throwable throwOnAttempt;

        @Override
        public Decision step() throws Throwable {
            int attempt = attempts.incrementAndGet();
            if (throwOnAttempt != null && attempt >= stopOnAttempt) throw throwOnAttempt;
            if (stopOnAttempt >= 0 && attempt >= stopOnAttempt) return Decision.STOP;
            return Decision.RETRY;
        }
    }

    private static final class RecordingCompletion implements AgentScheduler.RetryCompletion {
        final CountDownLatch done = new CountDownLatch(1);
        volatile CompletionReason reason;
        volatile Task task;

        @Override
        public void completed(Task task, CompletionReason value) {
            this.task = task;
            this.reason = value;
            done.countDown();
        }
    }

    private static final class RecordingRegistration implements AgentScheduler.TaskRegistration {
        final AtomicReference<Task> registered = new AtomicReference<>();

        @Override
        public void registered(Task task) {
            registered.set(task);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(20L, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new AssertionError("interrupted while waiting", e);
        }
    }

    @Test
    void retryStopsWhenStepReturnsStop() {
        RecordingStep step = new RecordingStep();
        step.stopOnAttempt = 2;
        RecordingCompletion completion = new RecordingCompletion();
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", null);
        scheduler.retry(IMMEDIATE, step, null, completion);
        await(completion.done);
        assertEquals(2, step.attempts.get());
        assertEquals(CompletionReason.STOPPED, completion.reason);
    }

    @Test
    void retryExhaustsBudgetWithoutStop() {
        RecordingStep step = new RecordingStep();
        RecordingCompletion completion = new RecordingCompletion();
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", null);
        scheduler.retry(IMMEDIATE, step, null, completion);
        await(completion.done);
        assertEquals(IMMEDIATE.maxAttempts, step.attempts.get());
        assertEquals(CompletionReason.EXHAUSTED, completion.reason);
    }

    @Test
    void retryReportsFailureFromThrowingStep() {
        RecordingStep step = new RecordingStep();
        step.throwOnAttempt = new IllegalStateException("step-broke");
        step.stopOnAttempt = 1;
        RecordingCompletion completion = new RecordingCompletion();
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", null);
        scheduler.retry(IMMEDIATE, step, null, completion);
        await(completion.done);
        assertEquals(1, step.attempts.get());
        assertEquals(CompletionReason.FAILED, completion.reason);
    }

    @Test
    void retryCancelledFromRegistrationStillPublishesCompletion() {
        RecordingCompletion completion = new RecordingCompletion();
        final AtomicReference<Task> registered = new AtomicReference<>();
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", null);
        // Cancel from registration: the worker must still publish an exact terminal reason
        // so owners cannot retain a never-cleared handle.
        Task handle =
                scheduler.retry(
                        IMMEDIATE,
                        new RetryStep() {
                            @Override
                            public Decision step() {
                                return Decision.STOP;
                            }
                        },
                        new TaskRegistration() {
                            @Override
                            public void registered(Task task) {
                                registered.set(task);
                                task.cancel();
                            }
                        },
                        completion);
        assertSame(handle, registered.get());
        await(completion.done);
        // Either the step never ran (CANCELLED) or it returned STOP before the flag was
        // observed; both are valid outcomes of the cancel race, never FAILED.
        assertTrue(
                completion.reason == CompletionReason.CANCELLED
                        || completion.reason == CompletionReason.STOPPED);
        // Idempotent cancel is safe.
        handle.cancel();
    }

    @Test
    void retryCompletionFailureIsTolerated() {
        final CountDownLatch done = new CountDownLatch(1);
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", null);
        scheduler.retry(
                new RetryPolicy(1, 1L),
                new RetryStep() {
                    @Override
                    public Decision step() {
                        return Decision.STOP;
                    }
                },
                null,
                new RetryCompletion() {
                    @Override
                    public void completed(Task task, CompletionReason reason) {
                        done.countDown();
                        throw new IllegalStateException("completion-broke");
                    }
                });
        await(done);
    }

    @Test
    void submitRunsRunnableReportsStoppedAndPassesRegisteredHandle() {
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicInteger runs = new AtomicInteger();
        RecordingCompletion completion = new RecordingCompletion();
        RecordingRegistration registration = new RecordingRegistration();
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", null);
        Task handle =
                scheduler.submit(
                        new Runnable() {
                            @Override
                            public void run() {
                                runs.incrementAndGet();
                                done.countDown();
                            }
                        },
                        registration,
                        completion);
        await(done);
        assertSame(handle, registration.registered.get());
        await(completion.done);
        assertEquals(CompletionReason.STOPPED, completion.reason);
        assertSame(handle, completion.task);
        assertEquals(1, runs.get());
    }

    @Test
    void submitFailureIsReportedAndCompletionStillFires() {
        RecordingCompletion completion = new RecordingCompletion();
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", null);
        scheduler.submit(
                new Runnable() {
                    @Override
                    public void run() {
                        throw new IllegalStateException("submit-broke");
                    }
                },
                null,
                completion);
        await(completion.done);
        assertEquals(CompletionReason.FAILED, completion.reason);
    }

    @Test
    void submitCompletionFailureIsTolerated() {
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicReference<CompletionReason> seen = new AtomicReference<>();
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", null);
        scheduler.submit(
                new Runnable() {
                    @Override
                    public void run() {}
                },
                null,
                new RetryCompletion() {
                    @Override
                    public void completed(Task task, CompletionReason reason) {
                        seen.set(reason);
                        done.countDown();
                        throw new IllegalStateException("completion-broke");
                    }
                });
        await(done);
        assertEquals(CompletionReason.STOPPED, seen.get());
    }

    @Test
    void runOnMainThreadExecutesThroughPosterAndReturnsAcceptance() {
        InlinePoster poster = new InlinePoster();
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", poster);
        final AtomicInteger runs = new AtomicInteger();
        assertTrue(
                scheduler.runOnMainThread(
                        new Runnable() {
                            @Override
                            public void run() {
                                runs.incrementAndGet();
                            }
                        }));
        assertEquals(1, runs.get());
        assertNotNull(poster.posted.get());
    }

    @Test
    void runOnMainThreadReportsRejectedPostAsFalse() {
        InlinePoster poster = new InlinePoster();
        poster.accept = false;
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", poster);
        assertFalse(
                scheduler.runOnMainThread(
                        new Runnable() {
                            @Override
                            public void run() {}
                        }));
        assertNotNull(poster.posted.get());
    }

    @Test
    void runOnMainThreadReturnsFalseWhenPosterThrows() {
        InlinePoster poster = new InlinePoster();
        poster.throwOnPost = true;
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", poster);
        assertFalse(
                scheduler.runOnMainThread(
                        new Runnable() {
                            @Override
                            public void run() {}
                        }));
    }

    @Test
    void runOnMainThreadRunnableFailureIsReportedAsRejectedPost() {
        InlinePoster poster = new InlinePoster();
        AgentScheduler scheduler = new AgentScheduler("test-scheduler", poster);
        // The wrapped runnable rethrows the caller's RuntimeException, but runOnMainThread
        // catches any Throwable from the poster and reports the delivery as failed (false).
        assertFalse(
                scheduler.runOnMainThread(
                        new Runnable() {
                            @Override
                            public void run() {
                                throw new IllegalStateException("action-broke");
                            }
                        }));
    }

    @Test
    void runOnMainThreadAndWaitRejectsNullAction() {
        final AgentScheduler scheduler = new AgentScheduler("test-scheduler", null);
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        scheduler.runOnMainThreadAndWait(null);
                    }
                },
                "main-cleanup-action-required");
    }
}
