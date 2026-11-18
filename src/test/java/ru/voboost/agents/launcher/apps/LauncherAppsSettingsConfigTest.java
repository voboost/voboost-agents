package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentConfig;

class LauncherAppsSettingsConfigTest {
    private static final String ID_A =
            "i.1111111111111111111111111111111111111111111111111111111111111111";
    private static final String ID_B =
            "i.2222222222222222222222222222222222222222222222222222222222222222";

    @Test
    void defaultsResolveWithoutMigrationWhenFieldsMissing() {
        LauncherAppsConfig parsed =
                LauncherAppsConfigParser.parse(
                        "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{}}");

        assertEquals(160, parsed.densityDpi());
        assertEquals(LauncherAppsConfig.Density.DPI_160, parsed.globalDensity());
        assertTrue(parsed.appPreferences().isEmpty());
        // Missing identity preference inherits density and uses fit mode.
        LauncherAppsConfig.AppPreference preference = parsed.appPreference(ID_A);
        assertTrue(preference.inherits());
        assertEquals(LauncherAppsConfig.Density.INHERIT, preference.density());
        assertEquals(LauncherAppsConfig.DisplayMode.FIT, preference.displayMode());
    }

    @Test
    void parsesGlobalDensityAndPerIdentityPreferences() throws Exception {
        LauncherAppsConfig parsed =
                LauncherAppsConfigParser.parse(
                        new AgentConfig(
                                new JSONObject()
                                        .put("schemaVersion", 2)
                                        .put("enabled", true)
                                        .put("itemVisibility", new JSONObject())
                                        .put("densityDpi", 240)
                                        .put(
                                                "appPreferences",
                                                new JSONObject()
                                                        .put(
                                                                ID_A,
                                                                new JSONObject()
                                                                        .put("densityDpi", 160)
                                                                        .put(
                                                                                "displayMode",
                                                                                "fullscreen"))
                                                        .put(
                                                                ID_B,
                                                                new JSONObject()
                                                                        .put("densityDpi", 0)
                                                                        .put(
                                                                                "displayMode",
                                                                                "left-inset"))),
                                true));

        assertEquals(240, parsed.densityDpi());
        assertEquals(2, parsed.appPreferences().size());
        LauncherAppsConfig.AppPreference a = parsed.appPreference(ID_A);
        assertEquals(160, a.densityDpi());
        assertEquals(LauncherAppsConfig.DisplayMode.FULLSCREEN, a.displayMode());
        assertFalse(a.inherits());
        LauncherAppsConfig.AppPreference b = parsed.appPreference(ID_B);
        assertTrue(b.inherits());
        assertEquals(0, b.densityDpi());
        assertEquals(LauncherAppsConfig.DisplayMode.LEFT_INSET, b.displayMode());
    }

    @Test
    void equalityAndHashCoverDensityAndPreferences() {
        LauncherAppsConfig base =
                new LauncherAppsConfig(
                        java.util.Collections.<String, Boolean>emptyMap(),
                        LauncherAppsConfig.Density.DPI_160,
                        java.util.Collections.singletonMap(
                                ID_A,
                                new LauncherAppsConfig.AppPreference(
                                        LauncherAppsConfig.Density.DPI_210,
                                        LauncherAppsConfig.DisplayMode.FIT)));

        LauncherAppsConfig same =
                new LauncherAppsConfig(
                        java.util.Collections.<String, Boolean>emptyMap(),
                        LauncherAppsConfig.Density.DPI_160,
                        java.util.Collections.singletonMap(
                                ID_A,
                                new LauncherAppsConfig.AppPreference(
                                        LauncherAppsConfig.Density.DPI_210,
                                        LauncherAppsConfig.DisplayMode.FIT)));

        LauncherAppsConfig differentDensity =
                new LauncherAppsConfig(
                        java.util.Collections.<String, Boolean>emptyMap(),
                        LauncherAppsConfig.Density.DPI_300,
                        java.util.Collections.singletonMap(
                                ID_A,
                                new LauncherAppsConfig.AppPreference(
                                        LauncherAppsConfig.Density.DPI_210,
                                        LauncherAppsConfig.DisplayMode.FIT)));

        LauncherAppsConfig differentPreference =
                new LauncherAppsConfig(
                        java.util.Collections.<String, Boolean>emptyMap(),
                        LauncherAppsConfig.Density.DPI_160,
                        java.util.Collections.singletonMap(
                                ID_A,
                                new LauncherAppsConfig.AppPreference(
                                        LauncherAppsConfig.Density.DPI_210,
                                        LauncherAppsConfig.DisplayMode.FULLSCREEN)));

        assertEquals(base, same);
        assertEquals(base.hashCode(), same.hashCode());
        assertNotEquals(base, differentDensity);
        assertNotEquals(base.hashCode(), differentDensity.hashCode());
        assertNotEquals(base, differentPreference);
        assertNotEquals(base.hashCode(), differentPreference.hashCode());
    }

