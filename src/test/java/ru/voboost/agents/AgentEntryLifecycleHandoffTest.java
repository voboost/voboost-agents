package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

final class AgentEntryLifecycleHandoffTest {
    private static final String PROCESS = "test.process";
    private static final String ID = "handoff-agent";
    private final AtomicInteger creations = new AtomicInteger();
    private final AtomicReference<String> lastConfig = new AtomicReference<>();
    private volatile StopMode stopMode;
    private volatile CountDownLatch replacementStarted;
    private volatile CountDownLatch allowCleanup;
    private volatile CountDownLatch handoffTerminal;
    private final AtomicReference<String> lastStatusReason = new AtomicReference<>();

    @BeforeEach
    void setUp() throws Exception {
        resetEntry();
        AgentRegistry.clear();
        AgentRegistry.register(
                ID,
                PROCESS,
                new AgentRegistry.AgentFactory() {
                    @Override
                    public Agent create() {
                        int ordinal = creations.incrementAndGet();
                        return new HandoffAgent(ordinal);
                    }
                });
        setField(
                "processNameResolver",
                new AgentEntry.ProcessNameResolver() {
                    @Override
                    public String resolve() {
                        return PROCESS;
                    }
                });
        handoffTerminal = new CountDownLatch(1);
        setField(
                "handoffObserver",
                new AgentEntry.HandoffObserver() {
                    @Override
                    public void terminal(boolean cleanupComplete) {
                        handoffTerminal.countDown();
                    }
                });
        setField(
                "statusSink",
                new AgentEntry.StatusSink() {
                    @Override
                    public void publish(AgentStatusDocument document) {
                        if (!document.agents().isEmpty()) {
                            lastStatusReason.set(document.agents().get(0).reason());
                        }
                    }
                });
        AgentEntry.registerGeneration("generation", "catalog");
    }

    @AfterEach
    void tearDown() throws Exception {
        AgentEntry.stopRuntime();
        AgentRegistry.clear();
        resetEntry();
    }

    @Test
    void latestInitStartsOnlyAfterPriorCleanupAcknowledgement() throws Exception {
        stopMode = StopMode.FAIL_ONCE;
        replacementStarted = new CountDownLatch(1);
        allowCleanup = new CountDownLatch(1);
        AgentEntry.init(desired(1, "first"));

        AgentEntry.init(desired(2, "superseded"));
        AgentEntry.init(desired(3, "latest"));

        assertEquals(1, creations.get(), "replacement must not overlap cleanup-pending owner");
        assertEquals(1L, longField("runtimeGeneration"));
        allowCleanup.countDown();
        assertTrue(replacementStarted.await(3, TimeUnit.SECONDS));
        assertEquals(2, creations.get());
        assertEquals("latest", lastConfig.get());
        assertEquals(2L, longField("runtimeGeneration"));
    }

    @Test
    void terminalCleanupFailureKeepsStatusOwnerAndBlocksReplacement() throws Exception {
        stopMode = StopMode.ALWAYS_FAIL;
        AgentEntry.init(desired(1, "first"));

        AgentEntry.init(desired(2, "blocked"));

        assertTrue(handoffTerminal.await(3, TimeUnit.SECONDS));
        assertEquals(1, creations.get());
        assertEquals(1L, longField("runtimeGeneration"));
        assertNull(field("controller"));
        assertNotNull(field("retiringController"));
        assertEquals("blocked", pendingConfig());
        assertEquals("agent-cleanup-failed", lastStatusReason.get());
    }

    @Test
    void stopRuntimeCancelsPendingReplacementButRetainsCleanupAuthority() throws Exception {
        stopMode = StopMode.FAIL_ONCE;
        replacementStarted = new CountDownLatch(1);
        allowCleanup = new CountDownLatch(1);
        AgentEntry.init(desired(1, "first"));
        AgentEntry.init(desired(2, "pending"));

        AgentEntry.stopRuntime();
        allowCleanup.countDown();

        assertTrue(handoffTerminal.await(3, TimeUnit.SECONDS));
        assertEquals(1, creations.get());
        assertEquals(1L, longField("runtimeGeneration"));
        assertNull(field("controller"));
        // finishRetiring signals the handoff observer before releasing the retired
        // controller, so the release is awaited rather than assumed racing-free.
        assertTrue(awaitNullField("retiringController", 3, TimeUnit.SECONDS));
        assertNull(field("pendingDesiredJson"));
    }

    @Test
    void retryableCleanupStatusDrainsInFifoOrderBeforeHandoff() throws Exception {
        stopMode = StopMode.FAIL_ONCE;
        allowCleanup = new CountDownLatch(1);
        replacementStarted = new CountDownLatch(1);
        BlockingStatusSink sink = new BlockingStatusSink("agent-cleanup-pending");
        setField("statusSink", sink);
        setField(
                "statusQueueObserver",
                new AgentEntry.StatusQueueObserver() {
                    @Override
                    public void enqueued(AgentStatusDocument document) {
                        if (document.agents().isEmpty()) sink.emptyQueued.countDown();
                    }
                });
        AgentEntry.init(desired(1, "first"));
        assertTrue(sink.ready.await(3, TimeUnit.SECONDS));

        AgentEntry.init(desired(2, "latest"));
        assertTrue(sink.blocked.await(3, TimeUnit.SECONDS));
        allowCleanup.countDown();
        assertTrue(sink.emptyQueued.await(3, TimeUnit.SECONDS));
        assertEquals(1, creations.get());
        assertEquals(1L, longField("runtimeGeneration"));

        sink.release.countDown();
        assertTrue(replacementStarted.await(3, TimeUnit.SECONDS));
        assertTrue(sink.indexOf("agent-cleanup-pending") < sink.indexOf("empty"));
    }

