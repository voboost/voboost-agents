package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.Collections;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AgentVehicleObservationTest {
    private static final String ID = "vehicle-drive-pedestrian-warning";

    @AfterEach
    void clear() {
        AgentContextRegistry.clear();
        AgentProfileState.clear();
    }

    @Test
    void ordinaryReadinessDetailsCannotSpoofTypedObservation() throws Exception {
        Probe agent = new Probe();
        Publisher publisher = new Publisher();
        AgentRuntimeController controller = controller(agent, publisher);
        assertTrue(controller.reconcile(plan(1, true)));
        agent.callback.ready(
                new JSONObject()
                        .put("vehicleObservation", new JSONObject().put("actual", "disabled")));
        assertFalse(publisher.last.agents().get(0).details().has("vehicleObservation"));
        controller.close();
    }

    @Test
    void actualAndIntentAreIndependentAndUnknownIsExplicit() {
        AgentVehicleObservation observation =
                sample(1, 100, AgentVehicleObservation.Actual.ENABLED);
        assertTrue(observation.desiredDisabled);
        assertEquals(AgentVehicleObservation.Actual.ENABLED, observation.actual);
        assertEquals(
                AgentVehicleObservation.Actual.UNKNOWN,
                sample(2, 101, AgentVehicleObservation.Actual.UNKNOWN).actual);
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        sample(0, 100, AgentVehicleObservation.Actual.DISABLED);
                    }
                });
    }

    @Test
    void liveReadbackUpdatesAndStaleSequenceIsFenced() throws Exception {
        Probe agent = new Probe();
        Publisher publisher = new Publisher();
        AgentRuntimeController controller = controller(agent, publisher);
        assertTrue(controller.reconcile(plan(1, true)));
        agent.callback.ready(new JSONObject());
        agent.callback.vehicleObservation(sample(1, 100, AgentVehicleObservation.Actual.DISABLED));
        assertEquals("disabled", publisher.observation().getString("actual"));
        assertEquals("1", publisher.observation().getString("documentGeneration"));
        assertEquals("android.elapsedRealtime", publisher.observation().getString("clockDomain"));
        int count = publisher.count;
        agent.callback.vehicleObservation(sample(1, 101, AgentVehicleObservation.Actual.ENABLED));
        agent.callback.vehicleObservation(sample(2, 99, AgentVehicleObservation.Actual.ENABLED));
        assertEquals(count, publisher.count);
        agent.callback.vehicleObservation(sample(2, 101, AgentVehicleObservation.Actual.UNKNOWN));
        assertEquals("unknown", publisher.observation().getString("actual"));
        controller.close();
    }

    @Test
    void inPlaceUpdateKeepsLiveReadbackOnCurrentDocument() throws Exception {
        Probe agent = new Probe();
        Publisher publisher = new Publisher();
        AgentRuntimeController controller = controller(agent, publisher);
        assertTrue(controller.reconcile(plan(1, true)));
        agent.callback.ready(new JSONObject());
        AgentReadinessCallback original = agent.callback;
        original.vehicleObservation(sample(1, 100, AgentVehicleObservation.Actual.DISABLED));
        assertTrue(controller.reconcile(plan(2, true)));
        assertSame(original, agent.callback);
        original.vehicleObservation(sample(2, 101, AgentVehicleObservation.Actual.UNKNOWN));
        assertEquals("2", publisher.observation().getString("documentGeneration"));
        assertEquals("unknown", publisher.observation().getString("actual"));
        controller.close();
    }

    @Test
    void removedLifecycleCannotPublishOrResurrectObservation() {
        Probe agent = new Probe();
        Publisher publisher = new Publisher();
        AgentRuntimeController controller = controller(agent, publisher);
        assertTrue(controller.reconcile(plan(1, true)));
        AgentReadinessCallback old = agent.callback;
        old.vehicleObservation(sample(1, 100, AgentVehicleObservation.Actual.DISABLED));
        assertTrue(controller.reconcile(plan(2, false)));
        int count = publisher.count;
        old.vehicleObservation(sample(2, 101, AgentVehicleObservation.Actual.DISABLED));
        assertEquals(count, publisher.count);
        controller.close();
    }

    private static AgentVehicleObservation sample(
            long sequence, long time, AgentVehicleObservation.Actual actual) {
        return new AgentVehicleObservation(
                "selected-contract",
                AgentVehicleObservation.PEDESTRIAN_WARNING,
                true,
                actual,
                sequence,
                time);
    }

    private static AgentRuntimeController controller(final Probe agent, Publisher publisher) {
        return new AgentRuntimeController(
                "process",
                new AgentRuntimeController.AgentResolver() {
                    @Override
                    public Agent create(String id) {
                        return agent;
                    }
                },
                publisher,
                "generation",
                "catalog");
    }

    private static AgentPlanUpdate plan(long generation, boolean enabled) {
        String entries = enabled ? "{\"id\":\"" + ID + "\",\"enabled\":true,\"config\":{}}" : "";
        String json =
                "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\",\"documentGeneration\":"
                        + generation
                        + ",\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":["
                        + entries
                        + "]}";
        return AgentPlan.parse(
                json.getBytes(StandardCharsets.UTF_8),
                Collections.singleton(ID),
                "generation",
                "catalog");
    }

    private static final class Probe implements AgentAsync {
        AgentReadinessCallback callback;

        @Override
        public AgentStartHandle startAsync(
                AgentContext c, long generation, AgentReadinessCallback value) {
            callback = value;
            return AgentStartHandle.NONE;
        }

        @Override
        public AgentStopMode stopMode() {
            return AgentStopMode.IN_PLACE;
        }

        @Override
        public void stop() {}
    }

    private static final class Publisher implements AgentRuntimeController.StatusPublisher {
        AgentStatusDocument last;
        int count;

        @Override
        public void publish(AgentStatusDocument value) {
            last = value;
            count++;
        }

        JSONObject observation() throws Exception {
            return last.agents().get(0).details().getJSONObject("vehicleObservation");
        }
    }
}
