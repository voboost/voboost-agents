package ru.voboost.agents;

import android.content.ComponentName;
import android.os.Bundle;

/**
 * Process executor contract (catalog kind {@code executor}): unlike an
 * {@link Agent}, an executor is not plan-gated — the native bootstrap loads
 * it whenever its target process is injected and {@link AgentEntry} starts it
 * once per process lifetime BEFORE the first desired-snapshot reconcile,
 * outside the reconcile cycle. Executors materialize host functionality for
 * customer agents (e.g. the Qinggan UI family) and fail closed: an executor
 * whose seams do not resolve stays inert and never touches a foreign UI.
 */
public interface AgentExecutor {
    /**
     * Starts the executor for this process. Must be idempotent per instance
     * and must never throw for contract-mismatch reasons — a foreign host
     * contract reads as "inert", not as a failure.
     */
    void start(AgentContext context);

    /** Stops the executor; never throws. */
    void stop();

    /** Optional UI-only state for this executor's own Activity restart. */
    default Bundle captureRestartState(ComponentName target) {
        return null;
    }

    static String restartStateKey(String executorId) {
        return "ru.voboost.executor.restart." + executorId;
    }
}