    @Test
    void immediateCloseWaitsForOrderedStatusDrainBeforeReplacement() throws Exception {
        replacementStarted = new CountDownLatch(1);
        BlockingStatusSink sink = new BlockingStatusSink("empty");
        setField("statusSink", sink);
        AgentEntry.init(desired(1, "first"));
        assertTrue(sink.ready.await(3, TimeUnit.SECONDS));

        AgentEntry.init(desired(2, "latest"));
        assertTrue(sink.blocked.await(3, TimeUnit.SECONDS));
        assertEquals(1, creations.get());
        assertEquals(1L, longField("runtimeGeneration"));

        sink.release.countDown();
        assertTrue(replacementStarted.await(3, TimeUnit.SECONDS));
        assertTrue(sink.indexOf("ready") < sink.indexOf("empty"));
    }

    @Test
    void unavailableProcessKeepsLatestInitRetryableWithoutAdvancingGeneration() throws Exception {
        FailureStatusSink sink = new FailureStatusSink();
        setField("statusSink", sink);
        setField("processNameResolver", fixedProcessResolver(null));

        AgentEntry.init(desired(1, "unresolved"));

        assertTrue(sink.published.await(3, TimeUnit.SECONDS));
        assertEquals("process-name-unavailable", sink.reason.get());
        assertEquals(0L, longField("runtimeGeneration"));
        assertNull(field("controller"));
        assertTrue(((Boolean) field("pendingInitRequested")).booleanValue());

        setField("processNameResolver", fixedProcessResolver(PROCESS));
        AgentEntry.init(desired(2, "latest"));
        assertEquals(1, creations.get());
        assertEquals("latest", lastConfig.get());
        assertEquals(1L, longField("runtimeGeneration"));
    }

