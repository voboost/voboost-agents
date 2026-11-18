package ru.voboost.agents.launcher.apps;

import java.util.HashSet;
import java.util.Set;

import ru.voboost.agents.AgentDiagnostics;

/** Claim before metadata calls. Sink stays outside the short claim lock. */
final class LauncherAppsFirstBindEvidence {
    interface Sink {
        void first(String pkg, int screen, long generation, String outcome);
    }

    private final Sink sink;
    private long generation = -1;
    private final Set<String> seen = new HashSet<>();

    LauncherAppsFirstBindEvidence() {
        this(
                new Sink() {
                    @Override
                    public void first(String pkg, int screen, long generation, String outcome) {
                        AgentDiagnostics.info(
                                "launcher-apps",
                                "item.first-bind",
                                outcome,
                                "package_name",
                                pkg,
                                "screen",
                                screen,
                                "generation",
                                generation,
                                "at_boot_ms",
                                LauncherAppsFirstEmittedEvidence.bootTime());
                    }
                });
    }

    LauncherAppsFirstBindEvidence(Sink sink) {
        this.sink = sink;
    }

    synchronized boolean claim(String pkg, int screen, long currentGeneration) {
        if (currentGeneration < generation) return false;
        if (currentGeneration > generation) {
            generation = currentGeneration;
            seen.clear();
        }
        return seen.add(screen + ":" + pkg);
    }

    void report(String pkg, int screen, long generation, String outcome) {
        sink.first(pkg, screen, generation, outcome);
    }
}
