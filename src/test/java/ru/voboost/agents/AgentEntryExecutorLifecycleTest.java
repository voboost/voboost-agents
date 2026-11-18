package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Regression coverage for executor ownership through the public {@link AgentEntry} lifecycle. */
final class AgentEntryExecutorLifecycleTest {
    private static final String PROCESS = "executor.lifecycle.process";
    private static final String OTHER_PROCESS = "executor.lifecycle.other";
    private static final String AGENT_ID = "executor-lifecycle-agent";
    private static final String EXECUTOR_ID = "executor-lifecycle-executor";
    private static final String OTHER_EXECUTOR_ID = "executor-lifecycle-other-executor";
    private static final String ASYNC_AGENT_ID = "executor-lifecycle-async-agent";
    private static final List<String> EVENTS =
            Collections.synchronizedList(new ArrayList<String>());
    private static final AtomicBoolean EXECUTOR_LIVE = new AtomicBoolean();
    private static final AtomicInteger EXECUTOR_STARTS = new AtomicInteger();
    private static final AtomicInteger EXECUTOR_STOPS = new AtomicInteger();
    private static final AtomicInteger OTHER_EXECUTOR_STARTS = new AtomicInteger();
    private static final AtomicInteger ASYNC_AGENT_INSTANCES = new AtomicInteger();
    private static volatile CountDownLatch ALLOW_ASYNC_CLEANUP;

    public static final class RecordingExecutor implements AgentExecutor {
        @Override
        public void start(AgentContext context) {
            EXECUTOR_STARTS.incrementAndGet();
            EXECUTOR_LIVE.set(true);
            EVENTS.add("executor-start");
        }

        @Override
        public void stop() {
            EXECUTOR_STOPS.incrementAndGet();
            EXECUTOR_LIVE.set(false);
            EVENTS.add("executor-stop");
        }
    }

    public static final class RecordingAgent implements Agent {
        @Override
        public void start(AgentContext context) {
            EVENTS.add(EXECUTOR_LIVE.get() ? "agent-start-ready" : "agent-start-unready");
        }

        @Override
        public void onConfigChanged(AgentConfig config) {
            EVENTS.add("agent-update");
        }

        @Override
        public void stop() {
            EVENTS.add("agent-stop");
        }
    }

    public static final class OtherProcessExecutor implements AgentExecutor {
        @Override
        public void start(AgentContext context) {
            OTHER_EXECUTOR_STARTS.incrementAndGet();
        }

        @Override
        public void stop() {}
    }

    public static final class DeferredCleanupAgent implements AgentAsync {
        private final int ordinal = ASYNC_AGENT_INSTANCES.incrementAndGet();
        private int stops;

        @Override
        public AgentStartHandle startAsync(
                AgentContext context, long lifecycleGeneration, AgentReadinessCallback callback) {
            callback.ready(new org.json.JSONObject());
            return AgentStartHandle.NONE;
        }

