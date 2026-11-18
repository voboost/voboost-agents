package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentEventsRequestIdsTest {
    @Test
    void requestIdsAreNonNegativeAndMonotonicWithinOneEpoch() {
        AgentEvents.RequestIds ids = requestIds(7L, 0L, 8L);

        long first = ids.next();
        long second = ids.next();

        assertTrue(first >= 0L);
        assertTrue(second > first);
        assertEquals(7L, first >>> 32);
        assertEquals(1L, first & 0xffffffffL);
        assertEquals(2L, second & 0xffffffffL);
    }

    @Test
    void differentEpochsCannotIssueTheSameRequestId() {
        long first = requestIds(7L, 0L, 8L).next();
        long second = requestIds(8L, 0L, 9L).next();

        assertNotEquals(first, second);
        assertEquals(1L, first & 0xffffffffL);
        assertEquals(1L, second & 0xffffffffL);
    }

    @Test
    void sequenceWrapRegeneratesEpochBeforeIssuingAnotherId() {
        AgentEvents.RequestIds ids = requestIds(7L, 0xffffffffL, 9L);

        long wrapped = ids.next();

        assertEquals(9L, wrapped >>> 32);
        assertEquals(1L, wrapped & 0xffffffffL);
        assertTrue(wrapped >= 0L);
    }

    @Test
    void invalidReplacementEpochFailsClosed() {
        final AgentEvents.RequestIds ids = requestIds(7L, 0xffffffffL, 7L);

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        ids.next();
                    }
                });
    }

    @Test
    void ownedIntentUsesTheSharedAllocatorAndNeverFallsBackToEmit() {
        final java.util.List<Long> requests = new java.util.ArrayList<>();
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long request, String source, String type, String payload) {
                        requests.add(request);
                    }

                    @Override
                    public String takeMutationAck(long request) {
                        return null;
                    }

                    @Override
                    public boolean submitOwnedIntent(
                            long request, String source, String type, String payload) {
                        assertEquals("vehicle-drive-forced-ev", source);
                        assertEquals("option", type);
                        assertEquals("vehicle-drive-forced-ev/intent:off", payload);
                        requests.add(request);
                        return true;
                    }
                });
        try {
            long normal = AgentEvents.emit("settings", "radio", "language:en");
            long owned =
                    AgentEvents.submitOwnedIntent(
                            "vehicle-drive-forced-ev",
                            "option",
                            "vehicle-drive-forced-ev/intent:off");
            assertTrue(owned > normal);
            assertEquals(java.util.Arrays.asList(normal, owned), requests);
        } finally {
            AgentEvents.installNativeBridge(null);
        }
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long request, String source, String type, String payload) {
                        throw new AssertionError("rejected ownership has no unowned fallback");
                    }

                    @Override
                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        try {
            assertEquals(
                    -1L,
                    AgentEvents.submitOwnedIntent(
                            "vehicle-drive-forced-ev",
                            "option",
                            "vehicle-drive-forced-ev/intent:off"));
        } finally {
            AgentEvents.installNativeBridge(null);
        }
    }

    private static AgentEvents.RequestIds requestIds(
            long epoch, long sequence, final long replacementEpoch) {
        return new AgentEvents.RequestIds(
                epoch,
                sequence,
                new AgentEvents.RequestIds.EpochGenerator() {
                    @Override
                    public long next(long previousEpoch) {
                        return replacementEpoch;
                    }
                });
    }
}
