package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class StateTest {
    @Test
    void unavailableNativeReadFailsClosed() {
        assertNull(AgentState.get("media-apps", "media-selected-package"));
    }

    @Test
    void nullOwnerOrKeyFailsClosedBeforeNativeCall() {
        assertNull(AgentState.get(null, "media-selected-package"));
        assertNull(AgentState.get("media-apps", null));
    }
}
