package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherAppsAccountScopeTest {
    @Test
    void onlyNullSetupIdentityNormalizesToGuest() {
        assertEquals("guest", LauncherAppsAccountScope.normalizeSetupAccountId(null));
        assertEquals("user", LauncherAppsAccountScope.normalizeSetupAccountId("user"));
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsAccountScope.normalizeSetupAccountId("");
                    }
                });
    }

    @Test
    void scopeRequiresTheSameAccountAndCapturedPreferencesIdentity() {
        Object guestPreferences = new Object();
        LauncherAppsAccountScope guest = new LauncherAppsAccountScope("guest", guestPreferences);

        assertTrue(
                guest.sameCapturedScope(new LauncherAppsAccountScope("guest", guestPreferences)));
        assertFalse(
                guest.sameCapturedScope(new LauncherAppsAccountScope("user", guestPreferences)));
        assertFalse(guest.sameCapturedScope(new LauncherAppsAccountScope("guest", new Object())));
    }
}
