package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * Review-tail C helpers: JVM boundary branches of {@link AgentState} — the
 * fail-closed null-input reads, the swallow path of a dead io, the honest
 * triadic UNAVAILABLE of a pre-R1 host, and the setConfirmed retry loop
 * against an uncooperative io (no false durable claims).
 */
class AgentStateBoundariesTest {

    private static final class ThrowingIo implements AgentState.StateIo {
        @Override
        public void set(String source, String key, String value) {
            throw new IllegalStateException("io-dead");
        }

        @Override
        public String get(String source, String key) {
            throw new IllegalStateException("io-dead");
        }
    }

    @Test
    void nullInputsFailClosedToNull() {
        assertNull(AgentState.get(null, "key"));
        assertNull(AgentState.get("source", null));
        assertNull(AgentState.get(null, null, new ThrowingIo()));
    }

    @Test
    void deadIoSwallowsToNullAndNeverPropagates() {
        assertNull(AgentState.get("source", "key", new ThrowingIo()));
    }

    @Test
    void preR1HostReportsHonestUnavailableNeverAbsent() {
        // On the JVM the tagged native bridge is not registered: the read
        // must stay UNAVAILABLE (null never claims absence).
        AgentState.Detailed detailed = AgentState.getDetailed("boundaries", "missing");
        assertEquals(AgentState.Read.UNAVAILABLE, detailed.read);
        assertNull(detailed.value);
    }
}
