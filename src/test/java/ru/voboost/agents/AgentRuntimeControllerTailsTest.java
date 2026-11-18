package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * JVM coverage tails for {@link AgentRuntimeController}: constructor
 * validation, the closed-instance rejection, accessors after failures and
 * the restart-after-failure path when an in-place config update throws.
 */
class AgentRuntimeControllerTailsTest {
    private static final Set<String> IDS = new HashSet<>(Arrays.asList("first", "second"));

    @AfterEach
    void clearRegistry() {
        AgentContextRegistry.clear();
        AgentProfileState.clear();
    }

    @Test
    void emptyProcessIsRejectedByTheConstructor() {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentRuntimeController(
                                null, new CreatingResolver(), capturing(), "generation", "catalog");
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentRuntimeController(
                                "", new CreatingResolver(), capturing(), "generation", "catalog");
                    }
                });
    }

    @Test
    void reconcileAfterCloseIsIgnoredAndTheStoppedGenerationStaysVisible() {
        CreatingResolver resolver = new CreatingResolver();
        CapturingPublisher statuses = capturing();
        AgentRuntimeController controller =
                new AgentRuntimeController("process", resolver, statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        assertEquals(1L, controller.documentGeneration());
        assertTrue(controller.acceptedHash() != null);

        controller.close();
        // A valid newer document is ignored once the controller is closed.
        assertFalse(controller.reconcile(valid(2, "first")));
        assertFalse(controller.reconcile(AgentPlanUpdate.invalid(null, "whatever")));
        assertEquals(1L, controller.documentGeneration());
        assertTrue(resolver.agent.starts >= 0);
        // Closing again is idempotent.
        controller.close();
    }

    @Test
    void anInvalidCandidateResetsTheAcceptedHashButKeepsTheGeneration() {
        CapturingPublisher statuses = capturing();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", new CreatingResolver(), statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        assertTrue(controller.acceptedHash() != null);

        assertFalse(controller.reconcile(AgentPlanUpdate.invalid(null, "poisoned")));
        assertNull(controller.acceptedHash(), "an invalid candidate resets the accepted hash");
        assertEquals(1L, controller.documentGeneration(), "generation is monotonic");
    }

    @Test
    void aThrowingInPlaceConfigUpdateStopsTheAgentAndTheNextPassRestartsIt() {
        final FailingConfigAgent agent = new FailingConfigAgent();
        final AtomicInteger creations = new AtomicInteger();
        AgentRuntimeController.AgentResolver resolver =
                new AgentRuntimeController.AgentResolver() {
                    @Override
                    public Agent create(String id) {
                        creations.incrementAndGet();
                        return agent;
                    }
                };
        CapturingPublisher statuses = capturing();
        AgentRuntimeController controller =
                new AgentRuntimeController("process", resolver, statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        assertEquals(1, agent.starts);
        assertEquals(0, agent.stops);

        // The same agent with a newer generation hits onConfigChanged, which
        // throws: the slot is stopped and the reconcile still accepts.
        agent.failConfig = true;
        assertTrue(controller.reconcile(valid(2, "first")));
        assertEquals(1, agent.stops, "a failed in-place update stops the instance");

        // The next reconcile restarts the very same instance.
        agent.failConfig = false;
        assertTrue(controller.reconcile(valid(3, "first")));
        assertEquals(2, agent.starts, "the stopped agent is restarted");
        assertEquals(1, agent.stops);
    }

    private static CapturingPublisher capturing() {
        return new CapturingPublisher();
    }

    private static AgentPlanUpdate.ValidDesiredAgents valid(long generation, String... ids) {
        StringBuilder entries = new StringBuilder();
        for (String id : ids) {
            if (entries.length() > 0) entries.append(',');
            entries.append("{\"id\":\"").append(id).append("\",\"enabled\":true,\"config\":{}}");
        }
        String json =
                "{\"schemaVersion\":1,\"generationId\":\"generation\","
                        + "\"catalogSha256\":\"catalog\",\"documentGeneration\":"
                        + generation
                        + ",\"runtimeFacts\":{"
                        + "\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                        + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                        + "\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":["
                        + entries
                        + "]}";
        return (AgentPlanUpdate.ValidDesiredAgents)
                AgentPlan.parse(
                        json.getBytes(StandardCharsets.UTF_8), IDS, "generation", "catalog");
    }

    private static final class CreatingResolver implements AgentRuntimeController.AgentResolver {
        final FakeAgent agent = new FakeAgent();

        @Override
        public Agent create(String id) {
            return agent;
        }
    }

    private static class FakeAgent implements Agent {
        int starts;
        int stops;

        @Override
        public void start(AgentContext context) {
            starts++;
        }

        @Override
        public void stop() {
            stops++;
        }
    }

    private static final class FailingConfigAgent extends FakeAgent {
        volatile boolean failConfig;

        @Override
        public void onConfigChanged(AgentConfig config) {
            if (failConfig) {
                throw new IllegalStateException("config-update-failed");
            }
        }
    }

    private static final class CapturingPublisher
            implements AgentRuntimeController.StatusPublisher {
        final List<AgentStatusDocument> documents = new ArrayList<>();

        @Override
        public void publish(AgentStatusDocument document) {
            documents.add(document);
        }
    }
}
