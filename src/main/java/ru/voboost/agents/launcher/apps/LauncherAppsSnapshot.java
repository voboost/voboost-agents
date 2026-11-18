package ru.voboost.agents.launcher.apps;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import ru.voboost.agents.*;

/** Immutable generation-scoped package catalog and owned-token projection. */
public final class LauncherAppsSnapshot {
    private final long generation;
    private final LauncherAppsInstalledAppCatalog catalog;
    private final Map<Integer, Set<String>> ownedTokensByScreen;

    public LauncherAppsSnapshot(
            long generation,
            LauncherAppsInstalledAppCatalog catalog,
            Map<Integer, Set<String>> ownedTokensByScreen) {
        if (generation < 0 || catalog == null || ownedTokensByScreen == null) {
            throw new IllegalArgumentException("launcher-snapshot-input-required");
        }
        this.generation = generation;
        this.catalog = catalog;
        Map<Integer, Set<String>> copied = new HashMap<>();
        for (Map.Entry<Integer, Set<String>> entry : ownedTokensByScreen.entrySet()) {
            if (entry.getKey() == null || entry.getKey() < 0 || entry.getValue() == null) {
                throw new IllegalArgumentException("invalid-owned-token-screen");
            }
            copied.put(
                    entry.getKey(),
                    Collections.unmodifiableSet(new LinkedHashSet<String>(entry.getValue())));
        }
        this.ownedTokensByScreen = Collections.unmodifiableMap(copied);
    }

    public long generation() {
        return generation;
    }

    public LauncherAppsInstalledAppCatalog catalog() {
        return catalog;
    }

    public boolean ownsToken(int screenId, String token) {
        Set<String> tokens = ownedTokensByScreen.get(screenId);
        return tokens != null && tokens.contains(token);
    }

    public Set<String> ownedTokens(int screenId) {
        Set<String> tokens = ownedTokensByScreen.get(screenId);
        return tokens == null ? Collections.<String>emptySet() : tokens;
    }
}
