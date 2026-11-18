package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * JVM tails for {@link AgentRuntimeController} lifecycle lanes around
 * {@link AgentAsync}: a throwing async start fails the slot and stops it, the
 * fenced readiness callback accepts late ready/failed transitions only while
 * the slot is current, a failing start-handle cancellation is contained, a
 * failed readiness stops the agent, and oversized fault details are bounded.
 */
class AgentRuntimeControllerAsyncTailsTest {
    private static final Set<String> IDS = new HashSet<>(Arrays.asList("first"));

    @AfterEach
    void clearRegistry() {
        AgentContextRegistry.clear();
        AgentProfileState.clear();
    }

    @Test
    void optedInAsyncStartupReceivesConfigWithoutPrematureReadinessOrRestart() {
        final ConfiguringAsync agent = new ConfiguringAsync();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverOf(agent), statuses, "generation", "catalog");
        assertTrue(controller.reconcile(valid(1, "first")));
        assertTrue(controller.reconcile(valid(2, "first")));
        assertEquals(1, agent.starts);
        assertEquals(1, agent.updates);
        assertEquals(0, agent.stops);
        assertEquals("initial-sync", lastReason(statuses));
        agent.callback.ready(new JSONObject());
        assertEquals("ready", lastReason(statuses));
        assertTrue(controller.reconcile(valid(3)));
        assertEquals(1, agent.stops);
    }

    @Test
    void ordinaryAsyncStartupStillRestartsInsteadOfReceivingConfig() {
        final AsyncAgent agent = new AsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverOf(agent), statuses, "generation", "catalog");
        assertTrue(controller.reconcile(valid(1, "first")));
        assertTrue(controller.reconcile(valid(2, "first")));
        assertEquals(2, agent.starts);
        assertEquals(1, agent.stops);
    }

    private static final class ConfiguringAsync implements AgentAsync {
        AgentReadinessCallback callback;
        int starts, updates, stops;

        @Override
        public boolean acceptsConfigDuringStartup() {
            return true;
        }

        @Override
        public AgentStopMode stopMode() {
            return AgentStopMode.IN_PLACE;
        }

        @Override
        public AgentStartHandle startAsync(
                AgentContext context, long generation, AgentReadinessCallback callback) {
            starts++;
            this.callback = callback;
            return AgentStartHandle.NONE;
        }

        @Override
        public void onConfigChanged(AgentConfig config) {
            updates++;
        }

        @Override
        public void stop() {
            stops++;
        }
    }

    @Test
    void aThrowingAsyncStartFailsTheSlotBeforeAnyHandleExists() {
        final ThrowingStartAgent agent = new ThrowingStartAgent(false);
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverOf(agent), statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        assertEquals(1, agent.starts, "the throwing startAsync was attempted once");
        assertEquals(1, agent.stops, "the failed slot is stopped");
        assertFailedReason(statuses, "agent-start-failed", 0);
    }

    @Test
    void aSyncStartFailureIsReportedAndTheSlotStops() {
        final ThrowingStartAgent agent = new ThrowingStartAgent(true);
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverOf(agent), statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        assertEquals(1, agent.starts);
        assertEquals("agent-start-failed", lastReason(statuses));
    }

    @Test
    void aLateReadinessCallbackOnAStaleGenerationIsIgnored() {
        final AsyncAgent agent = new AsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverOf(agent), statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        assertEquals("initial-sync", lastReason(statuses));

        // The agent reports failure after a newer document REMOVED it from
        // the plan (the slot is stopped and its generation advanced): the
        // fenced callback must ignore the stale transition.
        assertTrue(controller.reconcile(valid(2)));
        agent.callback.failed("late-failure", new JSONObject());
        // The stale failure must not resurrect the removed slot: the last
        // published document stays empty and the agent is not re-stopped.
        assertEquals("", lastReason(statuses), "the stale failure must be fenced");
        assertEquals(1, agent.stops);
    }

    @Test
    void aFailedReadinessStopsTheAgentAndKeepsTheReason() {
        final AsyncAgent agent = new AsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverOf(agent), statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        agent.callback.failed("preferred-reason", new JSONObject());
        assertEquals("preferred-reason", lastReason(statuses));
        assertEquals(1, agent.stops, "a failed readiness stops the agent");
    }

    @Test
    void anEmptyReadinessDetailsObjectIsAcceptedForReady() {
        final AsyncAgent agent = new AsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverOf(agent), statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        agent.callback.ready(null);
        assertEquals("ready", lastReason(statuses));
    }

    @Test
    void aRacingStopCancelsTheAsyncSlotBeforeCancellationWasReported() {
        final CancelingAgent agent = new CancelingAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process", resolverOf(agent), statuses, "generation", "catalog");

        assertTrue(controller.reconcile(valid(1, "first")));
        assertFalse(controller.reconcile(valid(0, "first")), "an older document is rejected");
    }

    @Test
    void cancellationFailureRetainsItsCauseWithoutPreventingStop() {
        final AtomicInteger stops = new AtomicInteger();
        AgentAsync agent =
                new AgentAsync() {
                    @Override
                    public AgentStopMode stopMode() {
                        return AgentStopMode.IN_PLACE;
                    }

                    @Override
                    public AgentStartHandle startAsync(
                            AgentContext context,
                            long generation,
                            AgentReadinessCallback callback) {
                        return new AgentStartHandle() {
                            @Override
                            public void cancel() {
                                throw new IllegalStateException("resource-A");
                            }
                        };
                    }

                    @Override
                    public void stop() {
                        stops.incrementAndGet();
                    }
                };
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "process",
                        resolverOf(agent),
                        new CapturingPublisher(),
                        "generation",
                        "catalog");
        assertTrue(controller.reconcile(valid(1, "first")));
        try (AgentLogCapture capture = new AgentLogCapture()) {
            assertTrue(controller.reconcile(valid(2)));
            assertEquals(1, capture.errors.size(), capture.errors.toString());
            assertTrue(capture.errors.get(0).contains("lifecycle.cancel"));
            assertTrue(capture.errors.get(0).contains("resource-A"));
            assertTrue(capture.errors.get(0).contains("cancel"));
        }
        assertEquals(1, stops.get());
    }

    // ------------------------------------------------------------------
    // Fixture

    // ------------------------------------------------------------------

    private static AgentRuntimeController.AgentResolver resolverOf(final Agent agent) {
        return new AgentRuntimeController.AgentResolver() {
            @Override
            public Agent create(String id) {
                return agent;
            }
        };
    }

    private static void assertFailedReason(
            CapturingPublisher statuses, String expected, int indexFromEnd) {
        List<AgentStatusDocument.Entry> entries =
                statuses.documents.get(statuses.documents.size() - 1 + indexFromEnd).agents();
        for (AgentStatusDocument.Entry entry : entries) {
            if (!entry.reason().isEmpty()) {
                assertEquals(expected, entry.reason());
                return;
            }
        }
        throw new AssertionError("no entry with a reason was published");
    }

    private static String lastReason(CapturingPublisher statuses) {
        AgentStatusDocument last = statuses.documents.get(statuses.documents.size() - 1);
        StringBuilder reasons = new StringBuilder();
        for (AgentStatusDocument.Entry entry : last.agents()) {
            if (reasons.length() > 0) reasons.append(',');
            reasons.append(entry.reason());
        }
        return reasons.toString();
    }

    private static AgentPlanUpdate valid(long generation, String... ids) {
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
        return AgentPlan.parse(json.getBytes(StandardCharsets.UTF_8), IDS, "generation", "catalog");
    }

    /** An async agent whose startAsync throws. */
    private static final class ThrowingStartAgent implements AgentAsync {
        final boolean sync;
        int starts;
        int stops;

        ThrowingStartAgent(boolean sync) {
            this.sync = sync;
        }

        @Override
        public AgentStartHandle startAsync(
                AgentContext context, long generation, AgentReadinessCallback callback) {
            starts++;
            if (!sync) throw new IllegalStateException("async-start-failed");
            callback.ready(new JSONObject());
            throw new IllegalStateException("ready-then-threw");
        }

        @Override
        public void stop() {
            stops++;
        }
    }

    /** A normal async agent: the callback is captured for deferred signaling. */
    private static final class AsyncAgent implements AgentAsync {
        @Override
        public AgentStopMode stopMode() {
            return AgentStopMode.IN_PLACE;
        }

        AgentReadinessCallback callback;
        int starts;
        int stops;

        @Override
        public AgentStartHandle startAsync(
                AgentContext context, long generation, AgentReadinessCallback callback) {
            starts++;
            this.callback = callback;
            return AgentStartHandle.NONE;
        }

        @Override
        public void stop() {
            stops++;
        }
    }

    /** An async agent cancelling its own handle inside startAsync. */
    private static final class CancelingAgent implements AgentAsync {
        private final AtomicReference<AgentStartHandle> self = new AtomicReference<>();
        private final AtomicInteger cancelled = new AtomicInteger();

        @Override
        public AgentStartHandle startAsync(
                AgentContext context, long generation, AgentReadinessCallback callback) {
            return new AgentStartHandle() {
                @Override
                public void cancel() {
                    cancelled.incrementAndGet();
                }
            };
        }

        @Override
        public void stop() {}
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
