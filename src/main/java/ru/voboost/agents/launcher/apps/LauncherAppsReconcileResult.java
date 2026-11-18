package ru.voboost.agents.launcher.apps;

import org.json.JSONObject;

/** Typed reconciliation outcome; readiness requires a successfully projected OEM view. */
final class LauncherAppsReconcileResult {
    private final JSONObject details;
    private final boolean projectionReady;

    LauncherAppsReconcileResult(JSONObject details, boolean projectionReady) {
        if (details == null) throw new IllegalArgumentException("reconcile-details-required");
        this.details = details;
        this.projectionReady = projectionReady;
    }

    JSONObject details() {
        return details;
    }

    boolean projectionReady() {
        return projectionReady;
    }
}
