package ru.voboost.agents.launcher.apps;

import java.util.HashSet;
import java.util.Set;

import ru.voboost.agents.AgentDiagnostics;

/** Bounded first factory decision. A stale generation cannot reset current claims. */
final class LauncherAppsFirstProjectionEvidence {
    interface Sink {
        void first(
                String packageName,
                int screen,
                long generation,
                boolean ready,
                boolean emitted,
                String outcome);
    }

    private final Sink sink;
    private long generation = -1;
    private final Set<String> seen = new HashSet<>();

    LauncherAppsFirstProjectionEvidence() {
        this(
                new Sink() {
                    @Override
                    public void first(
                            String pkg,
                            int screen,
                            long generation,
                            boolean ready,
                            boolean emitted,
                            String outcome) {
                        AgentDiagnostics.info(
                                "launcher-apps",
                                "icon.first-projection",
                                outcome,
                                "package_name",
                                pkg,
                                "screen",
                                screen,
                                "generation",
                                generation,
                                "icon_ready",
                                ready,
                                "bean_emitted",
                                emitted);
                    }
                });
    }

    LauncherAppsFirstProjectionEvidence(Sink sink) {
        if (sink == null) throw new IllegalArgumentException("projection-evidence-sink-required");
        this.sink = sink;
    }

    synchronized boolean claim(LauncherAppsSnapshot current, String pkg, int screen) {
        if (current == null
                || current.catalog().get(pkg) == null
                || !current.ownsToken(screen, pkg)
                || current.generation() < generation) return false;
        if (current.generation() > generation) {
            generation = current.generation();
            seen.clear();
        }
        return seen.add(screen + ":" + pkg);
    }

    void report(
            String pkg,
            int screen,
            long generation,
            boolean ready,
            boolean emitted,
            String outcome) {
        sink.first(pkg, screen, generation, ready, emitted, outcome);
    }
}
