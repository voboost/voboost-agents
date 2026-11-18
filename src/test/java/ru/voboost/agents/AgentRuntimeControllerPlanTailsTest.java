package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * JVM coverage tails for {@link AgentRuntimeController#reconcile}: the
 * defensive fallbacks a corrupted plan pipeline can hit — an
 * invalid-desired-agents reason that is null or empty — plus the start-lane
 * failure containment for a resolver that cannot create the declared agent
 * and for a synchronous agent whose start throws an ordinary failure. The
 * unknown-update-subtype branch stays uncovered: the AgentPlanUpdate
 * constructor is private, so the compiler already closes that hierarchy.
 */
class AgentRuntimeControllerPlanTailsTest {
    private static final Set<String> IDS = new HashSet<>(Arrays.asList("first", "second"));

    @AfterEach
    void clearRegistry() {
        AgentContextRegistry.clear();
        AgentProfileState.clear();
    }

    @Test
    void aNullInvalidReasonFallsBackToTheGenericReason() {
        FakeAgent agent = new FakeAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", new FixedResolver(agent), statuses, "generation", "catalog");
        assertTrue(controller.reconcile(valid(1, "first")));

        controller.reconcile(AgentPlanUpdate.invalid("candidate", null));

        assertEquals(1, agent.stops);
        assertEquals("invalid-desired-document", statuses.last().agents().get(0).reason());
    }

    @Test
    void anEmptyInvalidReasonFallsBackToTheGenericReason() {
        FakeAgent agent = new FakeAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", new FixedResolver(agent), statuses, "generation", "catalog");
        assertTrue(controller.reconcile(valid(1, "first")));

        controller.reconcile(AgentPlanUpdate.invalid("candidate", ""));

        assertEquals("invalid-desired-document", statuses.last().agents().get(0).reason());
    }

    @Test
    void aResolverThatCannotCreateTheDeclaredAgentFailsTheSlotWithoutExploding() {
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process",
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                return null;
                            }
                        },
                        statuses,
                        "generation",
                        "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));

        // The agent id is unknown to the resolver: the start lane fails the
        // slot with the bounded reason instead of throwing.
        assertEquals("failed", statuses.last().agents().get(0).state());
        assertEquals("unknown-agent-id", statuses.last().agents().get(0).reason());
    }

    @Test
    void aThrowingSynchronousStartIsContainedAsAFailedSlotThatStopsTheInstance() {
        ThrowingStartAgent agent = new ThrowingStartAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", new FixedResolver(agent), statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));

        assertEquals(1, agent.starts);
        assertEquals(1, agent.stops, "the contained failure stops the half-started instance");
        assertEquals("failed", statuses.last().agents().get(0).state());
        assertEquals("agent-start-failed", statuses.last().agents().get(0).reason());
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

    private static final class FixedResolver implements AgentRuntimeController.AgentResolver {
        private final Agent agent;

        FixedResolver(Agent agent) {
            this.agent = agent;
        }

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

        @Override
        public void onConfigChanged(AgentConfig config) {}
    }

    private static final class ThrowingStartAgent extends FakeAgent {
        @Override
        public void start(AgentContext context) {
            super.start(context);
            throw new IllegalStateException("boom");
        }
    }

    private static final class CapturingPublisher
            implements AgentRuntimeController.StatusPublisher {
        final List<AgentStatusDocument> documents = new ArrayList<>();

        @Override
        public void publish(AgentStatusDocument document) {
            documents.add(document);
        }

        AgentStatusDocument last() {
            return documents.get(documents.size() - 1);
        }
    }
}
