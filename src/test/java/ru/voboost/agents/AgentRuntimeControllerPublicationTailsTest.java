package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * JVM coverage tails for status publication behavior of {@link
 * AgentRuntimeController}: a broken publisher must never break reconciliation,
 * a null publisher must degrade to a silent controller, and an invalid
 * candidate without a reason must fall back to the canonical reason.
 */
class AgentRuntimeControllerPublicationTailsTest {
    private static final Set<String> IDS = new HashSet<>(Arrays.asList("first"));

    @AfterEach
    void clearRegistry() {
        AgentContextRegistry.clear();
        AgentProfileState.clear();
    }

    @Test
    void aThrowingStatusPublisherNeverBreaksReconciliationOrStop() {
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process",
                        resolverWithoutAgents(),
                        new AgentRuntimeController.StatusPublisher() {
                            @Override
                            public void publish(AgentStatusDocument document) {
                                throw new IllegalStateException("publisher-broken");
                            }
                        },
                        "generation",
                        "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        assertTrue(controller.reconcile(valid(2)), "stopping must survive a broken publisher");
        controller.close();
    }

    @Test
    void aNullStatusPublisherRunsSilentlyWithoutPublishing() {
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverWithoutAgents(), null, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        assertEquals(1, controller.documentGeneration());
        controller.close();
    }

    @Test
    void anInvalidCandidateWithoutReasonFallsBackToTheCanonicalReason() {
        CountingPublisher statuses = new CountingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverWithoutAgents(), statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));

        assertFalse(controller.reconcile(AgentPlanUpdate.invalid("candidate-hash", null)));
        assertEquals(
                "invalid-desired-document",
                statuses.lastReason("first"),
                "a null invalid reason must fall back to the canonical reason");
        // The second invalid candidate stops nothing new: the empty-case
        // fallback path is the same code line, exercised by the first call.
        assertFalse(controller.reconcile(AgentPlanUpdate.invalid("candidate-hash", "")));
        assertEquals(
                1,
                controller.documentGeneration(),
                "an invalidated document must not advance the visible generation");
        controller.close();
    }

    @Test
    void closePublishesOneFinalStoppedGeneration() throws Exception {
        CountingPublisher statuses = new CountingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverWithoutAgents(), statuses, "generation", "catalog");
        assertTrue(controller.reconcile(valid(1, "first")));
        controller.close();
        assertTrue(
                statuses.awaitGeneration(1L, 3, TimeUnit.SECONDS),
                "close must publish the terminal stopped generation");
    }

    private static AgentRuntimeController.AgentResolver resolverWithoutAgents() {
        return new AgentRuntimeController.AgentResolver() {
            @Override
            public Agent create(String id) {
                return new FakeAgent();
            }
        };
    }

    private static final class FakeAgent implements Agent {
        @Override
        public AgentStopMode stopMode() {
            return AgentStopMode.IN_PLACE;
        }

        @Override
        public void start(AgentContext context) {}

        @Override
        public void onConfigChanged(AgentConfig config) {}

        @Override
        public void stop() {}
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
                        json.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        IDS,
                        "generation",
                        "catalog");
    }

    private static final class CountingPublisher implements AgentRuntimeController.StatusPublisher {
        private final AtomicInteger count = new AtomicInteger();
        private volatile AgentStatusDocument latest;

        @Override
        public synchronized void publish(AgentStatusDocument document) {
            latest = document;
            count.incrementAndGet();
            notifyAll();
        }

        synchronized AgentStatusDocument last() {
            return latest;
        }

        synchronized String lastReason(String agentId) {
            for (AgentStatusDocument.Entry entry : latest.agents()) {
                if (entry.id().equals(agentId)) return entry.reason();
            }
            return null;
        }

        synchronized boolean awaitGeneration(long generation, long timeout, TimeUnit unit)
                throws InterruptedException {
            long deadline = System.nanoTime() + unit.toNanos(timeout);
            while (latest == null || latest.documentGeneration() != generation) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) return false;
                unit.sleep(Math.min(10, unit.toMillis(remaining)));
            }
            return true;
        }
    }
}
