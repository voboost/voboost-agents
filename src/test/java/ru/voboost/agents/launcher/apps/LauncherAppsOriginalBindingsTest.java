package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LauncherAppsOriginalBindingsTest {
    @Test
    void originalApplicationsNeverExposeSettings() {
        LauncherApplicationsInventory.Item music =
                new LauncherApplicationsInventory.Item(
                        "o.music", "Music", "original", "com.qinggan.music", 0);
        assertFalse(
                LauncherApplicationsAgent.configurable(
                        music, java.util.Collections.singletonList(music)));
        LauncherApplicationsInventory.Item settings =
                new LauncherApplicationsInventory.Item(
                        "o.settings", "Settings", "original", "com.qinggan.app.setting", 0);
        assertFalse(
                LauncherApplicationsAgent.configurable(
                        settings, java.util.Collections.singletonList(settings)));
        LauncherApplicationsInventory.Item alias =
                new LauncherApplicationsInventory.Item(
                        "o.alias", "Alias", "original", "com.qinggan.music", 0);
        assertFalse(
                LauncherApplicationsAgent.configurable(
                        music, java.util.Arrays.asList(music, alias)));
        LauncherApplicationsInventory.Item unknown =
                new LauncherApplicationsInventory.Item("o.unknown", "Unknown", "original");
        assertFalse(
                LauncherApplicationsAgent.configurable(
                        unknown, java.util.Collections.singletonList(unknown)));
    }

    @Test
    void originalBindingRequiresExplicitPreferenceAndExactUserPackage() {
        String id = LauncherAppsIdentity.original(0, "account", "contract", "music");
        final String base =
                "{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{},\"appPreferences\":{\""
                        + id
                        + "\":{\"densityDpi\":210,\"displayMode\":\"fullscreen\"}},\"originalBindings\":{\"0:com.qinggan.music\":\""
                        + id
                        + "\"}}";
        LauncherAppsConfig config = LauncherAppsConfigParser.parse(base);
        assertEquals(id, config.originalIdentity(0, "com.qinggan.music"));
        assertNull(config.originalIdentity(1, "com.qinggan.music"));
        assertNull(config.originalIdentity(0, "com.qinggan.video"));
        assertThrows(
                LauncherAppsConfigException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() {
                        LauncherAppsConfigParser.parse(
                                base.replace(
                                        "\"appPreferences\":{\""
                                                + id
                                                + "\":{\"densityDpi\":210,\"displayMode\":\"fullscreen\"}}",
                                        "\"appPreferences\":{}"));
                    }
                });
    }
}
