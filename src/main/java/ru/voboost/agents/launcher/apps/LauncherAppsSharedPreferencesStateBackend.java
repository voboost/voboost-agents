package ru.voboost.agents.launcher.apps;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import android.content.Context;
import android.content.SharedPreferences;

import ru.voboost.agents.*;

/** Synchronous SharedPreferences backend; commit false is a hard persistence failure. */
public final class LauncherAppsSharedPreferencesStateBackend implements LauncherAppsStateBackend {
    private final Context context;
    private final String preferencesName;
    private final SharedPreferences preferences;

    public LauncherAppsSharedPreferencesStateBackend(Context context, String preferencesName) {
        if (context == null || preferencesName == null || preferencesName.isEmpty()) {
            throw new IllegalArgumentException("state-preferences-required");
        }
        this.context = context;
        this.preferencesName = preferencesName;
        this.preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE);
    }

    @Override
    public String get(String key) {
        return preferences.getString(key, null);
    }

    @Override
    public Set<String> keys() {
        return new LinkedHashSet<>(preferences.getAll().keySet());
    }

    @Override
    public boolean update(Map<String, String> values, Set<String> removals) {
        SharedPreferences.Editor editor = preferences.edit();
        for (Map.Entry<String, String> value : values.entrySet()) {
            editor.putString(value.getKey(), value.getValue());
        }
        for (String removal : removals) editor.remove(removal);
        return editor.commit();
    }

    @Override
    public boolean deleteStore() {
        return context.deleteSharedPreferences(preferencesName);
    }
}
