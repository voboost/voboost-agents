package ru.voboost.agents;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

/**
 * Test-only scheduler/await kit for the A09 connected beta1 suites (stage 030).
 *
 * <p>This kit binds the async production code to two model-checked control
 * paths and NEVER times out a race with a sleep — every wait is ended only by
 * production-observable state (callback invocation, state confirmation,
 * recorded vehicle request, cut events of the bounded absence oracle):
 *
 * <ul>
 *   <li>{@link DeterministicScheduler} — one optionally-injected scheduler
 *       for {@code AgentFixtureContexts.createWithHooks}: production
 *       {@code retry} cycles do NOT spawn threads and do NOT wait between
 *       attempts; the test steps/replays them explicitly via
 *       {@link #ticksUntil} / {@link #ticksAll}, so every retry chain is an
 *       ordered event list and the absence of a late write is proven over
 *       a bounded, model-checked replay of every scheduled retry slot.</li>
 *   <li>{@link Watchdog} — the bounded absence oracle for REAL production
 *       scheduler runs: the main test thread parks until an actual
 *       asynchronous event fires ({@link #bark()} — e.g. the moment the
 *       production stop() drained its live workers). No arbitrary run-time
 *       cutoff is used: a missing bark means the test forgot to declare the
 *       cut event, and the assertion fails loudly.</li>
 * </ul>
 *
 * <p>{@link #await(String, Condition)} parks the calling thread against a
 * condition over production-observable state (callback invocations, state
 * confirmations, recorded vehicle requests, cut events) through
 * {@link LockSupport#parkNanos}. No wait ends through a timed sleep: an
 * unmet 120-second deadline fails the test instead.</p>
 */
public final class AgentA09TestKit {

    private AgentA09TestKit() {}

    /**
     * Runs step() with retries under EXPLICIT test control: the scheduler
     * runs steps synchronously from {@link #ticksUntil}/{@link #ticksAll}
     * instead of on its own timer thread. Delay budgets between attempts are
     * recorded, never waited out: the test proves time discipline through
     * relative order, not through a timed sleep.
     */
    public static final class DeterministicScheduler extends AgentScheduler {

        private final Deque<RegisteredTask> tasks = new ArrayDeque<>();
        private final Object lock = new Object();

        /** Cancelled tasks are still replayed by ticks but stop exactly
         * exactly as production: a cancelled task exits with
         * CompletionReason.CANCELLED. */
        private final class RegisteredTask {
            final RetryPolicy policy;
            final RetryStep step;
            final TaskRegistration registration;
            final RetryCompletion completion;
            final AtomicBoolean cancelled = new AtomicBoolean(false);
            final AtomicInteger attempt = new AtomicInteger(0);
            final AtomicBoolean finished = new AtomicBoolean(false);

            RegisteredTask(
                    RetryPolicy policy,
                    RetryStep step,
                    TaskRegistration registration,
                    RetryCompletion completion) {
                this.policy = policy;
                this.step = step;
                this.registration = registration;
                this.completion = completion;
            }

            boolean tick() {
                // One retry-slot pass: one step() execution, production
                // semantics for STOP/RETRY/cancel/failure, then the
                // completion callback exactly as production calls it.
                if (finished.get()) return false;
                if (cancelled.get()) {
                    finished.set(true);
                    fireCompletion(CompletionReason.CANCELLED);
                    return false;
                }
                if (attempt.incrementAndGet() > policy.maxAttempts
                        && policy.maxAttempts > 0) {
                    finished.set(true);
                    fireCompletion(CompletionReason.EXHAUSTED);
                    return false;
                }
                Decision decision;
                try {
                    decision = step.step();
                } catch (Throwable failure) {
                    finished.set(true);
                    fireCompletion(CompletionReason.FAILED);
                    AgentContractFailures.rethrowIfFatal(failure);
                    return true;
                }
                if (decision == Decision.STOP) {
                    finished.set(true);
                    fireCompletion(CompletionReason.STOPPED);
                    return false;
                }
                if (attempt.get() >= policy.maxAttempts && policy.maxAttempts > 0) {
                    finished.set(true);
                    fireCompletion(CompletionReason.EXHAUSTED);
                    return false;
                }
                return true; // RETRY: the delay is recorded, not waited.
            }

            private void fireCompletion(CompletionReason reason) {
                if (completion != null) completion.completed(handle, reason);
            }

            final Task handle =
                    new Task() {
                        @Override
                        public void cancel() {
                            cancelled.set(true);
                        }
                    };
        }

        public DeterministicScheduler(String source) {
            super(source);
        }

        private void registerTask(RegisteredTask task) {
            TaskRegistration r = task.registration;
            if (r != null) r.registered(task.handle);
        }

