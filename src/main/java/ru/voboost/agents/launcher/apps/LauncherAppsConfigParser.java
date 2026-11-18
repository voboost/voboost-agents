package ru.voboost.agents.launcher.apps;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import org.json.JSONObject;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentJsonValidator;

/** Strict atomic parser for the complete current launcher-agent slice. */
public final class LauncherAppsConfigParser {
    public static final int SCHEMA_VERSION = 2;
    public static final int MAX_CONFIG_BYTES = 64 * 1024;
    public static final int MAX_PREFERENCES = 256;

    private static final Set<String> FIELDS =
            new HashSet<>(
                    Arrays.asList(
                            "schemaVersion",
                            "enabled",
                            "itemVisibility",
                            "densityDpi",
                            "appPreferences",
                            "originalBindings",
                            "i18nRuEnabled"));

    private LauncherAppsConfigParser() {}

    public static LauncherAppsConfig parse(AgentConfig config) {
        if (config == null || !config.enabled()) {
            throw new LauncherAppsConfigException("configuration-required");
        }
        return parse(config.raw());
    }

    public static LauncherAppsConfig parse(String raw) {
        if (raw == null) throw new LauncherAppsConfigException("configuration-required");
        if (raw.getBytes(StandardCharsets.UTF_8).length > MAX_CONFIG_BYTES) {
            throw new LauncherAppsConfigException("launcher-config-too-large");
        }

        final JSONObject root;
        try {
            AgentJsonValidator.validate(raw);
            root = new JSONObject(raw);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            throw new LauncherAppsConfigException("invalid-launcher-config", failure);
        }

        Set<String> keys = keys(root);
        if (!FIELDS.containsAll(keys)) {
            throw new LauncherAppsConfigException("invalid-launcher-config-fields");
        }

        final Object schema;
        try {
            schema = root.opt("schemaVersion");
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            throw new LauncherAppsConfigException("configuration-required", failure);
        }

        if (schema == null) throw new LauncherAppsConfigException("configuration-required");
        if (!(schema instanceof Integer)) {
            throw new LauncherAppsConfigException("invalid-launcher-config-schema");
        }
        if (((Integer) schema) != SCHEMA_VERSION) {
            throw new LauncherAppsConfigException("unsupported-config-schema");
        }
        if (!(root.opt("enabled") instanceof Boolean)) {
            throw new LauncherAppsConfigException("invalid-launcher-enabled");
        }
        if (root.has("i18nRuEnabled") && !(root.opt("i18nRuEnabled") instanceof Boolean))
            throw new LauncherAppsConfigException("invalid-launcher-locale-enablement");
        Object rawVisibility = root.opt("itemVisibility");
        if (!(rawVisibility instanceof JSONObject)) {
            throw new LauncherAppsConfigException("invalid-launcher-visibility");
        }
        JSONObject visibility = (JSONObject) rawVisibility;
        Map<String, Boolean> values = new java.util.LinkedHashMap<>();
        Iterator<String> identities = visibility.keys();
        while (identities.hasNext()) {
            String identity = identities.next();
            Object value = visibility.opt(identity);
            if (!(value instanceof Boolean)) {
                throw new LauncherAppsConfigException("invalid-launcher-visibility");
            }
            try {
                LauncherAppsIdentity.validate(identity);
            } catch (IllegalArgumentException failure) {
                throw new LauncherAppsConfigException("invalid-launcher-identity", failure);
            }
            values.put(identity, (Boolean) value);
            if (values.size() > 256) {
                throw new LauncherAppsConfigException("launcher-visibility-too-large");
            }
        }

        LauncherAppsConfig.Density globalDensity = LauncherAppsConfig.Density.DPI_160;
        Object rawDensity = root.opt("densityDpi");
        if (rawDensity != null) {
            if (!(rawDensity instanceof Integer)) {
                throw new LauncherAppsConfigException("invalid-launcher-density");
            }
            try {
                globalDensity = LauncherAppsConfig.Density.fromDpi((Integer) rawDensity);
            } catch (IllegalArgumentException failure) {
                throw new LauncherAppsConfigException("invalid-launcher-density", failure);
            }
            if (globalDensity == LauncherAppsConfig.Density.INHERIT) {
                throw new LauncherAppsConfigException("invalid-launcher-density");
            }
        }

        Map<String, LauncherAppsConfig.AppPreference> preferences = new java.util.LinkedHashMap<>();
        Object rawPreferences = root.opt("appPreferences");
        if (rawPreferences != null) {
            if (!(rawPreferences instanceof JSONObject)) {
                throw new LauncherAppsConfigException("invalid-launcher-preferences");
            }
            JSONObject preferencesJson = (JSONObject) rawPreferences;
            Iterator<String> prefIdentities = preferencesJson.keys();
            while (prefIdentities.hasNext()) {
                String identity = prefIdentities.next();
                try {
                    LauncherAppsIdentity.validate(identity);
                } catch (IllegalArgumentException failure) {
                    throw new LauncherAppsConfigException("invalid-launcher-identity", failure);
                }
                Object rawPreference = preferencesJson.opt(identity);
                if (!(rawPreference instanceof JSONObject)) {
                    throw new LauncherAppsConfigException("invalid-launcher-preference");
                }
                JSONObject preferenceJson = (JSONObject) rawPreference;
                preferences.put(identity, parsePreference(preferenceJson));
                if (preferences.size() > MAX_PREFERENCES) {
                    throw new LauncherAppsConfigException("launcher-preferences-too-large");
                }
            }
        }

        Map<String, String> bindings = new java.util.LinkedHashMap<>();
        Object rawBindings = root.opt("originalBindings");
        if (rawBindings != null) {
            if (!(rawBindings instanceof JSONObject))
                throw new LauncherAppsConfigException("invalid-original-bindings");
            JSONObject rows = (JSONObject) rawBindings;
            Iterator<String> names = rows.keys();
            while (names.hasNext()) {
                String name = names.next();
                Object identity = rows.opt(name);
                if (!name.matches("[0-9]+:[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")
                        || !(identity instanceof String)
                        || !((String) identity).matches("o\\.[0-9a-f]{64}")
                        || !preferences.containsKey(identity)
                        || bindings.size() >= MAX_PREFERENCES)
                    throw new LauncherAppsConfigException("invalid-original-binding");
                bindings.put(name, (String) identity);
            }
        }
        return new LauncherAppsConfig(values, globalDensity, preferences, bindings);
    }

