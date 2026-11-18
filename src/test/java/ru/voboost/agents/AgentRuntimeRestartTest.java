package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Collections;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AgentRuntimeRestartTest {
    @AfterEach
    void clearRuntime() {
        AgentContextRegistry.clear();
        AgentProfileState.clear();
    }

    @Test
    void unsafeRemovalNeverCallsPhysicalTeardown() {
        RecordingAgent agent = new RecordingAgent(AgentStopMode.RESTART_PROCESS);
        RecordingRestart restart = new RecordingRestart();
        AgentRuntimeController controller = controller(agent, restart);
        assertTrue(controller.reconcile(desired(1, true)));

        controller.reconcile(desired(2, false));

        assertEquals(0, agent.stops, "restart must be selected before unsafe stop");
        assertEquals(1, restart.calls);
        assertEquals(2, restart.generation);
        assertEquals("com.qinggan.app.launcher", restart.process);
        assertTrue(controller.reconcile(desired(2, false)));
        assertTrue(controller.reconcile(desired(3, true)));
        assertEquals(1, restart.calls, "pending restart consumes the latest root snapshot once");
        assertEquals(0, agent.stops);
    }

    @Test
    void safeRemovalUsesExistingTeardown() {
        RecordingAgent agent = new RecordingAgent(AgentStopMode.IN_PLACE);
        RecordingRestart restart = new RecordingRestart();
        AgentRuntimeController controller = controller(agent, restart);
        assertTrue(controller.reconcile(desired(1, true)));

        assertTrue(controller.reconcile(desired(2, false)));

        assertEquals(1, agent.stops);
        assertEquals(0, restart.calls);
    }

    @Test
    void failedRestartDoesNotUnhookOrRetryTheSameMutation() {
        RecordingAgent agent = new RecordingAgent(AgentStopMode.RESTART_PROCESS);
        RecordingRestart restart = new RecordingRestart();
        restart.fail = true;
        AgentRuntimeController controller = controller(agent, restart);
        assertTrue(controller.reconcile(desired(1, true)));
        org.junit.jupiter.api.Assertions.assertFalse(controller.reconcile(desired(2, false)));
        org.junit.jupiter.api.Assertions.assertFalse(controller.reconcile(desired(2, false)));
        assertEquals(0, agent.stops);
        assertEquals(1, restart.calls);
    }

    private static AgentRuntimeController controller(
            final RecordingAgent agent, RecordingRestart restart) {
        return new AgentRuntimeController(
                "com.qinggan.app.launcher",
                new AgentRuntimeController.AgentResolver() {
                    @Override
                    public Agent create(String id) {
                        return agent;
                    }
                },
                new AgentRuntimeController.StatusPublisher() {
                    @Override
                    public void publish(AgentStatusDocument document) {}
                },
                "generation",
                "catalog",
                null,
                restart);
    }

    @Test
    void reenableAfterRejectedRestartKeepsTheStillLiveAgent() {
        RecordingAgent agent = new RecordingAgent(AgentStopMode.RESTART_PROCESS);
        RecordingRestart restart = new RecordingRestart();
        restart.fail = true;
        AgentRuntimeController controller = controller(agent, restart);
        assertTrue(controller.reconcile(desired(1, true)));
        org.junit.jupiter.api.Assertions.assertFalse(controller.reconcile(desired(2, false)));
        assertTrue(controller.reconcile(desired(3, true)));
        assertEquals(0, agent.stops);
        assertEquals(1, agent.starts);
        assertEquals(1, restart.calls);
    }

    @Test
    void failedSafeCleanupFallsBackToOneProcessRestart() {
        RecordingAgent agent = new RecordingAgent(AgentStopMode.IN_PLACE);
        agent.failStop = true;
        RecordingRestart restart = new RecordingRestart();
        AgentRuntimeController controller = controller(agent, restart);
        assertTrue(controller.reconcile(desired(1, true)));
        assertTrue(controller.reconcile(desired(2, false)));
        assertEquals(1, agent.stops);
        assertEquals(1, restart.calls);
        assertTrue(controller.reconcile(desired(3, false)));
        assertEquals(1, agent.stops);
        assertEquals(1, restart.calls);
    }

    private static AgentPlanUpdate desired(long generation, boolean enabled) {
        String json =
                "{\"schemaVersion\":1,\"generationId\":\"generation\","
                        + "\"catalogSha256\":\"catalog\",\"documentGeneration\":"
                        + generation
                        + ",\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                        + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                        + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},"
                        + "\"uninstallCleanup\":false,\"agents\":["
                        + (enabled
                                ? "{\"id\":\"launcher-apps\",\"enabled\":true,\"config\":{}}"
                                : "")
                        + "]}";
        return AgentPlan.parse(
                json.getBytes(StandardCharsets.UTF_8),
                Collections.singleton("launcher-apps"),
                "generation",
                "catalog");
    }

    private static final class RecordingAgent implements Agent {
        private final AgentStopMode mode;
        private int stops;
        private int starts;
        private boolean failStop;

        RecordingAgent(AgentStopMode mode) {
            this.mode = mode;
        }

        @Override
        public AgentStopMode stopMode() {
            return mode;
        }

        @Override
        public void start(AgentContext context) {
            starts++;
        }

        @Override
        public void stop() {
            stops++;
            if (failStop) throw new IllegalStateException("cleanup-unavailable");
        }
    }

    private static final class RecordingRestart implements AgentRuntimeController.RestartHandler {
        int calls;
        long generation;
        String process;
        boolean fail;

        @Override
        public void restart(AgentContext context, String process, long generation) {
            calls++;
            this.process = process;
            this.generation = generation;
            if (fail) throw new IllegalStateException("restart-unavailable");
        }
    }
}
