package ru.voboost.agents.launcher.apps;

import org.json.JSONObject;

/** Complete current desired slice for launcher lifecycle fixtures. */
final class LauncherAppsConfigFixtures {
    private LauncherAppsConfigFixtures() {}

    static JSONObject enabled() {
        try {
            return new JSONObject("{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{}}");
        } catch (org.json.JSONException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
