package ru.voboost.ui;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Reverse flow from real user interactions with OEM widgets to customers.
 * Emitted ONLY from OEM listener callbacks (composer roles); render passes
 * never emit — the guard against render/event cycles.
 */
public final class Events {
    private static final Events INSTANCE = new Events();

    private final List<BoundListener> listeners = new CopyOnWriteArrayList<>();

    public static Events get() {
        return INSTANCE;
    }

    private Events() {}

    public Registration on(String owner, String key, final Consumer<String> listener) {
        final BoundListener bound = new BoundListener(owner, key, listener);
        listeners.add(bound);
        return new Registration() {
            @Override
            public void close() {
                listeners.remove(bound);
            }
        };
    }

    /**
     * Emitter for the family executor (Composer roles) ONLY, from real OEM
     * widget listener callbacks. Render passes must never emit — this is the
     * guard against render/event cycles.
     */
    public void emit(String owner, String key, String value) {
        for (BoundListener bound : listeners) {
            if (bound.owner.equals(owner) && bound.key.equals(key)) {
                bound.listener.accept(value);
            }
        }
    }

    private static final class BoundListener {
        private final String owner;
        private final String key;
        private final Consumer<String> listener;

        BoundListener(String owner, String key, Consumer<String> listener) {
            this.owner = owner;
            this.key = key;
            this.listener = listener;
        }
    }
}
