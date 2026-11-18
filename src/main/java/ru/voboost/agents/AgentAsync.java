package ru.voboost.agents;

/** Agent lifecycle whose readiness completes after {@link #startAsync} returns. */
public interface AgentAsync extends Agent {
    /** Begin asynchronous startup for one fenced lifecycle generation. */
    AgentStartHandle startAsync(
            AgentContext context, long lifecycleGeneration, AgentReadinessCallback callback)
            throws Throwable;

    /** Explicit opt-in for multi-phase startup; readiness remains pending during updates. */
    default boolean acceptsConfigDuringStartup() {
        return false;
    }

    /** Async agents must be started by the versioned runtime controller. */
    @Override
    default void start(AgentContext context) {
        throw new UnsupportedOperationException("async agent requires startAsync");
    }
}