        @Override
        public void stop() {
            stops++;
            if (ordinal != 1) return;
            if (stops == 1) throw new IllegalStateException("controlled-async-cleanup-pending");
            try {
                if (!ALLOW_ASYNC_CLEANUP.await(3, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("controlled-async-cleanup-timeout");
                }
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("controlled-async-cleanup-interrupted", failure);
            }
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        resetEntry();
        AgentRegistry.clear();
        EVENTS.clear();
        EXECUTOR_LIVE.set(false);
        EXECUTOR_STARTS.set(0);
        EXECUTOR_STOPS.set(0);
        OTHER_EXECUTOR_STARTS.set(0);
        ASYNC_AGENT_INSTANCES.set(0);
        ALLOW_ASYNC_CLEANUP = new CountDownLatch(1);
        setField(
                "processNameResolver",
                new AgentEntry.ProcessNameResolver() {
                    @Override
                    public String resolve() {
                        return PROCESS;
                    }
                });
        setField(
                "statusSink",
                new AgentEntry.StatusSink() {
                    @Override
                    public void publish(AgentStatusDocument document) {}
                });
        AgentEntry.registerModule(
                AGENT_ID,
                RecordingAgent.class.getName(),
                new String[] {PROCESS},
                RecordingAgent.class.getClassLoader());
        AgentEntry.registerExecutor(
                EXECUTOR_ID,
                RecordingExecutor.class.getName(),
                new String[] {PROCESS},
                RecordingExecutor.class.getClassLoader());
        AgentEntry.registerExecutor(
                OTHER_EXECUTOR_ID,
                OtherProcessExecutor.class.getName(),
                new String[] {OTHER_PROCESS},
                OtherProcessExecutor.class.getClassLoader());
        AgentEntry.registerGeneration("generation", "catalog");
    }

    @AfterEach
    void tearDown() throws Exception {
        AgentEntry.stopRuntime();
        AgentRegistry.clear();
        resetEntry();
    }

    @Test
    void validInitStartsExecutorBeforeCustomerAndOwnsItUntilStop() {
        AgentEntry.init(desired(1, "one"));

        assertEquals(Arrays.asList("executor-start", "agent-start-ready"), snapshotEvents());
        assertEquals(1, EXECUTOR_STARTS.get());
        assertEquals(0, OTHER_EXECUTOR_STARTS.get());

        AgentEntry.stopRuntime();

        assertEquals(1, EXECUTOR_STOPS.get());
        assertFalse(EXECUTOR_LIVE.get());
    }

    @Test
    void invalidInitDoesNotStartExecutor() {
        AgentEntry.init("not-json");

        assertEquals(0, EXECUTOR_STARTS.get());
        assertFalse(EXECUTOR_LIVE.get());
    }

    @Test
    void missingGenerationIdentityDoesNotStartExecutor() throws Exception {
        setField("generationId", null);
        setField("catalogSha256", null);

        AgentEntry.init(desired(1, "one"));

        assertEquals(0, EXECUTOR_STARTS.get());
        assertFalse(EXECUTOR_LIVE.get());
    }

    @Test
    void liveDesiredUpdateDoesNotRestartExecutor() {
        AgentEntry.init(desired(1, "one"));

        assertTrue(AgentEntry.applyDesiredSnapshot(desired(2, "two")));
        assertEquals(1, EXECUTOR_STARTS.get());
        assertEquals(0, EXECUTOR_STOPS.get());
        assertTrue(snapshotEvents().contains("agent-update"));
    }

    @Test
    void replacementStopsOldExecutorBeforeStartingTheNextRuntime() throws Exception {
        AgentEntry.init(desired(1, "one"));

        AgentEntry.init(desired(2, "two"));

        awaitRecordingAgentStarts(2);
        List<String> events = snapshotEvents();
        int oldStop = events.indexOf("executor-stop");
        int replacementStart = events.lastIndexOf("executor-start");
        int replacementAgentStart = events.lastIndexOf("agent-start-ready");
        assertTrue(oldStop >= 0);
        assertTrue(oldStop < replacementStart);
        assertTrue(replacementStart < replacementAgentStart);
        assertEquals(2, EXECUTOR_STARTS.get());
        assertEquals(1, EXECUTOR_STOPS.get());
    }

    @Test
    void asyncCleanupAcknowledgementGatesReplacementExecutorStart() throws Exception {
        AgentEntry.registerModule(
                ASYNC_AGENT_ID,
                DeferredCleanupAgent.class.getName(),
                new String[] {PROCESS},
                DeferredCleanupAgent.class.getClassLoader());
        AgentEntry.init(desiredWithAgent(ASYNC_AGENT_ID, 1));
        assertEquals(1, EXECUTOR_STARTS.get());

        AgentEntry.init(desiredWithAgent(ASYNC_AGENT_ID, 2));

        assertEquals(1, EXECUTOR_STARTS.get());
        assertEquals(1, EXECUTOR_STOPS.get());
        Thread.sleep(100L);
        assertEquals(1, EXECUTOR_STARTS.get());

        ALLOW_ASYNC_CLEANUP.countDown();
        awaitExecutorStarts(2);
        Thread.sleep(100L);
        assertEquals(2, EXECUTOR_STARTS.get());
        assertEquals(2, ASYNC_AGENT_INSTANCES.get());
    }

    private static void awaitRecordingAgentStarts(int expected) throws InterruptedException {
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (Collections.frequency(snapshotEvents(), "agent-start-ready") < expected
                && System.nanoTime() < deadlineNanos) {
            Thread.sleep(10L);
        }
        assertEquals(expected, Collections.frequency(snapshotEvents(), "agent-start-ready"));
    }

    private static void awaitExecutorStarts(int expected) throws InterruptedException {
        long deadlineNanos = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
        while (EXECUTOR_STARTS.get() < expected && System.nanoTime() < deadlineNanos) {
            Thread.sleep(10L);
        }
        assertEquals(expected, EXECUTOR_STARTS.get());
    }

    private static List<String> snapshotEvents() {
        synchronized (EVENTS) {
            return new ArrayList<>(EVENTS);
        }
    }

    private static String desired(long documentGeneration, String token) {
        return desiredWithAgent(AGENT_ID, documentGeneration, token);
    }

    private static String desiredWithAgent(String agentId, long documentGeneration) {
        return desiredWithAgent(agentId, documentGeneration, "token");
    }

    private static String desiredWithAgent(String agentId, long documentGeneration, String token) {
        return "{\"schemaVersion\":1,\"generationId\":\"generation\","
                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":"
                + documentGeneration
                + ",\"runtimeFacts\":{"
                + "\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                + "\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[{\"id\":\""
                + agentId
                + "\",\"enabled\":true,\"config\":{\"token\":\""
                + token
                + "\"}}]}";
    }

    private static void resetEntry() throws Exception {
        setField("initialized", Boolean.FALSE);
        setField("controller", null);
        setField("controllerPublisher", null);
        setField("retiringController", null);
        setField("retiringPublisher", null);
        setField("pendingDesiredJson", null);
        setField("pendingInitRequested", Boolean.FALSE);
        setField("runtimeGeneration", Long.valueOf(0L));
        setField("generationId", null);
        setField("catalogSha256", null);
        setField("handoffObserver", null);
        setField("statusQueueObserver", null);
        ((List<?>) field("executors")).clear();
        ((AgentFaultBudget) field("executorBudget")).clear(EXECUTOR_ID);
        ((AgentFaultBudget) field("executorBudget")).clear(OTHER_EXECUTOR_ID);
    }

    private static Object field(String name) throws Exception {
        Field field = AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static void setField(String name, Object value) throws Exception {
        Field field = AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}
