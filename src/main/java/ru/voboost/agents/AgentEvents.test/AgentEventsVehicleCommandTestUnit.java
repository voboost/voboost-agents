package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

final class AgentEventsVehicleCommandTestUnit {
    private static final String SOURCE = "vehicle-drive-forced-ev";

    @AfterEach
    void reset() {
        AgentEvents.installNativeBridge(null);
    }

    @Test
    void emitsOnlyTheTypedSourceEventWithoutClaimingExecution() {
        final String[] event = new String[3];
        AgentEvents.installNativeBridge(
                new Bridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {
                        assertTrue(id > 0);
                        event[0] = source;
                        event[1] = type;
                        event[2] = payload;
                    }
                });
        assertTrue(AgentEvents.emitVehicleCommand(SOURCE, "{\"operation\":\"poll\"}") > 0);
        assertArrayEquals(
                new String[] {SOURCE, "vehicle-command", "command:{\"operation\":\"poll\"}"},
                event);
        assertEquals(0L, AgentEvents.vehicleCommandTransportEpoch());
        assertNull(AgentEvents.peekVehicleCommand(SOURCE));
    }

    @Test
    void electricClickPollingReusesTheOriginalGestureIdentity() {
        final java.util.List<Long> ids = new java.util.ArrayList<>();
        AgentEvents.installNativeBridge(
                new Bridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {
                        assertEquals(SOURCE, source);
                        assertEquals("electric-click", type);
                        assertEquals("click", payload);
                        ids.add(id);
                    }
                });
        long request = AgentEvents.requestElectricClick();
        assertTrue(request > 0);
        assertTrue(AgentEvents.pollElectricClick(request));
        assertFalse(AgentEvents.pollElectricClick(0));
        assertEquals(java.util.Arrays.asList(request, request), ids);
    }

    @Test
    void electricClickKeepsIdentityAfterAmbiguousEmitFailure() {
        final long[] first = {0};
        AgentEvents.installNativeBridge(
                new Bridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {
                        first[0] = id;
                        throw new IllegalStateException("ambiguous delivery");
                    }
                });
        long id = AgentEvents.requestElectricClick();
        assertTrue(id > 0);
        assertEquals(first[0], id);
    }

    @Test
    void electricCancelUsesTheSameIdentityAndClosedPayload() {
        final long[] seen = {0};
        AgentEvents.installNativeBridge(
                new Bridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {
                        assertEquals(SOURCE, source);
                        assertEquals("electric-click", type);
                        assertEquals("cancel", payload);
                        seen[0] = id;
                    }
                });
        assertTrue(AgentEvents.cancelElectricClick(42));
        assertEquals(42, seen[0]);
        assertFalse(AgentEvents.cancelElectricClick(0));
    }

    @Test
    void rejectsUnknownSourcesAndOversizedUtf8BeforeEmission() {
        final int[] emissions = {0};
        AgentEvents.installNativeBridge(
                new Bridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {
                        emissions[0]++;
                    }
                });
        assertEquals(-1L, AgentEvents.emitVehicleCommand("settings", "{}"));
        assertEquals(-1L, AgentEvents.emitVehicleCommand(SOURCE, null));
        assertEquals(
                -1L,
                AgentEvents.emitVehicleCommand(
                        SOURCE, new String(new char[1537]).replace('\0', 'я')));
        assertNull(AgentEvents.takeVehicleCommand("settings"));
        assertEquals(0, emissions[0]);
    }

    @Test
    void separatesPublicationAndGrantWithoutConsumingTheLatter() {
        AgentEvents.installNativeBridge(
                new Bridge() {
                    @Override
                    public String takeVehicleCommand(String source) {
                        return "publication";
                    }

                    @Override
                    public String peekVehicleCommand(String source) {
                        return "grant";
                    }

                    @Override
                    public long vehicleCommandTransportEpoch() {
                        return 4L;
                    }
                });
        assertEquals("publication", AgentEvents.takeVehicleCommand(SOURCE));
        assertEquals("grant", AgentEvents.peekVehicleCommand(SOURCE));
        assertEquals("grant", AgentEvents.peekVehicleCommand(SOURCE));
        assertEquals(4L, AgentEvents.vehicleCommandTransportEpoch());
    }

    @Test
    void preservesFatalErrorsFromTheNativeEmitBoundary() {
        AgentEvents.installNativeBridge(
                new Bridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {
                        throw new ThreadDeath();
                    }
                });
        assertThrows(ThreadDeath.class, () -> AgentEvents.emitVehicleCommand(SOURCE, "{}"));
    }

    @Test
    void preservesFatalErrorsFromTheNativeReadBoundary() {

        AgentEvents.installNativeBridge(
                new Bridge() {
                    @Override
                    public String peekVehicleCommand(String source) {
                        throw new ThreadDeath();
                    }
                });
        assertThrows(ThreadDeath.class, () -> AgentEvents.peekVehicleCommand(SOURCE));
    }

    private static class Bridge implements AgentEvents.NativeBridge {
        @Override
        public void emit(long id, String source, String type, String payload) {}

        @Override
        public String takeMutationAck(long id) {
            return null;
        }
    }
}
