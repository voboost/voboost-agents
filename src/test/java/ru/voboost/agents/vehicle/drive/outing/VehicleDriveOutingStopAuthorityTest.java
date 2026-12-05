package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.ui.State;

/**
 * Review-tail A4 stop authority of the two Outing runtimes: an admitted
 * callback (a CAN read or the setDriveMode write) is drained bounded by the
 * callback fence — a stop never claims completion while the accepted
 * callback is still executing (cleanup stays pending until the drain
 * completes); a callback released after the stop cannot start a new write
 * (admission closed), and a late confirmed-config event cannot republish
 * the settings screen mount after the stop.
 */
class VehicleDriveOutingStopAuthorityTest {

    private final Map<Method, HookCallback> installed = new LinkedHashMap<>();
    private VehicleDriveOutingPolicyRuntime runtime;
    private VehicleDriveOutingSettingsRuntime settings;

    @BeforeEach
    void resetBlockingDoubles() {
        // The blocking doubles are static: a parked or parked-then-released
        // write from a sibling test must not leak into this one.
        BlockingDriveManager.writes.set(0);
        BlockingDriveManager.enter.set(0);
        BlockingDriveManager.release = new int[] {1};
        BlockingCanBus.mode = VehicleDriveOutingPolicyState.MODE_UNKNOWN;
    }

    @AfterEach
    void stopRuntimes() {
        if (runtime != null) {
            runtime.stop();
            runtime = null;
        }
        if (settings != null) {
            settings.stop();
            settings = null;
        }
        installed.clear();
    }

    /**
     * A callback admitted BEFORE the stop finishes its CAN write (the drain
     * waits for it), and a callback released after the stop cannot start a
     * new write — the fence rejects admission once the stop begins.
     */
    @Test
    void stopThenReleasedCallbackCannotStartWrite() throws Exception {
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L);
        invokeBootstrap(runtime, 1L, blockingCapabilities());
        VehicleDriveOutingPolicyState state = stateOf(runtime);

