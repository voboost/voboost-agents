package ru.voboost.agents;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import android.os.Handler;
import android.os.Looper;

/**
 * Background cycles/retries for loop-agents (pedestrian-warning). Replaces the Bounded recursive
 * scheduling helper. Tasks are cooperative: they run on a worker thread and check a per-task
 * cancelled flag.
 *
 * <p>runOnMainThread posts to the main Looper via a fresh Handler. submit runs a one-shot on a
 * worker thread. retry runs step() until STOP or the attempt budget is spent.
 *
 * <p>Not final: the host-fixture boundary (AgentFixtureContexts.createDeterministic)
 * injects a test-owned deterministic subclass behind the same createFixture seam;
 * production construction and behavior are unchanged.
 */
public class AgentScheduler {
    private static final String TAG = "voboost-scheduler";
    private static long nextTaskId;
    private static final long MAIN_CLEANUP_TIMEOUT_SECONDS = 5L;
    private final String source;
    private final MainPoster mainPoster;

    public AgentScheduler() {
        this(TAG);
    }

    public AgentScheduler(String source) {
        this(source, null);
    }

    AgentScheduler(String source, MainPoster mainPoster) {
        this.source = source == null || source.isEmpty() ? TAG : source;
        this.mainPoster =
                mainPoster != null
                        ? mainPoster
                        : new MainPoster() {
                            @Override
                            public boolean post(Runnable runnable) {
                                return new Handler(Looper.getMainLooper()).post(runnable);
                            }
                        };
    }

    private static synchronized long allocateTaskId() {
        return ++nextTaskId;
    }

    /** Retry decision returned by a RetryStep. */
    public enum Decision {
        RETRY,
        STOP
    }

    /** Terminal state reported after the worker can no longer execute a retry step. */
    public enum CompletionReason {
        STOPPED,
        EXHAUSTED,
        CANCELLED,
        FAILED
    }

    @FunctionalInterface
    public interface RetryStep {
        Decision step() throws Throwable;
    }

    public static final class RetryPolicy {
        public final int maxAttempts;
        public final long delayMs;

        public RetryPolicy(int maxAttempts, long delayMs) {
            this.maxAttempts = maxAttempts;
            this.delayMs = delayMs;
        }
    }

    public interface Task {
        /** Signal the task to stop. Idempotent. */
        void cancel();
    }

    /** Called synchronously before a retry worker is allowed to execute. */
    public interface TaskRegistration {
        void registered(Task task);
    }

    /** Runs on the retry worker after the task reaches a terminal state. */
    public interface RetryCompletion {
        void completed(Task task, CompletionReason reason);
    }

    interface MainPoster {
        boolean post(Runnable runnable);
    }

    /** Run step() with retries until STOP or the budget is spent. */
    public Task retry(final RetryPolicy policy, final RetryStep step) {
        return retry(policy, step, null, null);
    }

    /** Register ownership before starting the retry thread. */
    public Task retry(
            final RetryPolicy policy, final RetryStep step, final TaskRegistration registration) {
        return retry(policy, step, registration, null);
    }

