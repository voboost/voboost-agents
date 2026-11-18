package ru.voboost.agents.launcher.apps;

import java.util.Map;
import java.util.Set;

import ru.voboost.agents.*;

/** Atomic string-key backend for process-private launcher ownership state. */
public interface LauncherAppsStateBackend {
    String get(String key);

    Set<String> keys();

    boolean update(Map<String, String> values, Set<String> removals);

    boolean deleteStore();
}
