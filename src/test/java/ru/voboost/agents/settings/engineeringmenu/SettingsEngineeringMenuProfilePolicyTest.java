package ru.voboost.agents.settings.engineeringmenu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class SettingsEngineeringMenuProfilePolicyTest {
    @Test
    void acceptsOnlyTheExactSettingsProcess() {
        SettingsEngineeringMenuProfilePolicy.Profile profile =
                SettingsEngineeringMenuProfilePolicy.matchProcess(
                        SettingsEngineeringMenuProfilePolicy.TARGET_PROCESS);
        assertNotNull(profile);
        assertEquals("validation-view-capability", profile.id);
    }

    @Test
    void rejectsEveryInexactProcess() {
        assertNull(SettingsEngineeringMenuProfilePolicy.matchProcess(null));
        assertNull(
                SettingsEngineeringMenuProfilePolicy.matchProcess(
                        "com.qinggan.app.setting:remote"));
        assertNull(SettingsEngineeringMenuProfilePolicy.matchProcess("com.qinggan.app.launcher"));
    }
}