    /**
     * Register ownership before starting the retry thread and report its exact terminal reason. The
     * completion callback receives the same handle passed to registration.
     */
    public Task retry(
            final RetryPolicy policy,
            final RetryStep step,
            final TaskRegistration registration,
            final RetryCompletion completion) {
        final long taskId = allocateTaskId();
        AgentDiagnostics.debug(
                source,
                "scheduler.retry",
                "scheduled",
                "task",
                taskId,
                "maxAttempts",
                policy.maxAttempts,
                "delayMs",
                policy.delayMs);
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicReference<Task> handleReference = new AtomicReference<>();
        final Thread t =
                new Thread(
                        new Runnable() {
                            public void run() {
                                int attempt = 0;
                                CompletionReason reason = CompletionReason.EXHAUSTED;
                                try {
                                    while (!cancelled.get() && attempt < policy.maxAttempts) {
                                        attempt++;
                                        Decision decision = step.step();
                                        AgentDiagnostics.debug(
                                                source,
                                                "scheduler.retry.attempt",
                                                decision == Decision.STOP ? "stop" : "retry",
                                                "task",
                                                taskId,
                                                "attempt",
                                                attempt);
                                        if (decision == Decision.STOP) {
                                            reason = CompletionReason.STOPPED;
                                            return;
                                        }
                                        if (attempt >= policy.maxAttempts) break;
                                        try {
                                            Thread.sleep(policy.delayMs);
                                        } catch (InterruptedException ie) {
                                            reason = CompletionReason.CANCELLED;
                                            Thread.currentThread().interrupt();
                                            return;
                                        }
                                    }
                                    if (cancelled.get()) reason = CompletionReason.CANCELLED;
                                } catch (Throwable tr) {
                                    reason = CompletionReason.FAILED;
                                    AgentContractFailures.rethrowIfFatal(tr);
                                    if (!cancelled.get()) {
                                        AgentDiagnostics.error(
                                                source,
                                                "scheduler.retry",
                                                "failed",
                                                "task",
                                                taskId,
                                                "attempt",
                                                attempt,
                                                "exception",
                                                AgentDiagnostics.failureClass(tr));
                                        AgentLog.error(source, "retry step threw: " + tr);
                                    }
                                } finally {
                                    if (completion != null) {
                                        try {
                                            completion.completed(handleReference.get(), reason);
                                        } catch (Throwable completionFailure) {
                                            AgentContractFailures.rethrowIfFatal(completionFailure);
                                            AgentDiagnostics.error(
                                                    source,
                                                    "scheduler.retry.completion",
                                                    "failed",
                                                    "task",
                                                    taskId,
                                                    "exception",
                                                    AgentDiagnostics.failureClass(
                                                            completionFailure));
                                            AgentLog.error(
                                                    source,
                                                    "retry completion threw: " + completionFailure);
                                        }
                                    }
                                }
                            }
                        },
                        "voboost-retry-" + taskId);
        t.setDaemon(true);
        final Task handle =
                new Task() {
                    public void cancel() {
                        cancelled.set(true);
                        t.interrupt();
                        AgentDiagnostics.debug(
                                source, "scheduler.retry", "cancelled", "task", taskId);
                    }
                };
        handleReference.set(handle);
        if (registration != null) registration.registered(handle);
        // Always start the worker after synchronous registration. A task
        // cancelled by registration must still publish its exact CANCELLED
        // completion so owners cannot retain a never-cleared handle.
        t.start();
        return handle;
    }

    /** Run a one-shot on a worker thread. */
    public Task submit(final Runnable r) {
        return submit(r, null, null);
    }

    /** Register one-shot ownership before its worker can run. */
    public Task submit(
            final Runnable r,
            final TaskRegistration registration,
            final RetryCompletion completion) {
        final long taskId = allocateTaskId();
        AgentDiagnostics.debug(source, "scheduler.submit", "scheduled", "task", taskId);
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicReference<Task> handleReference = new AtomicReference<>();
        final Thread t =
                new Thread(
                        new Runnable() {
                            public void run() {
                                CompletionReason reason = CompletionReason.CANCELLED;
                                try {
                                    if (!cancelled.get()) {
                                        AgentDiagnostics.debug(
                                                source,
                                                "scheduler.submit",
                                                "running",
                                                "task",
                                                taskId);
                                        r.run();
                                        reason =
                                                cancelled.get()
                                                        ? CompletionReason.CANCELLED
                                                        : CompletionReason.STOPPED;
                                        AgentDiagnostics.debug(
                                                source,
                                                "scheduler.submit",
                                                "complete",
                                                "task",
                                                taskId);
                                    }
                                } catch (Throwable tr) {
                                    reason = CompletionReason.FAILED;
                                    AgentContractFailures.rethrowIfFatal(tr);
                                    if (!cancelled.get()) {
                                        AgentDiagnostics.error(
                                                source,
                                                "scheduler.submit",
                                                "failed",
                                                "task",
                                                taskId,
                                                "exception",
                                                AgentDiagnostics.failureClass(tr));
                                        AgentLog.error(source, "submit threw: " + tr);
                                    }
                                } finally {
                                    if (completion != null) {
                                        try {
                                            completion.completed(handleReference.get(), reason);
                                        } catch (Throwable completionFailure) {
                                            AgentContractFailures.rethrowIfFatal(completionFailure);
                                            AgentDiagnostics.error(
                                                    source,
                                                    "scheduler.submit.completion",
                                                    "failed",
                                                    "task",
                                                    taskId,
                                                    "exception",
                                                    AgentDiagnostics.failureClass(
                                                            completionFailure));
                                            AgentLog.error(
                                                    source,
                                                    "submit completion threw: "
                                                            + completionFailure);
                                        }
                                    }
                                }
                            }
                        },
                        "voboost-submit-" + taskId);
        t.setDaemon(true);
        final Task handle =
                new Task() {
                    public void cancel() {
                        cancelled.set(true);
                        t.interrupt();
                        AgentDiagnostics.debug(
                                source, "scheduler.submit", "cancelled", "task", taskId);
                    }
                };
        handleReference.set(handle);
        if (registration != null) registration.registered(handle);
        t.start();
        return handle;
    }

