package ru.voboost.agents.keyboard;

import java.util.concurrent.atomic.AtomicInteger;

import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentScheduler;

/** Initialize OEM lazy UI singletons on the main Looper without waiting from a worker. */
public final class KeyboardMainThreadReadiness {
    private static final int IDLE = 0;
    private static final int QUEUED = 1;
    private static final int RUNNING = 2;
    private static final int READY = 3;
    private static final int FAILED = 4;
    private static final int CLOSED = 5;
    private final AtomicInteger state = new AtomicInteger(IDLE);
    private volatile Throwable failure;

    public void probe(AgentScheduler scheduler, final Runnable action) {
        int current = state.get();
        if (current == READY) return;
        if (current == FAILED) {
            Throwable value = failure;
            AgentContractFailures.rethrowIfFatal(value);
            if (value instanceof RuntimeException) throw (RuntimeException) value;
            if (value instanceof Error) throw (Error) value;
            throw new IllegalStateException("keyboard-main-readiness-failed", value);
        }
        if (current == IDLE && state.compareAndSet(IDLE, QUEUED)) {
            boolean accepted =
                    scheduler.runOnMainThread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    if (!state.compareAndSet(QUEUED, RUNNING)) return;
                                    try {
                                        action.run();
                                        state.compareAndSet(RUNNING, READY);
                                    } catch (
                                            KeyboardContractRuntime.ReadinessUnavailableException
                                                    pending) {
                                        state.compareAndSet(RUNNING, IDLE);
                                    } catch (Throwable value) {
                                        failure = value;
                                        state.compareAndSet(RUNNING, FAILED);
                                        AgentContractFailures.rethrowIfFatal(value);
                                    }
                                }
                            });
            if (!accepted) {
                failure = new IllegalStateException("keyboard-main-readiness-dispatch-rejected");
                state.compareAndSet(QUEUED, FAILED);
            }
        }
        // The retry worker never waits for a runnable queued behind a main-thread stop().
        throw new KeyboardContractRuntime.ReadinessUnavailableException(
                "keyboard-main-readiness-pending");
    }

    /** Nonblocking cancellation also fences a queued runnable and late completion. */
    public void close() {
        state.set(CLOSED);
    }
}
