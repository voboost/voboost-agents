package ru.voboost.agents;

/** One owner/lifecycle's diagnostic state; never gates actions, checks or publications. */
public final class AgentDiagnosticTransition {
    private String state;
    private String reason;
    private boolean observed;
    private long generation;

    public synchronized boolean changed(String nextState, String nextReason) {
        return changed(nextState, nextReason, Long.MIN_VALUE);
    }

    public synchronized boolean changed(String nextState, String nextReason, long nextGeneration) {
        if (observed
                && generation == nextGeneration
                && equal(state, nextState)
                && equal(reason, nextReason)) return false;
        state = nextState;
        reason = nextReason;
        generation = nextGeneration;
        observed = true;
        return true;
    }

    public synchronized void reset() {
        observed = false;
        state = null;
        reason = null;
    }

    private static boolean equal(String first, String second) {
        return first == null ? second == null : first.equals(second);
    }
}
