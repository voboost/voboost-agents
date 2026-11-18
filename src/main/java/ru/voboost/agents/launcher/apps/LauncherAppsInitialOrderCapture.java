package ru.voboost.agents.launcher.apps;

import java.util.List;

import ru.voboost.agents.*;

/** Captures OEM initial order without substituting any pre-known subtype list. */
public final class LauncherAppsInitialOrderCapture {
    public interface PassthroughProbe {
        List<String> loadPassthroughAndReadObservedTokens() throws Throwable;
    }

    public LauncherAppsOrder capture(String persistedOrder, PassthroughProbe probe)
            throws Throwable {
        if (persistedOrder != null && !persistedOrder.isEmpty()) {
            return LauncherAppsOrder.parse(persistedOrder);
        }
        if (probe == null) throw new IllegalArgumentException("passthrough-probe-required");
        List<String> observed = probe.loadPassthroughAndReadObservedTokens();
        return LauncherAppsOrder.of(observed);
    }
}
