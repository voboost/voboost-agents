package ru.voboost.agents.launcher.apps;

import ru.voboost.agents.*;

/** Stable fail-closed reason produced by the launcher configuration boundary. */
public final class LauncherAppsConfigException extends IllegalArgumentException {
    private final String reason;

    LauncherAppsConfigException(String reason) {
        super(reason);
        this.reason = reason;
    }

    LauncherAppsConfigException(String reason, Throwable cause) {
        super(reason, cause);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
