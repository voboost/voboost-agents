package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentStatusDocumentTest {
    @Test
    void encodedStatusIsImmutableAcrossCallerByteAndDetailsMutation() throws Exception {
        JSONObject original = new JSONObject().put("value", 1);
        AgentStatusDocument document =
                new AgentStatusDocument(
                        "process",
                        "generation",
                        "catalog",
                        1,
                        Arrays.asList(
                                new AgentStatusDocument.Entry(
                                        "first", 1, "active", "ready", original)));
        byte[] first = document.toBytes();
        byte[] second = document.toBytes();
        org.junit.jupiter.api.Assertions.assertNotSame(first, second);
        first[0] = 'x';
        original.put("value", 2);
        org.junit.jupiter.api.Assertions.assertArrayEquals(second, document.toBytes());
        assertEquals(
                1,
                new JSONObject(new String(document.toBytes(), StandardCharsets.UTF_8))
                        .getJSONArray("agents")
                        .getJSONObject(0)
                        .getJSONObject("details")
                        .getInt("value"));
    }

    @Test
    void preservesCoResidentEntriesAndReasons() throws Exception {
        AgentStatusDocument document =
                new AgentStatusDocument(
                        "process",
                        "generation",
                        "catalog",
                        9,
                        Arrays.asList(
                                entry("first", 1, "active", "ready"),
                                entry("second", 2, "failed", "initial-sync-failed")));
        JSONObject json = new JSONObject(new String(document.toBytes(), StandardCharsets.UTF_8));

        assertEquals(1, json.getInt("schemaVersion"));
        assertEquals("generation", json.getString("generationId"));
        assertEquals(2, json.getJSONArray("agents").length());
        assertEquals(
                "initial-sync-failed",
                json.getJSONArray("agents").getJSONObject(1).getString("reason"));
    }

    @Test
    void rejectsUnknownStatesDuplicateIdsAndOversizedDetails() throws Exception {
        assertIllegalArgument(new InvalidStateAction());
        assertIllegalArgument(new DuplicateIdsAction());
        JSONObject details = new JSONObject();
        details.put("value", repeat('x', AgentStatusDocument.MAX_DETAILS_BYTES));
        assertIllegalArgument(new OversizedDetailsAction(details));
    }

    @Test
    void fatalJsonSerializationEscapesWithoutIllegalArgumentWrapping() {
        final ThreadDeath fatal = new ThreadDeath();
        JSONObject details =
                new JSONObject() {
                    @Override
                    public String toString() {
                        throw fatal;
                    }
                };

        assertSame(
                fatal,
                assertThrows(
                        ThreadDeath.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                new AgentStatusDocument.Entry(
                                        "first", 1, "failed", "reason", details);
                            }
                        }));
    }

    @Test
    void fatalTransportEmissionEscapesWithoutIpcContainment() {
        final FatalVmError fatal = new FatalVmError();
        AgentStatusTransport.setEmitterForTest(
                new AgentStatusTransport.Emitter() {
                    @Override
                    public void emit(long timestampMs, String process, String document) {
                        throw fatal;
                    }
                });
        AgentStatusDocument document =
                new AgentStatusDocument(
                        "process",
                        "generation",
                        "catalog",
                        1,
                        Arrays.asList(entry("first", 1, "active", "ready")));
        try {
            assertSame(
                    fatal,
                    assertThrows(
                            FatalVmError.class,
                            new Executable() {
                                @Override
                                public void execute() {
                                    AgentStatusTransport.publish(document);
                                }
                            }));
        } finally {
            AgentStatusTransport.setEmitterForTest(null);
        }
    }

    private static final class FatalVmError extends VirtualMachineError {}

    private static AgentStatusDocument.Entry entry(
            String id, long generation, String state, String reason) {
        return new AgentStatusDocument.Entry(id, generation, state, reason, new JSONObject());
    }

    private static String repeat(char value, int count) {
        char[] values = new char[count];
        Arrays.fill(values, value);
        return new String(values);
    }

    private static void assertIllegalArgument(Action action) {
        try {
            action.run();
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected strict validation failure.
        }
    }

    private interface Action {
        void run();
    }

    private static final class InvalidStateAction implements Action {
        @Override
        public void run() {
            entry("first", 1, "unknown", "reason");
        }
    }

    private static final class DuplicateIdsAction implements Action {
        @Override
        public void run() {
            new AgentStatusDocument(
                    "process",
                    "generation",
                    "catalog",
                    1,
                    Arrays.asList(
                            entry("first", 1, "active", "ready"),
                            entry("first", 2, "failed", "failed")));
        }
    }

    private static final class OversizedDetailsAction implements Action {
        private final JSONObject details;

        OversizedDetailsAction(JSONObject details) {
            this.details = details;
        }

        @Override
        public void run() {
            new AgentStatusDocument.Entry("first", 1, "failed", "reason", details);
        }
    }
}
