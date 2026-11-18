package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SettingsPendingCheckboxTest {
    @Test
    void successfulObservedChoiceYieldsToNewerExternalChangeButNotOlderSnapshots() {
        SettingsPendingCheckbox pending = new SettingsPendingCheckbox();
        long token = pending.begin("agent", "checkbox/agent:true");
        assertTrue(pending.choice("agent", false, 1));
        assertTrue(pending.complete(token, false));
        pending.observeSuccess("agent", true, 2);
        assertTrue(pending.choice("agent", false, 1));
        assertTrue(pending.choice("agent", true, 2));
        assertFalse(pending.choice("agent", false, 3));
        assertTrue(pending.choice("agent", false, 1));
    }

    @Test
    void failedChoiceSurvivesNewerConflictingSnapshots() {
        SettingsPendingCheckbox pending = new SettingsPendingCheckbox();
        long token = pending.begin("agent", "checkbox/agent:true");
        assertTrue(pending.complete(token, true));
        assertTrue(pending.choice("agent", false, 1));
        assertTrue(pending.choice("agent", true, 2));
        assertTrue(pending.choice("agent", false, 3));
    }

    @Test
    void presentationRevisionTracksOnlyChangesToTheLivePendingState() {
        SettingsPendingCheckbox pending = new SettingsPendingCheckbox();
        long initial = pending.revision();
        long old = pending.begin("language", "radio/language:zh");
        assertTrue(pending.revision() > initial);
        long current = pending.begin("language", "radio/language:ru");
        long newer = pending.revision();
        assertFalse(pending.complete(old));
        assertEquals(newer, pending.revision());
        assertTrue(pending.complete(current, true));
        assertTrue(pending.revision() > newer);
        long failed = pending.revision();
        pending.clearFailures();
        assertTrue(pending.revision() > failed);
        long cleared = pending.revision();
        pending.clearFailures();
        assertEquals(cleared, pending.revision());
    }

    @Test
    void failureBelongsToCurrentRowAndRetrySuccessCannotBeOverwrittenByOldTerminal() {
        SettingsPendingCheckbox pending = new SettingsPendingCheckbox();
        long old = pending.begin("language", "ru");
        long current = pending.begin("language", "zh");
        assertFalse(pending.complete(old, true));
        assertFalse(pending.hasFailure());
        assertTrue(pending.complete(current, true));
        assertTrue(pending.hasFailure());
        assertFalse(pending.complete(old, false));
        assertTrue(pending.hasFailure());
        long unrelated = pending.begin("startup", "hidden");
        assertTrue(pending.complete(unrelated, false));
        assertTrue(pending.hasFailure());
        long retry = pending.begin("language", "zh");
        assertFalse(pending.hasFailure());
        assertTrue(pending.complete(retry, false));
        assertFalse(pending.complete(current, true));
        assertFalse(pending.hasFailure());
    }

    @Test
    void rowStaysFencedUntilItsOwnTerminalResultCompletes() {
        SettingsPendingCheckbox pending = new SettingsPendingCheckbox();
        String row = "outing";
        assertNull(pending.currentKey(row));

        long stale = pending.begin(row, "checkbox/outing:true");
        assertEquals("checkbox/outing:true", pending.currentKey(row));

        // A different identity on the same row supersedes the fence.
        long live = pending.begin(row, "radio/outing:en");
        assertEquals("radio/outing:en", pending.currentKey(row));

        // Terminal of the OLD identity must not clear the NEWER fence.
        assertFalse(pending.complete(stale));
        assertEquals("radio/outing:en", pending.currentKey(row));

        // Terminal of the current identity clears the fence.
        assertTrue(pending.complete(live));
        assertNull(pending.currentKey(row));
    }

    @Test
    void rowsFenceIndependentlyAndInFlightMatchesExactIdentityOnly() {
        SettingsPendingCheckbox shared = SettingsMutations.PENDING_ROW;
        assertFalse(SettingsMutations.inFlight("checkbox", "outing:true"));

        long outToken = shared.begin("outing", "checkbox/outing:true");
        long langToken = shared.begin("voboost-language", "checkbox/voboost-language:en");
        assertTrue(SettingsMutations.inFlight("checkbox", "outing:true"));
        assertTrue(SettingsMutations.inFlight("checkbox", "voboost-language:en"));
        assertFalse(SettingsMutations.inFlight("checkbox", "outing:false"));
        assertFalse(SettingsMutations.inFlight("radio", "voboost-language:en"));

        // Independent rows: one terminal never clears the other row.
        assertTrue(shared.complete(outToken));
        assertFalse(SettingsMutations.inFlight("checkbox", "outing:true"));
        assertTrue(SettingsMutations.inFlight("checkbox", "voboost-language:en"));

        assertTrue(shared.complete(langToken));
        assertFalse(SettingsMutations.inFlight("checkbox", "voboost-language:en"));
    }
}
