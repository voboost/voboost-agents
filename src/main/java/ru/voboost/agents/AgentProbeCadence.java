package ru.voboost.agents;

/**
 * Bounded emission of one diagnostic stream of one agent process: the first {@code burst}
 * calls pass at once, a later one at most once per {@code intervalNs}. The caller supplies
 * the monotonic time, so a regression can drive a long stream without sleeping.
 */
final class AgentProbeCadence {
    private final int burst;
    private final long intervalNs;
    private int emitted;
    private long nextAt;

    AgentProbeCadence(int burst, long intervalNs) {
        if (burst < 0 || intervalNs <= 0)
            throw new IllegalArgumentException("probe-cadence-invalid");
        this.burst = burst;
        this.intervalNs = intervalNs;
    }

    /** The first {@code burst} calls pass at once; a later one waits for the interval. */
    boolean admit(long nowNs) {
        if (emitted >= burst && nowNs < nextAt) return false;
        nextAt = nowNs + intervalNs;
        if (emitted < Integer.MAX_VALUE) emitted++;
        return true;
    }
}
