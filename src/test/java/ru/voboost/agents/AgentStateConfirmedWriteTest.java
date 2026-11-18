package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AgentStateConfirmedWriteTest {
    @Test
    void persistentReadRethrowsVmFatalAndFailsClosedForOrdinaryFailure() {
        final ThreadDeath fatal = new ThreadDeath();
        AgentState.StateIo fatalIo = new ThrowingReadIo(fatal);
        assertEquals(
                fatal,
                assertThrows(
                        ThreadDeath.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() {
                                AgentState.get("agent", "armed", fatalIo);
                            }
                        }));
        assertNull(
                AgentState.get(
                        "agent", "armed", new ThrowingReadIo(new IllegalStateException("down"))));
    }

    @Test
    void retriesDroppedWriteUntilExactReadback() {
        FakeIo io = new FakeIo("true", 1);
        assertTrue(AgentState.setConfirmed("agent", "armed", "false", 3, io));
        assertTrue(io.writes == 2);
    }

    @Test
    void stalePriorValueAndUnavailableDaemonFailClosed() {
        assertFalse(AgentState.setConfirmed("agent", "armed", "false", 3, new FakeIo("true", 99)));
        assertFalse(AgentState.setConfirmed("agent", "armed", "false", 3, new FakeIo(null, 99)));
    }

    private static final class FakeIo implements AgentState.StateIo {
        private String stored;
        private final int droppedWrites;
        int writes;

        FakeIo(String stored, int droppedWrites) {
            this.stored = stored;
            this.droppedWrites = droppedWrites;
        }

        @Override
        public void set(String source, String key, String value) {
            writes++;
            if (writes > droppedWrites) stored = value;
        }

        @Override
        public String get(String source, String key) {
            return stored;
        }
    }

    private static final class ThrowingReadIo implements AgentState.StateIo {
        private final Throwable failure;

        ThrowingReadIo(Throwable failure) {
            this.failure = failure;
        }

        @Override
        public void set(String source, String key, String value) {}

        @Override
        public String get(String source, String key) {
            if (failure instanceof ThreadDeath) throw (ThreadDeath) failure;
            if (failure instanceof VirtualMachineError) throw (VirtualMachineError) failure;
            if (failure instanceof RuntimeException) throw (RuntimeException) failure;
            throw new AssertionError(failure);
        }
    }
}
