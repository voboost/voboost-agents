package ru.voboost.agents;

import java.util.HashMap;
import java.util.Map;

/**
 * Shared bounded fault budget: N strikes per key, then permanently tripped.
 * Used by the runtime controller (restart-after-failure) and the executor
 * starter alike, so no lifecycle path restarts a broken component forever.
 * Thread-safe; callers synchronize only on their own lifecycle transitions.
 */
public final class AgentFaultBudget {
    /** Default strike allowance per key. */
    public static final int DEFAULT_MAX_STRIKES = 3;

    private final int maxStrikes;
    private final Map<String, Integer> strikes = new HashMap<>();

    public AgentFaultBudget() {
        this(DEFAULT_MAX_STRIKES);
    }

    public AgentFaultBudget(int maxStrikes) {
        if (maxStrikes < 1) {
            throw new IllegalArgumentException("fault-budget-max-strikes-required");
        }
        this.maxStrikes = maxStrikes;
    }

    /**
     * Records one failure for the key and reports whether the budget still
     * allows another attempt.
     */
    public synchronized boolean strike(String key) {
        Integer current = strikes.get(key);
        int next = (current == null ? 0 : current) + 1;
        strikes.put(key, next);
        return next < maxStrikes;
    }

    /** True when the key has exhausted its budget. */
    public synchronized boolean tripped(String key) {
        Integer current = strikes.get(key);
        return current != null && current >= maxStrikes;
    }

    /** Clears the budget of one key (successful start/restart). */
    public synchronized void clear(String key) {
        strikes.remove(key);
    }

    public synchronized int maxStrikes() {
        return maxStrikes;
    }
}
