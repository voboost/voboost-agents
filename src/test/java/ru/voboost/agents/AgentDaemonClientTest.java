package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * JVM tests of the daemon socket client: the request envelope is exact, the
 * response envelope maps onto the terminal outcomes, a transport failure or
 * a foreign envelope is UNAVAILABLE (no daemon means no product), and the
 * request id grammar matches the daemon's validator.
 */
class AgentDaemonClientTest {

    private static final class RecordingChannel implements AgentDaemonClient.Channel {
        final List<String> requests = new ArrayList<>();
        String response;
        boolean fail;

        @Override
        public String call(String requestJson) throws java.io.IOException {
            requests.add(requestJson);
            if (fail) {
                throw new java.io.IOException("daemon socket absent");
            }
            return response;
        }
    }

    @Test
    void requestEnvelopeCarriesTheExactRpcContract() {
        RecordingChannel channel = new RecordingChannel();
        channel.response = "{\"requestId\":\"req-1\",\"accepted\":true}";
        AgentDaemonClient.UninstallOutcome outcome =
                new AgentDaemonClient(channel).requestUninstall("req-1");
        assertEquals(AgentDaemonClient.UninstallOutcome.ACCEPTED, outcome);
        assertEquals(1, channel.requests.size());
        assertEquals(
                "{\"requestId\":\"req-1\",\"operation\":\"uninstall-request\"}",
                channel.requests.get(0));
    }

    @Test
    void responseReasonsMapOntoTheirExactOutcomes() {
        assertEquals(
                AgentDaemonClient.UninstallOutcome.ACCEPTED,
                respond("{\"requestId\":\"r\",\"accepted\":true}"));
        assertEquals(
                AgentDaemonClient.UninstallOutcome.BUSY,
                respond("{\"requestId\":\"r\",\"accepted\":false,\"reason\":\"busy\"}"));
        assertEquals(
                AgentDaemonClient.UninstallOutcome.WRONG_PEER,
                respond("{\"requestId\":\"r\",\"accepted\":false,\"reason\":\"wrong-peer\"}"));
        // A refused frame with an unknown reason or a foreign request id is
        // UNAVAILABLE, never a wrong success.
        assertEquals(
                AgentDaemonClient.UninstallOutcome.UNAVAILABLE,
                respond("{\"requestId\":\"r\",\"accepted\":false,\"reason\":\"other\"}"));
        assertEquals(
                AgentDaemonClient.UninstallOutcome.UNAVAILABLE,
                respond("{\"requestId\":\"other\",\"accepted\":true}"));
        assertEquals(AgentDaemonClient.UninstallOutcome.UNAVAILABLE, respond("not json at all"));
    }

    @Test
    void transportFailureMeansNoDaemonAndNeverThrows() {
        RecordingChannel channel = new RecordingChannel();
        channel.fail = true;
        assertEquals(
                AgentDaemonClient.UninstallOutcome.UNAVAILABLE,
                new AgentDaemonClient(channel).requestUninstall("req-1"));
    }

    @Test
    void requestIdGrammarMatchesTheDaemonValidator() {
        assertTrue(AgentDaemonClient.isCanonicalRequestId("uninstall-0123456789abcdef"));
        assertTrue(AgentDaemonClient.isCanonicalRequestId("a"));
        assertFalse(AgentDaemonClient.isCanonicalRequestId(null));
        assertFalse(AgentDaemonClient.isCanonicalRequestId(""));
        assertFalse(AgentDaemonClient.isCanonicalRequestId("bad id"));
        assertFalse(AgentDaemonClient.isCanonicalRequestId("привет"));
        StringBuilder oversized = new StringBuilder();
        for (int index = 0; index < 65; index++) oversized.append('a');
        assertFalse(AgentDaemonClient.isCanonicalRequestId(oversized.toString()));
        String minted = AgentDaemonClient.newRequestId();
        assertTrue(AgentDaemonClient.isCanonicalRequestId(minted));
        assertTrue(minted.startsWith("uninstall-"));
        assertEquals("uninstall-".length() + 16, minted.length());
    }

    @Test
    void constructorRejectsMissingSeams() {
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new AgentDaemonClient(null);
                    }
                });
    }

    private static AgentDaemonClient.UninstallOutcome respond(String response) {
        RecordingChannel channel = new RecordingChannel();
        channel.response = response;
        return new AgentDaemonClient(channel).requestUninstall("r");
    }
}
