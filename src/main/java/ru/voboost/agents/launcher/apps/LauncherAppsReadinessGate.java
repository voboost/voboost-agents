package ru.voboost.agents.launcher.apps;

/** Publishes readiness once, after a current reconciliation has a visible projection. */
final class LauncherAppsReadinessGate {
    private boolean published;

    synchronized boolean accept(LauncherAppsReconcileResult result, boolean currentGeneration) {
        if (published || result == null || !result.projectionReady() || !currentGeneration) {
            return false;
        }
        published = true;
        return true;
    }
}