    @Test
    void exposedMapsAreImmutableAndConstructorKeepsReferencesIsolated() {
        java.util.Map<String, Boolean> visibility = new java.util.HashMap<>();
        visibility.put(ID_A, true);
        LauncherAppsConfig config =
                new LauncherAppsConfig(
                        visibility,
                        LauncherAppsConfig.Density.DPI_240,
                        new java.util.HashMap<String, LauncherAppsConfig.AppPreference>());
        assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        config.itemVisibility().put(ID_B, false);
                    }
                });
        assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        config.appPreferences()
                                .put(
                                        ID_B,
                                        new LauncherAppsConfig.AppPreference(
                                                LauncherAppsConfig.Density.DPI_300,
                                                LauncherAppsConfig.DisplayMode.FIT));
                    }
                });
    }

    @Test
    void rejectsGlobalDensityInvalidAndInheritValues() {
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"densityDpi\":120}",
                "invalid-launcher-density");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"densityDpi\":0}",
                "invalid-launcher-density");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"densityDpi\":240.0}",
                "invalid-launcher-density");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"densityDpi\":\"240\"}",
                "invalid-launcher-density");
    }

    @Test
    void rejectsMalformedDigitOutOfRangeAndUnknownModePreferences() {
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"appPreferences\":{\""
                        + ID_A
                        + "\":{\"densityDpi\":120,\"displayMode\":\"fit\"}}}",
                "invalid-launcher-density");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"appPreferences\":{\""
                        + ID_A
                        + "\":{\"densityDpi\":\"160\",\"displayMode\":\"fit\"}}}",
                "invalid-launcher-density");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"appPreferences\":{\""
                        + ID_A
                        + "\":{\"densityDpi\":0,\"displayMode\":\"no-such-mode\"}}}",
                "invalid-launcher-display-mode");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"appPreferences\":{\""
                        + ID_A
                        + "\":{\"densityDpi\":0,\"displayMode\":7}}}",
                "invalid-launcher-display-mode");
    }

    @Test
    void rejectsMalformedPreferenceStructureAndInvalidIdentity() {
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"appPreferences\":{\""
                        + ID_A
                        + "\":[]}}",
                "invalid-launcher-preference");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"appPreferences\":{\"label\":{}}}",
                "invalid-launcher-identity");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"appPreferences\":[]}",
                "invalid-launcher-preferences");
    }

    @Test
    void rejectsUnknownTopLevelFieldsIncludingFortuneSettings() {
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"builtInPlacement\":\"show\"}",
                "invalid-launcher-config-fields");
        assertReason(
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"appPrefs\":{}}",
                "invalid-launcher-config-fields");
    }

    @Test
    void retainsConstructorCompatibilityForVisibilityOnly() {
        java.util.Map<String, Boolean> visibility = new java.util.HashMap<>();
        visibility.put(ID_A, false);
        LauncherAppsConfig config = new LauncherAppsConfig(visibility);
        assertFalse(config.visible(ID_A));
        assertTrue(config.visible(ID_B));
        assertEquals(160, config.densityDpi());
        assertTrue(config.appPreferences().isEmpty());
    }

    private static void assertReason(String raw, String reason) {
        LauncherAppsConfigException failure =
                assertThrows(
                        LauncherAppsConfigException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                LauncherAppsConfigParser.parse(raw);
                            }
                        });
        assertEquals(reason, failure.reason());
    }
}
