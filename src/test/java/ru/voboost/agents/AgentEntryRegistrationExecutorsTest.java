package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * JVM tests for the registration ABI of {@link AgentEntry} (modules, executors,
 * artifacts, generation identity) and the post-init live reconcile seam
 * {@link AgentEntry#applyDesiredSnapshot}. The executor lifecycle helpers
 * (startExecutors/stopExecutors) are started through reflection because
 * production wiring for the executor start call is not landed in the entry
 * yet; the test pins the documented contract (start exactly once per process
 * lifetime, shared fault budget, stop failures tolerated) until that lands.
 */
final class AgentEntryRegistrationExecutorsTest {
    private static final String PROCESS = "test.registration.process";
    private static final String ID = "reg-agent";

    /** Simple agent fixture recording start and live config updates. */
    public static final class MainAgent implements Agent {
        public static final AtomicReference<String> lastToken = new AtomicReference<>();
        public static final AtomicReference<String> liveToken = new AtomicReference<>();

        @Override
        public void start(AgentContext context) throws Exception {
            lastToken.set(new JSONObject(context.config().raw()).optString("token"));
        }

        @Override
        public void onConfigChanged(AgentConfig config) {
            try {
                liveToken.set(new JSONObject(config.raw()).optString("token"));
            } catch (org.json.JSONException failure) {
                throw new IllegalStateException("fixture-config-read-failed", failure);
            }
        }

        @Override
        public void stop() {}
    }

    /** Executor fixture with controllable start/stop behavior. */
    public static final class RecordingExecutor implements AgentExecutor {
        public static final AtomicInteger starts = new AtomicInteger();
        public static final AtomicInteger stops = new AtomicInteger();
        public static volatile boolean failStart;
        public static volatile boolean failStop;
        public static final List<AgentContext> contexts = new ArrayList<>();

        @Override
        public void start(AgentContext context) {
            starts.incrementAndGet();
            contexts.add(context);
            if (failStart) throw new IllegalStateException("controlled-executor-start");
        }

        @Override
        public void stop() {
            stops.incrementAndGet();
            if (failStop) throw new IllegalStateException("controlled-executor-stop");
        }
    }

    /** Executor whose start aborts every attempt (fault-budget exhaustion). */
    public static final class FailingExecutor implements AgentExecutor {
        public static final AtomicInteger starts = new AtomicInteger();

        @Override
        public void start(AgentContext context) {
            starts.incrementAndGet();
            throw new IllegalStateException("controlled-executor-always-fails");
        }

        @Override
        public void stop() {}
    }

    /** Agent without an accessible no-arg constructor: factory() must fail closed. */
    public static final class NoDefaultCtorAgent implements Agent {
        NoDefaultCtorAgent(String unused) {}

        @Override
        public void start(AgentContext context) {}

        @Override
        public void stop() {}
    }

    @BeforeEach
    void setUp() throws Exception {
        resetEntry();
        AgentRegistry.clear();
        RecordingExecutor.starts.set(0);
        RecordingExecutor.stops.set(0);
        RecordingExecutor.failStart = false;
        RecordingExecutor.failStop = false;
        FailingExecutor.starts.set(0);
        MainAgent.lastToken.set(null);
        AgentRegistry.register(
                ID,
                PROCESS,
                new AgentRegistry.AgentFactory() {
                    @Override
                    public Agent create() {
                        return new MainAgent();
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
        setField(
                "statusSink",
                new AgentEntry.StatusSink() {
                    @Override
                    public void publish(AgentStatusDocument document) {}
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
    void moduleRegistrationExposesTheEntryThroughTheRegistry() {
        assertFalse(AgentRegistry.ids().contains("extra-module"));
        AgentEntry.registerModule(
                "extra-module",
                MainAgent.class.getName(),
                new String[] {PROCESS},
                MainAgent.class.getClassLoader());
        assertTrue(AgentRegistry.ids().contains("extra-module"));
        assertEquals(
                new java.util.HashSet<>(java.util.Collections.singletonList(PROCESS)),
                AgentRegistry.processesFor("extra-module"));
        // a module resolve only for its declared process
        assertNotNull(AgentRegistry.create("extra-module", PROCESS));
        assertNull(AgentRegistry.create("extra-module", "other.process"));
    }

    @Test
    void moduleRegistrationRejectsHostileIdentity() {
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule("", "cls", new String[] {"p"}, loader());
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule("id", "", new String[] {"p"}, loader());
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule("id", "cls", new String[] {"p"}, null);
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule("id", "cls", new String[0], loader());
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule("id", "cls", new String[] {""}, loader());
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule("id", "cls", new String[] {"p", "p"}, loader());
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule(
                                "broken-class",
                                "ru.voboost.agents.Missing",
                                new String[] {"p"},
                                loader());
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule(
                                "not-an-agent",
                                Object.class.getName(),
                                new String[] {"p"},
                                loader());
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule(
                                ID, MainAgent.class.getName(), new String[] {"p"}, loader());
                    }
                });
    }

    @Test
    void registrationClosedAfterInit() throws Exception {
        AgentEntry.init(desired(1));
        assertNotNull(field("controller"));
        assertInitClosed(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule(
                                "late-module",
                                MainAgent.class.getName(),
                                new String[] {PROCESS},
                                loader());
                    }
                });
        assertInitClosed(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerExecutor(
                                "late-executor",
                                RecordingExecutor.class.getName(),
                                new String[] {PROCESS},
                                loader());
                    }
                });
        assertInitClosed(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerArtifact("late-artifact", new byte[] {7});
                    }
                });
        assertInitClosed(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerGeneration("late-generation", "late-catalog");
                    }
                });
    }

    @Test
    void generationIdentityIsRejectedWhenEmptyOrAfterInit() {
        assertGenEmpty(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerGeneration(null, "catalog");
                    }
                });
        assertGenEmpty(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerGeneration("", "catalog");
                    }
                });
        assertGenEmpty(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerGeneration("generation", null);
                    }
                });
        assertGenEmpty(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerGeneration("generation", "");
                    }
                });
    }

    @Test
    void artifactRegistrationIsIdempotentPerIdentity() throws Exception {
        byte[] fixture = {1, 2, 3, 4};
        AgentEntry.registerArtifact("artifact-fixture", fixture.clone());
        org.junit.jupiter.api.Assertions.assertArrayEquals(
                fixture, AgentArtifacts.requireContent("artifact-fixture"));
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerArtifact("", new byte[] {1});
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerArtifact("artifact-fixture-null", null);
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerArtifact("artifact-fixture", new byte[] {9});
                    }
                });
    }

    @Test
    void executorRegistrationCreatesFreshInstancesForDeclaredProcesses() {
        AgentEntry.registerExecutor(
                "rec-executor",
                RecordingExecutor.class.getName(),
                new String[] {PROCESS},
                loader());
        assertEquals(
                java.util.Collections.singletonList("rec-executor"),
                AgentRegistry.executorIdsFor(PROCESS));
        assertEquals(0, AgentRegistry.executorIdsFor("other.process").size());
        AgentExecutor first = AgentRegistry.createExecutor("rec-executor", PROCESS);
        AgentExecutor second = AgentRegistry.createExecutor("rec-executor", PROCESS);
        assertTrue(first instanceof RecordingExecutor);
        assertTrue(second instanceof RecordingExecutor);
        assertFalse(first == second, "createExecutor must return a fresh instance");
        assertNull(AgentRegistry.createExecutor("rec-executor", "other.process"));
        assertNull(AgentRegistry.createExecutor("ghost", PROCESS));
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerExecutor(
                                "rec-executor",
                                RecordingExecutor.class.getName(),
                                new String[] {PROCESS},
                                loader());
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerExecutor(
                                "cross-id",
                                Object.class.getName(),
                                new String[] {PROCESS},
                                loader());
                    }
                });
        assertRegistryThrows(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerExecutor(
                                "cls-missing",
                                "ru.voboost.agents.Missing",
                                new String[] {PROCESS},
                                loader());
                    }
                });
    }

    @Test
    void executorStartPassesShareTheFaultBudgetAndTolerateStopFailure() throws Exception {
        AgentEntry.registerExecutor(
                "step-executor",
                RecordingExecutor.class.getName(),
                new String[] {PROCESS},
                loader());
        AgentEntry.registerExecutor(
                "boom-executor", FailingExecutor.class.getName(), new String[] {PROCESS}, loader());
        RecordingExecutor.failStop = true;

        // the entry calls one start pass per process lifetime; the pass runs
        // every registered process executor and the recorded context carries
        // the executor identity
        startExecutors(PROCESS);
        assertEquals(1, RecordingExecutor.starts.get());
        assertEquals(0, RecordingExecutor.stops.get());
        assertEquals("step-executor", RecordingExecutor.contexts.get(0).agentId());

        // repeated passes are the caller's job to prevent; the shared fault
        // budget is what stops a broken executor from being retried forever:
        // after the third failed attempt the budget is tripped and every
        // later pass skips the executor permanently.
        startExecutors(PROCESS);
        startExecutors(PROCESS);
        startExecutors(PROCESS);
        assertEquals(4, RecordingExecutor.starts.get());
        assertEquals(3, FailingExecutor.starts.get());

        // stop failures are swallowed: runtime shutdown releases every slot
        AgentEntry.stopRuntime();
        assertEquals(4, RecordingExecutor.stops.get());
    }

    @Test
    void executorStartFailureIsRecordedWithoutBreakingTheRuntime() throws Exception {
        AgentEntry.registerExecutor(
                "one-shot-failure",
                FailingExecutor.class.getName(),
                new String[] {PROCESS},
                loader());
        startExecutors(PROCESS);
        // a failing executor never blocks the customer reconcile that follows
        AgentEntry.init(desired(1));
        assertEquals("one", MainAgent.lastToken.get());
        AgentEntry.stopRuntime();
    }

    @Test
    void factoryCannotCreateAgentsWithoutAnAccessibleNoArgConstructor() {
        final AgentRegistry.AgentFactory factory = AgentRegistry.factory(NoDefaultCtorAgent.class);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        factory.create();
                    }
                });
        AgentRegistry.AgentFactory mainFactory = AgentRegistry.factory(MainAgent.class);
        assertTrue(mainFactory.create() instanceof MainAgent);
    }

    @Test
    void liveSnapshotReconcilesTheRunningRuntime() throws Exception {
        AgentEntry.init(desired(1));
        assertNotNull(field("controller"));
        // an unchanged replay of the same generation is accepted
        assertTrue(AgentEntry.applyDesiredSnapshot(desired(1)));
        // a newer generation with unchanged runtime facts updates the config
        // in place: the live slice reaches the started agent without a
        // re-created instance
        assertTrue(AgentEntry.applyDesiredSnapshot(desired(2)));
        assertEquals("two", MainAgent.liveToken.get());
        assertEquals("one", MainAgent.lastToken.get());
        // a document naming an unregistered agent is invalid, not fatal
        assertFalse(AgentEntry.applyDesiredSnapshot(desiredWithAgent("ghost-agent")));
        // hostile bytes are a clean no-op
        assertFalse(AgentEntry.applyDesiredSnapshot("not-json"));
        assertFalse(
                AgentEntry.applyDesiredSnapshot(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\"}"));
        // the runtime still answers after hostility
        assertTrue(AgentEntry.applyDesiredSnapshot(desired(3)));
        AgentEntry.stopRuntime();
        assertNull(field("controller"));
        assertFalse(AgentEntry.applyDesiredSnapshot(desired(4)));
    }

    private static void startExecutors(String process) throws Exception {
        Method method = AgentEntry.class.getDeclaredMethod("startExecutors", String.class);
        method.setAccessible(true);
        try {
            method.invoke(null, process);
        } catch (InvocationTargetException failure) {
            throw (Exception) failure.getCause();
        }
    }

    private static ClassLoader loader() {
        return AgentEntryRegistrationExecutorsTest.class.getClassLoader();
    }

    private static void assertRegistryThrows(Executable executable) {
        // identity/shape problems are IllegalArgumentException, duplicate or
        // unavailable classes are IllegalStateException: both are fail-closed
        assertThrows(RuntimeException.class, executable);
    }

    private static void assertInitClosed(Executable executable) {
        IllegalStateException failure = assertThrows(IllegalStateException.class, executable);
        assertTrue(failure.getMessage().endsWith("after init"));
    }

    private static void assertGenEmpty(Executable executable) {
        assertThrows(IllegalArgumentException.class, executable);
    }

    private static String desired(long generation) {
        return desiredWithAgent(ID, generation, tokenOf(generation));
    }

    private static String tokenOf(long generation) {
        String[] tokens = {"zero", "one", "two", "three", "four", "five"};
        return tokens[(int) generation];
    }

    private static String desiredWithAgent(String agentId) {
        return desiredWithAgent(agentId, 1, "zero");
    }

    private static String desiredWithAgent(String agentId, long generation, String token) {
        return "{\"schemaVersion\":1,\"generationId\":\"generation\","
                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":"
                + generation
                + ",\"runtimeFacts\":{"
                + "\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                + "\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[{\"id\":\""
                + agentId
                + "\",\"enabled\":true,\"config\":{\"token\":\""
                + token
                + "\"}}]}";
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
        // final static containers cannot be reassigned by reflection on the
        // host JDK: the slot list is drained and the fixture budget keys are
        // released through their public mutators instead.
        ((java.util.List<?>) field("executors")).clear();
        AgentFaultBudget budget = (AgentFaultBudget) field("executorBudget");
        budget.clear("step-executor");
        budget.clear("boom-executor");
        budget.clear("one-shot-failure");
    }
}
