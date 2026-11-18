package ru.voboost.agents.launcher.apps;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import ru.voboost.agents.*;

/** Thread-safe monotonic package-event generation accumulator. */
public final class LauncherAppsPackageLifecycleGeneration {
    public enum Event {
        ADDED,
        REMOVED,
        CHANGED,
        REPLACED,
        FULLY_REMOVED
    }

    public static final class Request {
        private final long generation;
        private final Set<String> invalidatedPackages;

        Request(long generation, Set<String> invalidatedPackages) {
            this.generation = generation;
            this.invalidatedPackages =
                    Collections.unmodifiableSet(new LinkedHashSet<String>(invalidatedPackages));
        }

        public long generation() {
            return generation;
        }

        public Set<String> invalidatedPackages() {
            return invalidatedPackages;
        }
    }

    private long requestedGeneration;
    private final Set<String> invalidatedPackages = new LinkedHashSet<>();

    public LauncherAppsPackageLifecycleGeneration(long initialGeneration) {
        if (initialGeneration < 0) throw new IllegalArgumentException("invalid-generation");
        requestedGeneration = initialGeneration;
    }

    public synchronized Request request(String packageName, Event event, boolean replacing) {
        if (packageName == null || packageName.isEmpty() || event == null) return null;
        if (event == Event.REMOVED && replacing) return null;
        requestedGeneration++;
        invalidatedPackages.add(packageName);
        return new Request(requestedGeneration, invalidatedPackages);
    }

    public synchronized Request snapshotAndClear() {
        Request request = new Request(requestedGeneration, invalidatedPackages);
        invalidatedPackages.clear();
        return request;
    }

    public synchronized long requestedGeneration() {
        return requestedGeneration;
    }
}