        // Arm the confirmed previous-mode decision: ACC on, previous=2,
        // confirmed outing, previous-restoring policy.
        fireAcc(1);
        BlockingCanBus.mode = VehicleDriveOutingPolicyState.MODE_COMFORT;
        fireFeedback(VehicleDriveOutingPolicyRuntimeSubjectTest.FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        BlockingCanBus.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(VehicleDriveOutingPolicyRuntimeSubjectTest.FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        setPolicy(
                VehicleDriveOutingPolicyConfig.original()
                        .withExitTarget(VehicleDriveOutingPolicyConfig.EXIT_TARGET_PREVIOUS));

        // The admitted callback enters the write and blocks inside the
        // OEM setDriveMode seam.
        final CountDownLatch writeEntered = new CountDownLatch(1);
        final CountDownLatch releaseWrite = new CountDownLatch(1);
        BlockingDriveManager.enter.set(1);
        BlockingDriveManager.release = new int[] {0};
        Thread writer =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    fireFallback(new BlockingFallback());
                                } catch (Throwable failure) {
                                    throw new IllegalStateException(failure);
                                }
                            }
                        });
        writer.start();
        BlockingDriveManager.awaitEntered(writeEntered);
        final AtomicInteger writes = BlockingDriveManager.writes;

        // stop() must NOT complete while the accepted write is in flight.
        final CountDownLatch stopReturned = new CountDownLatch(1);
        // Capture the late-firing edge BEFORE the stop: the stop unhooks
        // the registration, but a runnable dispatched mid-flight through
        // the same registration edge is the late callback under test.
        final HookCallback late = installed.get(BlockingFallback.class.getDeclaredMethod("run"));
        assertNotNull(late, "the fallback registration must exist before the stop");
        Thread stopper =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                runtime.stop();
                                stopReturned.countDown();
                            }
                        });
        stopper.start();
        assertFalse(
                stopReturned.await(300, TimeUnit.MILLISECONDS),
                "the stop must stay inside the bounded drain while the accepted write runs");
        assertEquals(1, writes.get(), "exactly the admitted write so far");

        // Release the accepted write: the drain completes, then the stop
        // returns. The write landed BEFORE the stop — it was admitted.
        BlockingDriveManager.releaseWrite();
        assertTrue(
                stopReturned.await(10, TimeUnit.SECONDS),
                "the drain must finish once the admitted write completes");
        writer.join(10_000);
        assertEquals(1, writes.get(), "no second write after the drain");

        // A callback released AFTER the stop cannot start a new write: the
        // admission is closed and the state machine is stopped.
        final int afterStop = writes.get();
        BlockingDriveManager.enter.set(0);
        int originalsAfterStop =
                VehicleDriveOutingPolicyRuntimeSubjectTest.FakeFallback.originalRuns.get();
        dispatch(late, new Object[] {new BlockingFallback()});
        assertEquals(
                originalsAfterStop + 1,
                VehicleDriveOutingPolicyRuntimeSubjectTest.FakeFallback.originalRuns.get(),
                "an unadmitted post-stop callback passes through to the OEM");
        assertEquals(
                afterStop,
                writes.get(),
                "no new voboost write may start after the stop closed the admission");
        assertEquals(
                VehicleDriveOutingPolicyState.MODE_UNKNOWN,
                state.previousMode(),
                "the stopped state machine holds no confirmed previous mode");
    }

    /**
     * The stop thread blocked in the drain keeps the cleanup PENDING: the
     * runtime never claims a completed rollback while an admitted CAN
     * operation is unresolved, and the context/readiness stay held until
     * the drain finishes.
     */
    @Test
    void admittedWriteKeepsCleanupPending() throws Exception {
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L);
        invokeBootstrap(runtime, 1L, blockingCapabilities());

        // Arm the confirmed previous-mode decision exactly like the released-callback
        // case: ACC on, confirmed outing, previous-restoring policy. Without this the
        // honest decide() output is OEM and no write would reach the OEM sink.
        fireAcc(1);
        BlockingCanBus.mode = VehicleDriveOutingPolicyState.MODE_COMFORT;
        fireFeedback(VehicleDriveOutingPolicyRuntimeSubjectTest.FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        BlockingCanBus.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(VehicleDriveOutingPolicyRuntimeSubjectTest.FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        setPolicy(
                VehicleDriveOutingPolicyConfig.original()
                        .withExitTarget(VehicleDriveOutingPolicyConfig.EXIT_TARGET_PREVIOUS));

        final CountDownLatch writeEntered = new CountDownLatch(1);
        BlockingDriveManager.enter.set(1);
        BlockingDriveManager.release = new int[] {0};
        Thread writer =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    fireFallback(new BlockingFallback());
                                } catch (Throwable failure) {
                                    throw new IllegalStateException(failure);
                                }
                            }
                        });
        writer.start();
        BlockingDriveManager.awaitEntered(writeEntered);

        final Thread stopper =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                runtime.stop();
                            }
                        });
        stopper.start();
        stopper.join(1_000);
        assertTrue(stopper.isAlive(), "the stop stays inside the bounded drain (cleanup pending)");
        // The lifecycle context is still held: the cleanup has not run.
        assertNotNull(contextOf(runtime), "cleanup stays pending while the drain waits");

        BlockingDriveManager.releaseWrite();
        stopper.join(10_000);
        assertFalse(stopper.isAlive(), "the stop completes after the admitted write finishes");
        writer.join(10_000);
        assertNull(contextOf(runtime), "the cleanup ran after the drain completed");
    }

    /**
     * A late confirmed-config event after the settings runtime stop cannot
     * republish the outing screen mount.
     */
    @Test
    void lateEditorClickCannotPublishScreen() throws Exception {
        settings = new VehicleDriveOutingSettingsRuntime();
        // Bootstrap the settings runtime by hand on the JVM (the production
        // startAsync needs a Looper the host lacks): the state a successful
        // start would leave, then stop, then a late confirmed change.
        setField(settings, "context", AgentHookTestFixtures.context("vehicle-drive-outing", null));
        setRunning(settings, true);

        settings.stop();
        setRunning(settings, false);
        // Simulate the late confirmed config delivery racing the stop
        // (running was checked stale): the fence-closed republish must
        // leave no mount, and a plain editor event finds no wiring.
        setRunning(settings, true);
        try {
            settings.onConfigChanged(
                    new ru.voboost.agents.AgentConfig(
                            new JSONObject().put("above-speed", "keep"), true));
            setRunning(settings, false);
        } finally {
            settings.stop();
        }
        for (ru.voboost.ui.Mount mount : State.get().latest()) {
            assertFalse(
                    VehicleDriveOutingAgent.AGENT_ID.equals(mount.owner()),
                    "no outing mount may appear after the settings runtime stop");
        }
    }

    // ------------------------------------------------------------------
    // Fixture (drives the SAME bootstrap the subject test drives)
    // ------------------------------------------------------------------

    private void prepare(VehicleDriveOutingPolicyRuntime target, long generation) throws Exception {
        HookEngine engine =
                AgentHookTestFixtures.hookEngine(
                        new AgentHookTestFixtures.Recorder() {
                            @Override
                            public void installed(Method target, HookCallback hook) {
                                installed.put(target, hook);
                            }

                            @Override
                            public void uninstalled(java.lang.reflect.Member target) {
                                installed.remove(target);
                            }
                        });
        setField(target, "context", AgentHookTestFixtures.context("outing-policy", engine));
        setField(
                target,
                "readiness",
                new AgentReadinessCallback() {
                    @Override
                    public void ready(JSONObject details) {}

                    @Override
                    public void failed(String reason, JSONObject details) {}
                });
        Field generationField =
                VehicleDriveOutingPolicyRuntime.class.getDeclaredField("lifecycleGeneration");
        generationField.setAccessible(true);
        generationField.setLong(target, generation);
    }

    private static void invokeBootstrap(
            VehicleDriveOutingPolicyRuntime target, long generation, Object capabilities)
            throws Exception {
        Method bootstrap =
                VehicleDriveOutingPolicyRuntime.class.getDeclaredMethod(
                        "bootstrapOnMain",
                        long.class,
                        VehicleDriveOutingPolicyProfile.Capabilities.class,
                        VehicleDriveOutingRuntimeProbe.Resolver.class);
        bootstrap.setAccessible(true);
        VehicleDriveOutingRuntimeProbe.Resolver<Map<String, Object>> startedServices =
                VehicleDriveOutingPolicyRuntimeSubjectTest::startedUi97;
        bootstrap.invoke(target, Long.valueOf(generation), capabilities, startedServices);
    }

    /** Capabilities whose drive-manager write parks until released. */
    private static VehicleDriveOutingPolicyProfile.Capabilities blockingCapabilities()
            throws Exception {
        Constructor<?> constructor =
                VehicleDriveOutingPolicyProfile.Capabilities.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (VehicleDriveOutingPolicyProfile.Capabilities)
                constructor.newInstance(
                        BlockingFallback.class,
                        BlockListener.class,
                        BlockingFallback.class.getDeclaredMethod("run"),
                        BlockListener.class.getDeclaredMethod(
                                "onVehicleStateChanged", Object.class, int.class),
                        BlockListener.class.getDeclaredMethod("onAccStateChanged", int.class),
                        BlockingCanBus.class.getDeclaredMethod("getInstance"),
                        BlockingCanBus.class.getDeclaredMethod("getVehicleState", Object.class),
                        BlockingCanBus.class.getDeclaredMethod("getAccStatus"),
                        BlockingDriveManager.class.getDeclaredMethod("setDriveMode", int.class),
                        BlockingFallback.class.getDeclaredField("this$1"),
                        BlockListener.class.getDeclaredField("service"),
                        BlockingService.host.driveModeViewManagerField(),
                        VehicleDriveOutingPolicyRuntimeSubjectTest.FakeStates.DRIVING_MODE_SET,
                        VehicleDriveOutingPolicyRuntimeSubjectTest.FakeStates.BCM_DRIVEMODE_CHANGE);
    }

    private static void dispatch(HookCallback callback, Object[] args) {
        try {
            callback.invoke(args);
        } catch (Throwable failure) {
            throw new IllegalStateException("hook-dispatch-failed", failure);
        }
    }

    private void fireAcc(int accState) {
        HookCallback callback = null;
        try {
            callback =
                    installed.get(
                            BlockListener.class.getDeclaredMethod("onAccStateChanged", int.class));
        } catch (NoSuchMethodException missing) {
            throw new IllegalStateException(missing);
        }
        assertNotNull(callback, "ACC hook must be installed");
        dispatch(callback, new Object[] {new BlockListener(), Integer.valueOf(accState)});
    }

    private void fireFeedback(Object changed, int status) {
        HookCallback callback;
        try {
            callback =
                    installed.get(
                            BlockListener.class.getDeclaredMethod(
                                    "onVehicleStateChanged", Object.class, int.class));
        } catch (NoSuchMethodException missing) {
            throw new IllegalStateException(missing);
        }
        assertNotNull(callback, "feedback hook must be installed");
        dispatch(callback, new Object[] {new BlockListener(), changed, Integer.valueOf(status)});
    }

    /** Fires the delayed fallback; true when the original runnable ran. */
    private boolean fireFallback(BlockingFallback receiver) {
        HookCallback callback;
        try {
            callback = installed.get(BlockingFallback.class.getDeclaredMethod("run"));
        } catch (NoSuchMethodException missing) {
            throw new IllegalStateException(missing);
        }
        assertNotNull(callback, "fallback runnable hook must be installed");
        int before = VehicleDriveOutingPolicyRuntimeSubjectTest.FakeFallback.originalRuns.get();
        dispatch(callback, new Object[] {receiver});
        return VehicleDriveOutingPolicyRuntimeSubjectTest.FakeFallback.originalRuns.get() > before;
    }

    private void setPolicy(VehicleDriveOutingPolicyConfig policy) throws Exception {
        Field field = VehicleDriveOutingPolicyRuntime.class.getDeclaredField("policy");
        field.setAccessible(true);
        field.set(runtime, policy);
    }

    private static VehicleDriveOutingPolicyState stateOf(VehicleDriveOutingPolicyRuntime target)
            throws Exception {
        Field field = VehicleDriveOutingPolicyRuntime.class.getDeclaredField("state");
        field.setAccessible(true);
        return (VehicleDriveOutingPolicyState) field.get(target);
    }

    private static Object contextOf(VehicleDriveOutingPolicyRuntime target) throws Exception {
        Field field = VehicleDriveOutingPolicyRuntime.class.getDeclaredField("context");
        field.setAccessible(true);
        return field.get(target);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void setRunning(VehicleDriveOutingSettingsRuntime target, boolean value)
            throws Exception {
        Field field = VehicleDriveOutingSettingsRuntime.class.getDeclaredField("running");
        field.setAccessible(true);
        field.setBoolean(target, value);
    }

    // ------------------------------------------------------------------
    // Blocking capability doubles (park the CAN write until released)
    // ------------------------------------------------------------------

    /**
     * The single OEM listener double: the production $5 class implements
     * both hooked surfaces (feedback + ACC), so the instance checks in the
     * runtime hooks accept this one class; its service owns the blocking
     * drive manager.
     */
    public static class BlockListener
            implements VehicleDriveOutingPolicyRuntimeSubjectTest.FakeParty {
        final BlockingService service = new BlockingService();

        public void onVehicleStateChanged(Object vehicleState, int status) {}

        public void onAccStateChanged(int state) {}
    }

    /** The OEM delayed runnable double whose run records OEM executions. */
    public static class BlockingFallback
            implements VehicleDriveOutingPolicyRuntimeSubjectTest.FakeParty, Runnable {
        public final BlockListener this$1 = new BlockListener();

        @Override
        public void run() {
            VehicleDriveOutingPolicyRuntimeSubjectTest.FakeFallback.originalRuns.incrementAndGet();
        }
    }

    public static class BlockingService {
        public void onCreate() {}

        static final BlockingService host = new BlockingService();

        final BlockingDriveManager driveModeViewManager = new BlockingDriveManager();

        Field driveModeViewManagerField() throws Exception {
            Field field = BlockingService.class.getDeclaredField("driveModeViewManager");
            field.setAccessible(true);
            return field;
        }
    }

    /** setDriveMode parks while {@link #enter} is set until release is 1. */
    public static class BlockingDriveManager {
        static final AtomicInteger writes = new AtomicInteger();
        static final AtomicInteger enter = new AtomicInteger(0);
        static volatile int[] release = new int[] {1};
        private static final Object gate = new Object();

        public void setDriveMode(int mode) {
            if (enter.get() == 1) {
                synchronized (gate) {
                    writes.incrementAndGet();
                    while (release[0] == 0) {
                        try {
                            gate.wait();
                        } catch (InterruptedException stopped) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                    gate.notifyAll();
                    return;
                }
            }
            writes.incrementAndGet();
        }

        static void releaseWrite() {
            synchronized (gate) {
                release = new int[] {1};
                gate.notifyAll();
            }
        }

        static void awaitEntered(CountDownLatch latch) throws InterruptedException {
            long deadline = System.currentTimeMillis() + 5_000;
            while (writes.get() == 0 && System.currentTimeMillis() < deadline) {
                latch.await(20, TimeUnit.MILLISECONDS);
            }
            assertTrue(writes.get() > 0, "the admitted write must reach the OEM sink");
        }
    }

    public static class BlockingCanBus {
        static volatile int mode = VehicleDriveOutingPolicyState.MODE_UNKNOWN;

        public static BlockingCanBus getInstance() {
            return new BlockingCanBus();
        }

        public int getVehicleState(Object drivingModeSet) {
            return mode;
        }

        public int getAccStatus() {
            return 1;
        }
    }
}