    @Test
    void throwingProcessResolverKeepsLatestInitRetryableAndFatalEscapes() throws Exception {
        FailureStatusSink sink = new FailureStatusSink();
        setField("statusSink", sink);
        setField(
                "processNameResolver",
                new AgentEntry.ProcessNameResolver() {
                    @Override
                    public String resolve() {
                        throw new IllegalStateException("resolver-failed");
                    }
                });

        AgentEntry.init(desired(1, "throwing"));
        assertTrue(sink.published.await(3, TimeUnit.SECONDS));
        assertEquals("process-name-resolution-failed", sink.reason.get());
        assertEquals(0L, longField("runtimeGeneration"));

        setField(
                "processNameResolver",
                new AgentEntry.ProcessNameResolver() {
                    @Override
                    public String resolve() {
                        throw new FatalVmError();
                    }
                });
        assertThrows(
                FatalVmError.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.init(desired(2, "fatal"));
                    }
                });
        assertEquals(0L, longField("runtimeGeneration"));
        assertNull(field("controller"));
    }

    @Test
    void fatalRetirementPublicationReleasesWorkerButRetainsCleanupOwnership() throws Exception {
        final CountDownLatch fatalSeen = new CountDownLatch(1);
        setField(
                "statusSink",
                new AgentEntry.StatusSink() {
                    @Override
                    public void publish(AgentStatusDocument document) {
                        if (document.agents().isEmpty()) {
                            fatalSeen.countDown();
                            throw new FatalVmError();
                        }
                    }
                });
        AgentEntry.init(desired(1, "first"));

        AgentEntry.init(desired(2, "blocked"));

        assertTrue(fatalSeen.await(3, TimeUnit.SECONDS));
        Object publisher = field("retiringPublisher");
        assertTrue(awaitBooleanField(publisher, "fatalPublication", true));
        assertFalse(booleanField(publisher, "workerRunning"));
        assertNotNull(field("retiringController"));
        assertEquals(1, creations.get());
        assertEquals(1L, longField("runtimeGeneration"));
    }

    @Test
    void blockedStandaloneFailureFloodUsesOneBoundedWorkerQueue() throws Exception {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger concurrent = new AtomicInteger();
        final AtomicInteger maximumConcurrent = new AtomicInteger();
        setField("processNameResolver", fixedProcessResolver(null));
        setField(
                "statusSink",
                new AgentEntry.StatusSink() {
                    @Override
                    public void publish(AgentStatusDocument document) {
                        int active = concurrent.incrementAndGet();
                        maximumConcurrent.set(Math.max(maximumConcurrent.get(), active));
                        entered.countDown();
                        try {
                            release.await(3, TimeUnit.SECONDS);
                        } catch (InterruptedException failure) {
                            Thread.currentThread().interrupt();
                        } finally {
                            concurrent.decrementAndGet();
                        }
                    }
                });
        AgentEntry.init(desired(1, "first"));
        assertTrue(entered.await(3, TimeUnit.SECONDS));

        for (int index = 0; index < 256; index++) AgentEntry.init(desired(index + 2, "queued"));

        Object publisher = field("standaloneStatusPublisher");
        assertTrue(((java.util.Deque<?>) objectField(publisher, "queue")).size() <= 64);
        assertEquals(1, maximumConcurrent.get());
        release.countDown();
    }

    private final class HandoffAgent implements Agent {
        private final int ordinal;
        private int stops;

        HandoffAgent(int ordinal) {
            this.ordinal = ordinal;
        }

        @Override
        public void start(AgentContext context) throws Throwable {
            lastConfig.set(new JSONObject(context.config().raw()).optString("token"));
            if (ordinal > 1 && replacementStarted != null) replacementStarted.countDown();
        }

        @Override
        public void stop() {
            stops++;
            if (stopMode == StopMode.FAIL_ONCE && stops > 1 && allowCleanup != null) {
                try {
                    if (!allowCleanup.await(3, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("controlled-cleanup-timeout");
                    }
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("controlled-cleanup-interrupted", failure);
                }
            }
            if (stopMode == StopMode.ALWAYS_FAIL
                    || (stopMode == StopMode.FAIL_ONCE && stops == 1)) {
                throw new IllegalStateException("controlled-cleanup-failure");
            }
        }
    }

    private enum StopMode {
        FAIL_ONCE,
        ALWAYS_FAIL
    }

    private static AgentEntry.ProcessNameResolver fixedProcessResolver(final String process) {
        return new AgentEntry.ProcessNameResolver() {
            @Override
            public String resolve() {
                return process;
            }
        };
    }

    private static final class FatalVmError extends VirtualMachineError {}

    private static final class FailureStatusSink implements AgentEntry.StatusSink {
        final CountDownLatch published = new CountDownLatch(1);
        final AtomicReference<String> reason = new AtomicReference<>();

        @Override
        public void publish(AgentStatusDocument document) {
            reason.set(document.agents().get(0).reason());
            published.countDown();
        }
    }

    private static final class BlockingStatusSink implements AgentEntry.StatusSink {
        final CountDownLatch ready = new CountDownLatch(1);
        final CountDownLatch blocked = new CountDownLatch(1);
        final CountDownLatch emptyQueued = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final List<String> reasons = new ArrayList<>();
        private final String blockedReason;

        BlockingStatusSink(String blockedReason) {
            this.blockedReason = blockedReason;
        }

        @Override
        public void publish(AgentStatusDocument document) {
            String reason =
                    document.agents().isEmpty() ? "empty" : document.agents().get(0).reason();
            synchronized (reasons) {
                reasons.add(reason);
            }
            if ("ready".equals(reason)) ready.countDown();
            if ("empty".equals(reason)) emptyQueued.countDown();
            if (!blockedReason.equals(reason)) return;
            blocked.countDown();
            try {
                if (!release.await(3, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("status-release-timeout");
                }
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("status-release-interrupted", failure);
            }
        }

        int indexOf(String reason) {
            synchronized (reasons) {
                return reasons.indexOf(reason);
            }
        }
    }

    private static String desired(long generation, String token) {
        return "{\"schemaVersion\":1,\"generationId\":\"generation\","
                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":"
                + generation
                + ",\"runtimeFacts\":{"
                + "\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                + "\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[{\"id\":\""
                + ID
                + "\",\"enabled\":true,\"config\":{\"token\":\""
                + token
                + "\"}}]}";
    }

    private static String pendingConfig() throws Exception {
        String pending = (String) field("pendingDesiredJson");
        return pending != null && pending.contains("blocked") ? "blocked" : null;
    }

    private static Object field(String name) throws Exception {
        Field field = AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static long longField(String name) throws Exception {
        return ((Long) field(name)).longValue();
    }

    private static Object objectField(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static boolean booleanField(Object owner, String name) throws Exception {
        return ((Boolean) objectField(owner, name)).booleanValue();
    }

    private static boolean awaitBooleanField(Object owner, String name, boolean expected)
            throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (booleanField(owner, name) == expected) return true;
            Thread.yield();
        }
        return booleanField(owner, name) == expected;
    }

    private static boolean awaitNullField(String name, long timeout, TimeUnit unit)
            throws Exception {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        while (field(name) != null) {
            if (System.nanoTime() >= deadline) return false;
            Thread.yield();
        }
        return true;
    }

    private static void setField(String name, Object value) throws Exception {
        Field field = AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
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
        setField(
                "statusSink",
                new AgentEntry.StatusSink() {
                    @Override
                    public void publish(AgentStatusDocument document) {
                        AgentStatusTransport.publish(document);
                    }
                });
        setField(
                "processNameResolver",
                new AgentEntry.ProcessNameResolver() {
                    @Override
                    public String resolve() {
                        return android.os.Process.myProcessName();
                    }
                });
    }
}