    private static LauncherAppsConfig.AppPreference parsePreference(JSONObject preference) {
        if (!keys(preference).equals(new HashSet<>(Arrays.asList("densityDpi", "displayMode")))) {
            throw new LauncherAppsConfigException("invalid-launcher-preference-fields");
        }
        LauncherAppsConfig.Density density = LauncherAppsConfig.Density.INHERIT;
        Object rawDensity = preference.opt("densityDpi");
        if (rawDensity != null) {
            if (!(rawDensity instanceof Integer)) {
                throw new LauncherAppsConfigException("invalid-launcher-density");
            }
            try {
                density = LauncherAppsConfig.Density.fromDpi((Integer) rawDensity);
            } catch (IllegalArgumentException failure) {
                throw new LauncherAppsConfigException("invalid-launcher-density", failure);
            }
        }

        LauncherAppsConfig.DisplayMode displayMode = LauncherAppsConfig.DisplayMode.FIT;
        Object rawMode = preference.opt("displayMode");
        if (rawMode != null) {
            if (!(rawMode instanceof String)) {
                throw new LauncherAppsConfigException("invalid-launcher-display-mode");
            }
            try {
                displayMode = LauncherAppsConfig.DisplayMode.fromWire((String) rawMode);
            } catch (IllegalArgumentException failure) {
                throw new LauncherAppsConfigException("invalid-launcher-display-mode", failure);
            }
        }

        return new LauncherAppsConfig.AppPreference(density, displayMode);
    }

    private static Set<String> keys(JSONObject value) {
        Set<String> result = new HashSet<>();
        Iterator<String> keys = value.keys();
        while (keys.hasNext()) result.add(keys.next());
        return result;
    }
}
