package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * review-069 R1 protocol vectors: the native tagged read answers
 * {@code value|<value>}, {@code absent|} or {@code null}; the Java decoder
 * must map each wire status to exactly one triadic outcome and fail closed
 * on anything else. These vectors mirror the real daemon statuses
 * (ok/missing/error in {@code daemon/src/agent_state.rs}) and the implant
 * bridge in {@code native_state_get_detailed_impl}: "error" and every
 * unknown status decode to UNAVAILABLE, never to an invented value or a
 * claimed absence.
 */
class AgentStateDetailedProtocolVectorTest {

    @Test
    void okValueDecodesToValue() {
        AgentState.Detailed read = AgentState.decodeDetailed("value|true");
        assertEquals(AgentState.Read.VALUE, read.read);
        assertEquals("true", read.value);
        assertEquals(true, read.isTrue());
        assertEquals(true, read.hasValue());
    }

    @Test
    void missingDecodesToAbsentNeverUnavailable() {
        AgentState.Detailed read = AgentState.decodeDetailed("absent|");
        assertEquals(AgentState.Read.ABSENT, read.read);
        assertNull(read.value);
        assertEquals(false, read.isTrue());
        assertEquals(false, read.hasValue());
    }

    @Test
    void nullTimeoutDecodesToUnavailable() {
        AgentState.Detailed read = AgentState.decodeDetailed(null);
        assertEquals(AgentState.Read.UNAVAILABLE, read.read);
        assertNull(read.value);
    }

    @Test
    void emptyValueIsStillAValue() {
        // A persisted empty-string scalar is a VALUE read, not an absence.
        AgentState.Detailed read = AgentState.decodeDetailed("value|");
        assertEquals(AgentState.Read.VALUE, read.read);
        assertEquals("", read.value);
    }

    @Test
    void pipeInsideValueKeepsTheValueIntact() {
        // Values cannot contain '|' on the daemon side (validated scalars),
        // but the decoder must not silently truncate on the first pipe of a
        // remainder either: everything after the tag separator is the value.
        AgentState.Detailed read = AgentState.decodeDetailed("value|a|b");
        assertEquals(AgentState.Read.VALUE, read.read);
        assertEquals("a|b", read.value);
    }

    @Test
    void unknownTagFailsClosedAsUnavailable() {
        // "error|..." or any future/unknown status never pretends to be a
        // value or a proven absence.
        assertEquals(AgentState.Read.UNAVAILABLE, AgentState.decodeDetailed("error|").read);
        assertEquals(
                AgentState.Read.UNAVAILABLE, AgentState.decodeDetailed("future|whatever").read);
        assertEquals(AgentState.Read.UNAVAILABLE, AgentState.decodeDetailed("value").read);
    }
}
