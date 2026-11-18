package ru.voboost.agents.launcher.apps;

import java.util.HashSet;
import java.util.Set;

import ru.voboost.agents.AgentDiagnostics;

/** First non-null managed bean returned per surface; deferred attempts do not publish. */
final class LauncherAppsFirstEmittedEvidence {
    interface Sink {
        void first(String pkg, int screen, long generation, boolean ready, long at);
    }

    private final Sink sink;
    private long generation = -1;
    private final Set<String> seen = new HashSet<>();

    LauncherAppsFirstEmittedEvidence() {
        this(
                new Sink() {
                    @Override
                    public void first(
                            String pkg, int screen, long generation, boolean ready, long at) {
                        AgentDiagnostics.info(
                                "launcher-apps",
                                "icon.first-emitted",
                                "emitted",
                                "package_name",
                                pkg,
                                "screen",
                                screen,
                                "generation",
                                generation,
                                "icon_ready",
                                ready,
                                "at_boot_ms",
                                at);
                    }
                });
    }

    LauncherAppsFirstEmittedEvidence(Sink sink) {
        this.sink = sink;
    }

    synchronized boolean claim(LauncherAppsSnapshot current, String pkg, int screen) {
        if (current == null
                || !current.ownsToken(screen, pkg)
                || current.catalog().get(pkg) == null
                || current.generation() < generation) return false;
        if (current.generation() > generation) {
            generation = current.generation();
            java.util.Iterator<String> retained = seen.iterator();
            while (retained.hasNext()) {
                String key = retained.next();
                if (current.catalog().get(key.substring(key.indexOf(':') + 1)) == null)
                    retained.remove();
            }
        }
        return seen.add(screen + ":" + pkg);
    }

    static long bootTime() {
        try {
            return android.os.SystemClock.elapsedRealtime();
        } catch (Throwable failure) {
            ru.voboost.agents.AgentContractFailures.rethrowIfFatal(failure);
            return -1; // Unavailable diagnostic clock never changes functional publication.
        }
    }

    void report(String pkg, int screen, long generation, boolean ready) {
        sink.first(pkg, screen, generation, ready, bootTime());
    }
}
