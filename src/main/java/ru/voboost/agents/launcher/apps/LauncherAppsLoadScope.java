package ru.voboost.agents.launcher.apps;

import ru.voboost.agents.*;

/** Nested thread-confined OEM load scope with exact previous-value restoration. */
public final class LauncherAppsLoadScope {
    public interface ScopedCall<T> {
        T run() throws Throwable;
    }

    private final ThreadLocal<LauncherAppsSnapshot> current = new ThreadLocal<>();

    public LauncherAppsSnapshot current() {
        return current.get();
    }

    public <T> T call(LauncherAppsSnapshot snapshot, ScopedCall<T> operation) throws Throwable {
        if (snapshot == null || operation == null) {
            throw new IllegalArgumentException("load-scope-input-required");
        }
        LauncherAppsSnapshot previous = current.get();
        current.set(snapshot);
        try {
            return operation.run();
        } finally {
            if (previous == null) current.remove();
            else current.set(previous);
        }
    }
}
