package ru.voboost.agents;

/** Cancellation handle returned by asynchronous agent startup. */
public interface AgentStartHandle {
    AgentStartHandle NONE =
            new AgentStartHandle() {
                @Override
                public void cancel() {}
            };

    /** Cancel pending startup work. Implementations must be idempotent. */
    void cancel();
}
