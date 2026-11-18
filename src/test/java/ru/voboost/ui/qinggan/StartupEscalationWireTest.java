package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentEvents;

/**
 * Pins the exact wire shape of the T-Box startup escalation the daemon's
 * agent-events route authorizes: source {@code ui-qinggan}, type
 * {@code radio}, payload {@code voboost-startup:interface} — hidden→interface
 * only. Any drift between the executor constants and this contract breaks
 * the route fail-closed, so the triple is asserted end-to-end through the
 * {@link AgentEvents} facade seam.
 */
class StartupEscalationWireTest {

    private static final class Captured {
        final long requestId;
        final String source;
        final String type;
        final String payload;

        Captured(long requestId, String source, String type, String payload) {
            this.requestId = requestId;
            this.source = source;
            this.type = type;
            this.payload = payload;
        }
    }

    private final List<Captured> emissions = new ArrayList<>();

    @BeforeEach
    void installBridge() {
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long requestId, String source, String type, String payload) {
                        emissions.add(new Captured(requestId, source, type, payload));
                    }

                    @Override
                    public String takeMutationAck(long requestId) {
                        return null;
                    }
                });
    }

    @AfterEach
    void restoreBridge() {
        AgentEvents.installNativeBridge(null);
    }

    @Test
    void theGestureEmitsExactlyTheAuthorizedEscalationLine() {
        long requestId =
                AgentEvents.emit(
                        QingganExecutor.AGENT_ID,
                        HookSystemStartupGesture.ESCALATION_TYPE,
                        HookSystemStartupGesture.ESCALATION_PAYLOAD);
        assertTrue(requestId >= 0L);
        assertEquals(1, emissions.size());
        Captured line = emissions.get(0);
        assertEquals("ui-qinggan", line.source, "the daemon authorizes this executor source only");
        assertEquals("radio", line.type);
        assertEquals("voboost-startup:interface", line.payload, "interface target only");
        assertEquals(requestId, line.requestId);
    }

    @Test
    void theGestureShapeMirrorsTheStockFiveTapWindow() {
        assertEquals(5, HookSystemStartupGesture.REQUIRED_TAPS);
        assertEquals(500L, HookSystemStartupGesture.TAP_WINDOW_MS);
    }
}
