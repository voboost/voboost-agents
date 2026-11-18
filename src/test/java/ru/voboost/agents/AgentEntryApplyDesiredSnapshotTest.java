package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

/**
 * JVM-side guards of the live desired-state seam. The daemon pushes the
 * confirmed Settings mutation as a downlink document; the implant watcher and
 * the settings ack poll both funnel it here, so a hostile or premature call
 * must be a clean no-op rather than a runtime failure.
 */
class AgentEntryApplyDesiredSnapshotTest {

    @Test
    void nullDocumentIsRejected() {
        assertFalse(AgentEntry.applyDesiredSnapshot(null));
    }

    @Test
    void emptyDocumentIsRejected() {
        assertFalse(AgentEntry.applyDesiredSnapshot(""));
    }
}
