package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentProfile;

final class SettingsSavedTestUnit {
    @Test
    void savedChoiceSurvivesNewerAppliedSnapshotFromAnotherRevisionDomain() {
        SettingsPendingCheckbox rows = new SettingsPendingCheckbox();
        long token = rows.begin("launcher", "checkbox/launcher:false");
        assertTrue(rows.saved(token, "launcher", 7L, false));
        assertFalse(rows.choice("launcher", true, 999L));
        assertNull(rows.currentKey("launcher"));
        assertFalse(rows.hasFailure());
    }

    @Test
    void staleReceiptCannotReplaceNewerIntentAndFieldsAreIndependent() {
        SettingsPendingCheckbox rows = new SettingsPendingCheckbox();
        long old = rows.begin("launcher", "checkbox/launcher:true");
        long latest = rows.begin("launcher", "checkbox/launcher:false");
        long other = rows.begin("keyboard", "checkbox/keyboard:true");
        assertFalse(rows.saved(old, "launcher", 1L, true));
        assertFalse(rows.choice("launcher", true));
        assertTrue(rows.saved(other, "keyboard", 2L, true));
        assertNotNull(rows.currentKey("launcher"));
        assertTrue(rows.saved(latest, "launcher", 3L, false));
        assertFalse(rows.saved(latest, "launcher", 3L, false));
    }

    @Test
    void startupSavedSelectionSurvivesCompletionAndOwnerReadCannotBeatNewEdit() {
        SettingsPendingCheckbox rows = new SettingsPendingCheckbox();
        long saved = rows.begin("voboost-startup", "radio/voboost-startup:none");
        assertTrue(rows.saved(saved, "voboost-startup", 5L, "none"));
        assertEquals("none", rows.selectedValue("voboost-startup", "interface"));
        AgentProfile applied =
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":999,\"profile\":{\"startup\":\"interface\","
                                + "\"configuredStartup\":\"interface\",\"entries\":[]}}");
        assertNotNull(applied);
        assertEquals("interface", applied.startup());
        assertEquals("none", rows.selectedValue("voboost-startup", applied.configuredStartup()));
        assertEquals("interface", applied.startup());
        long read = rows.beginRead("voboost-startup", "radio/voboost-startup:");
        assertNull(rows.currentKey("voboost-startup"));
        long edit = rows.begin("voboost-startup", "radio/voboost-startup:hidden");
        assertFalse(rows.saved(read, "voboost-startup", 5L, "none"));
        assertEquals("hidden", rows.selectedValue("voboost-startup", "interface"));
        assertTrue(rows.saved(edit, "voboost-startup", 6L, "hidden"));
    }
}