    /** Run on the app's main thread and report whether the Looper accepted delivery. */
    public boolean runOnMainThread(Runnable r) {
        final long taskId = allocateTaskId();
        AgentDiagnostics.debug(source, "scheduler.main", "scheduled", "task", taskId);
        try {
            boolean posted =
                    mainPoster.post(
                            new Runnable() {
                                @Override
                                public void run() {
                                    AgentDiagnostics.debug(
                                            source, "scheduler.main", "running", "task", taskId);
                                    try {
                                        r.run();
                                        AgentDiagnostics.debug(
                                                source,
                                                "scheduler.main",
                                                "complete",
                                                "task",
                                                taskId);
                                    } catch (Throwable failure) {
                                        AgentContractFailures.rethrowIfFatal(failure);
                                        AgentDiagnostics.error(
                                                source,
                                                "scheduler.main",
                                                "failed",
                                                "task",
                                                taskId,
                                                "exception",
                                                AgentDiagnostics.failureClass(failure));
                                        if (failure instanceof RuntimeException) {
                                            throw (RuntimeException) failure;
                                        }
                                        if (failure instanceof Error) {
                                            throw (Error) failure;
                                        }
                                        throw new RuntimeException(failure);
                                    }
                                }
                            });
            if (!posted) {
                AgentDiagnostics.error(source, "scheduler.main", "post-rejected", "task", taskId);
            }
            return posted;
        } catch (Throwable t) {
            AgentContractFailures.rethrowIfFatal(t);
            AgentDiagnostics.error(
                    source,
                    "scheduler.main",
                    "post-failed",
                    "task",
                    taskId,
                    "exception",
                    AgentDiagnostics.failureClass(t));
            AgentLog.error(source, "runOnMainThread failed: " + t);
            return false;
        }
    }

    /** Run cleanup on the app main thread and synchronously propagate its result to the caller. */
    public void runOnMainThreadAndWait(final Runnable action) {
        if (action == null) throw new IllegalArgumentException("main-cleanup-action-required");
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
            return;
        }
        final CountDownLatch complete = new CountDownLatch(1);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        Handler handler = new Handler(Looper.getMainLooper());
        if (!handler.post(
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            action.run();
                        } catch (Throwable value) {
                            failure.set(value);
                            AgentContractFailures.rethrowIfFatal(value);
                        } finally {
                            complete.countDown();
                        }
                    }
                })) {
            throw new IllegalStateException("main-cleanup-dispatch-rejected");
        }
        try {
            if (!complete.await(MAIN_CLEANUP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("main-cleanup-timeout");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("main-cleanup-interrupted", interrupted);
        }
        Throwable value = failure.get();
        if (value instanceof RuntimeException) throw (RuntimeException) value;
        if (value instanceof Error) throw (Error) value;
        if (value != null) throw new IllegalStateException("main-cleanup-failed", value);
    }
}
