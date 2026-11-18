package ru.voboost.agents;

/**
 * Agent lifecycle. The runtime calls {@link #start} once per agent when the
 * process is injected; {@link #stop} is idempotent and the runtime calls it on
 * re-initialization. Agents own teardown of hooks, observers, and scheduled
 * tasks they create. {@link #onConfigChanged} receives live slice updates for
 * agents that are already started.
 */
public interface Agent {
    /** Unknown teardown safety requires a fresh process, before invoking {@link #stop}. */
    default AgentStopMode stopMode() {
        return AgentStopMode.RESTART_PROCESS;
    }

    /** Put up hooks / start background cycles. Throws are caught per-agent. */
    void start(AgentContext ctx) throws Throwable;

    /** Live-update without re-injection for an already-started agent. */
    default void onConfigChanged(AgentConfig cfg) {}

    /** Idempotent teardown of state owned by this agent. */
    default void stop() {}
}