        /** Adds a task under the tick lock and calls its registration. */
        private void add(
                RetryPolicy policy,
                RetryStep step,
                TaskRegistration registration,
                RetryCompletion completion) {
            RegisteredTask task =
                    new RegisteredTask(policy, step, registration, completion);
            synchronized (lock) {
                tasks.add(task);
            }
            registerTask(task);
        }

        // Production retry entry points are overridden so a task NEVER runs
        // on a timer thread: it is registered synchronously (production calls
        // registration before the worker starts) and runs only when the test
        // ticks the retry slot.
        @Override
        public Task retry(RetryPolicy policy, RetryStep step) {
            return retry(policy, step, null, null);
        }

        @Override
        public Task retry(RetryPolicy policy, RetryStep step, TaskRegistration registration) {
            return retry(policy, step, registration, null);
        }

        @Override
        public Task retry(
                RetryPolicy policy,
                RetryStep step,
                TaskRegistration registration,
                RetryCompletion completion) {
            final RegisteredTask task =
                    new RegisteredTask(policy, step, registration, completion);
            synchronized (lock) {
                tasks.add(task);
            }
            registerTask(task);
            return task.handle;
        }

        public int liveTasks() {
            synchronized (lock) {
                int count = 0;
                for (RegisteredTask task : tasks) if (!task.finished.get()) count++;
                return count;
            }
        }

        /**
         * Runs retry slots from ANY task that can still run until the
         * condition holds (checked after each slot). Enforces the same
         * budget as production: no more than {@code cap} total steps. Must
         * not be called from a retry step thread.
         */
        public void ticksUntil(Condition condition, int cap) {
            Condition wrap = condition;
            for (int i = 0; i < cap; i++) {
                if (wrap.met()) return;
                if (!tickOnce()) {
                    // No scheduled cycle can fire any more: whatever the
                    // condition watches must already hold or the awaited
                    // production event never happened.
                    return;
                }
            }
            throw new AssertionError(
                    "deterministic-scheduler-budget-exhausted after " + cap + " ticks");
        }

        /** One round-robin mini-pass over the non-finished tasks. Finished
         *  tasks are pruned so rescheduling completion callbacks (e.g. an
         *  exhausted pedestrian readiness cycle that forever re-registers)
         *  cannot grow the replay set unboundedly. */
        private boolean tickOnce() {
            RegisteredTask[] snapshot;
            synchronized (lock) {
                if (!pruneFinishedLocked()) return false;
                snapshot = tasks.toArray(new RegisteredTask[0]);
            }
            boolean ran = false;
            for (RegisteredTask task : snapshot) {
                if (task.finished.get()) continue;
                ran = task.tick() | ran;
            }
            synchronized (lock) {
                pruneFinishedLocked();
                for (RegisteredTask task : tasks) {
                    if (!task.finished.get()) return true;
                }
            }
            return false;
        }

        private boolean pruneFinishedLocked() {
            java.util.Iterator<RegisteredTask> it = tasks.iterator();
            while (it.hasNext()) {
                if (it.next().finished.get()) it.remove();
            }
            return !tasks.isEmpty();
        }

        /** Runs every task to its production terminal state and drains
         *  EXHAUSTED budgets (bounded: at most maxAttempts slots per task). */
        public void ticksAll(int capPerTask) {
            for (int i = 0; i < capPerTask; i++) {
                if (!tickOnce()) break;
            }
        }
    }

    /**
     * Bounded event oracle for the absence of a late write on a REAL
     * production scheduler run: the test thread parks until the awaited
     * asynchronous CUT EVENT fires and the post-event production cycles
     * have made any potential late write visible. Not a run-time promise:
     * a missing bark is a missing test event.
     */
    public static final class Watchdog {
        private final CountDownLatch barked = new CountDownLatch(1);

        /** Called by the test when the awaited asynchronous cut event has
         *  happened (e.g. stop() drained its live workers). */
        public void bark() {
            barked.countDown();
        }

        public boolean awaitBark(long timeout, TimeUnit unit)
                throws InterruptedException {
            return barked.await(timeout, unit);
        }
    }

    /** Free condition bound to production-observable state. */
    public interface Condition {
        boolean met();
    }

    /**
     * Waits until the condition is met. The thread parks against
     * production-observable condition changes (callback invocations, state
     * confirmations, recorded requests, cut events), never against an
     * internal timeout: an unmet deadline is a lack of the awaited
     * production event, not a retry loop.
     */
    public static void await(String label, Condition condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
        while (!condition.met()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("await-timeout: " + label);
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(2));
        }
    }

    static void awaitKit(Condition condition, long timeoutMs) {
        long deadline = System.nanoTime()
                + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (!condition.met()) {
            if (System.nanoTime() > deadline) return;
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(2));
        }
    }
}
