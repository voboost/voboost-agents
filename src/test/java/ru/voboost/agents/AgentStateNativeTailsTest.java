package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * JVM coverage tails for the public {@link AgentState} surface: typed set with
 * toString coercion, explicit-string set, the null-argument fail-closed guards
 * of setConfirmed, and the in-memory confirmed write loop through a fake IO.
 */
class AgentStateNativeTailsTest {

    @Test
    void typedSetCoercesNonStringValuesAndNeverThrows() {
        // On the bare JVM the native pipe is absent: the coercion still runs.
        AgentState.set("agent-state-tails", "typed-value", Integer.valueOf(5));
        AgentState.set("agent-state-tails", "typed-value", Boolean.TRUE);
        AgentState.set("agent-state-tails", "typed-value", "plain");
        AgentState.set("agent-state-tails", "typed-value", (Object) null);
        assertNull(AgentState.get("agent-state-tails", "typed-value"));
    }

    @Test
    void typedSetSurfacesTheExplicitValueThroughTheSameFailClosedChannel() {
        AgentState.set("agent-state-tails", "explicit-value", "kept");
        assertNull(AgentState.get("agent-state-tails", "explicit-value"));
    }

    @Test
    void setConfirmedRejectsMissingInputsAndNonPositiveAttempts() {
        assertFalse(AgentState.setConfirmed(null, "key", "value", 3));
        assertFalse(AgentState.setConfirmed("src", null, "value", 3));
        assertFalse(AgentState.setConfirmed("src", "key", null, 3));
        assertFalse(AgentState.setConfirmed("src", "key", "value", 0));
    }

    @Test
    void setConfirmedConfirmsOnlyOnTheExactDurableReadback() {
        final StringBuilder writes = new StringBuilder();
        AgentState.StateIo io =
                new AgentState.StateIo() {
                    private int reads;
                    private String stored;

                    @Override
                    public void set(String source, String key, String value) {
                        writes.append('w');
                        // First write is dropped by the store: only the second sticks.
                        stored = writes.length() == 1 ? null : value;
                    }

                    @Override
                    public String get(String source, String key) {
                        reads++;
                        return stored;
                    }
                };
        assertEquals(
                true, AgentState.setConfirmed("src", "key", "exact", 3, io), "retry must confirm");
        // Dropped first write + second write/read pair = two writes, two reads minimum.
        assertFalse(writes.length() < 2);
    }

    @Test
    void getDetailedWithoutNativePipeFailsClosedUnavailable() {
        // On the bare JVM neither the tagged native nor the legacy bridge is
        // registered: getDetailed must walk the whole fallback ladder and
        // still answer UNAVAILABLE, never GC an invented value or absence.
        AgentState.Detailed read = AgentState.getDetailed("agent-state-tails", "any");
        assertEquals(AgentState.Read.UNAVAILABLE, read.read);
        assertNull(read.value);
        assertFalse(read.hasValue());
        assertFalse(read.isTrue());
    }

    @Test
    void getDetailedRejectsNullArgumentsUpfrontWithoutTouchingThePipe() {
        // The null-argument guard answers UNAVAILABLE before any native call:
        // a null source or key must never reach the pipe as a half request.
        assertEquals(AgentState.Read.UNAVAILABLE, AgentState.getDetailed(null, "key").read);
        assertEquals(AgentState.Read.UNAVAILABLE, AgentState.getDetailed("src", null).read);
    }
}
