package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * A→B→A identity property of the pending row (night-review P1-3): the fence is
 * keyed by the live submission generation, so a late terminal of an older
 * superseded request must never clear the fence of a newer identical-key
 * submission. The row observably stays fenced in the A→B→A pattern even when
 * the terminal of the FIRST A arrives late — that terminal must complete only
 * the request currently awaiting its own result.
 */
class SettingsPendingCheckboxIdentityTest {

    @Test
    void lateTerminalOfTheFirstIdentityDoesNotClearTheSecondIdenticalSubmission() {
        SettingsPendingCheckbox pending = new SettingsPendingCheckbox();
        // Per-row model (review-tail A2): the row is the mutation payload's
        // config key; the identity string rides the row fence.
        String row = "agent-a";
        pending.begin(row, "checkbox/agent-a:true"); // request 1: A
        pending.begin(row, "checkbox/agent-a:false"); // request 2: B supersedes A
        long liveA = pending.begin(row, "checkbox/agent-a:true"); // request 3: A again

        // Terminal of superseded request 1's generation: unknown token
        // (already advanced past) — must NOT clear the live fence.
        assertFalse(pending.complete(liveA - 2));
        assertEquals("checkbox/agent-a:true", pending.currentKey(row));

        // Terminal of request 2's generation: same rule.
        assertFalse(pending.complete(liveA - 1));
        assertEquals("checkbox/agent-a:true", pending.currentKey(row));

        // Terminal of the live request 3 clears the fence.
        assertTrue(pending.complete(liveA));
        assertNull(pending.currentKey(row));
    }

    @Test
    void terminalWithAnUnknownTokenIsIgnored() {
        SettingsPendingCheckbox pending = new SettingsPendingCheckbox();
        assertFalse(pending.complete(123456L));
        assertNull(pending.currentKey());
    }

    @Test
    void sharedRowFenceSurvivesSupersededTerminalInABAOrder() {
        // The shared store uses the same per-row class, so the inFlight
        // surface must not turn false on a stale terminal either.
        SettingsPendingCheckbox shared = SettingsMutations.PENDING_ROW;
        String row = "agent-a";
        shared.begin(row, "checkbox/agent-a:true");
        shared.begin("agent-b", "checkbox/agent-b:true");
        long liveA = shared.begin(row, "checkbox/agent-a:true");

        assertFalse(shared.complete(liveA - 2)); // superseded first A

        assertTrue(SettingsMutations.inFlight("checkbox", "agent-a:true"));
        assertTrue(shared.complete(liveA)); // live A
        assertFalse(SettingsMutations.inFlight("checkbox", "agent-a:true"));
    }
}
