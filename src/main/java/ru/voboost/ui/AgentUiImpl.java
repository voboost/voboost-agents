package ru.voboost.ui;

import java.util.function.Consumer;

/** Package-private facade impl: the Show constructor stays package-private. */
final class AgentUiImpl implements AgentUi {
    private final String owner;

    AgentUiImpl(String owner) {
        this.owner = owner;
    }

    @Override
    public Show show(String surface, String tab) {
        return new Show(owner, surface, tab);
    }

    @Override
    public Registration on(String owner, String key, Consumer<String> listener) {
        return Events.get().on(owner, key, listener);
    }
}
