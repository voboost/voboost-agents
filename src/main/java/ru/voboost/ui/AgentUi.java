package ru.voboost.ui;

import java.util.function.Consumer;

/**
 * UI facade bound to an agent context. The owner of every Show and every
 * Events subscription is the agent id.
 */
public interface AgentUi {
    Show show(String surface, String tab);

    Registration on(String owner, String key, Consumer<String> listener);

    /**
     * Facade for one agent: every {@link Show} built through it is owned by
     * {@code owner}, and {@link #on} ignores that parameter's temptation —
     * subscriptions are scoped by the explicit owner/key pair.
     */
    static AgentUi forOwner(String owner) {
        return new AgentUiImpl(owner);
    }
}
