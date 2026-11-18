package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LauncherAppsIdentityTest {
    @Test
    void originalSemanticIdentityIgnoresDisplayPositionButSeparatesOwnersAndContracts() {
        String identity = LauncherAppsIdentity.original(0, "owner", "base", "Navigation");
        assertEquals(identity, LauncherAppsIdentity.original(0, "owner", "base", "Navigation"));
        assertNotEquals(identity, LauncherAppsIdentity.original(1, "owner", "base", "Navigation"));
        assertNotEquals(identity, LauncherAppsIdentity.original(0, "guest", "base", "Navigation"));
        assertNotEquals(identity, LauncherAppsIdentity.original(0, "owner", "nxp", "Navigation"));
        LauncherAppsIdentity.validate(identity);
    }

    @Test
    void lengthPrefixesPreventConcatenationAmbiguityAndUserKeysIgnoreLabels() {
        assertNotEquals(
                LauncherAppsIdentity.original(0, "a", "bc", "Navigation"),
                LauncherAppsIdentity.original(0, "ab", "c", "Navigation"));
        assertNotEquals(
                LauncherAppsIdentity.user(0, "com.example.app"),
                LauncherAppsIdentity.user(1, "com.example.app"));
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsIdentity.validate("Navigation");
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsIdentity.user(-1, "com.example.app");
                    }
                });
    }
}
