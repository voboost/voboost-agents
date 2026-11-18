package ru.voboost.agents.launcher.apps;

import java.util.IdentityHashMap;

/** Bounded identities for zero-resource beans, independent of binding behavior. */
final class LauncherAppsUnmanagedEvidence {
    private final IdentityHashMap<Object, Boolean> observed = new IdentityHashMap<>();
    private long generation = Long.MIN_VALUE;

    synchronized boolean claim(Object bean, long currentGeneration) {
        if (generation != currentGeneration) {
            generation = currentGeneration;
            observed.clear();
        }
        if (bean == null || observed.containsKey(bean) || observed.size() >= 16) return false;
        observed.put(bean, Boolean.TRUE);
        return true;
    }
}
