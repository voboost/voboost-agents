package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;

/**
 * Product-driven JVM lifecycle of {@link VehicleDriveOutingPolicyRuntime}
 * after the bootstrap: the five OEM hooks are installed over the
 * test-recorded engine, readiness is reported with the profile identity, and
 * the captured LSPlant callbacks reproduce the real semantics feedback (ACC
 * state, confirmed mode change, delayed fallback suppression) without any
 * native layer.
 */
class VehicleDriveOutingPolicyRuntimeSubjectTest {

    private final Map<Method, HookCallback> installed = new LinkedHashMap<>();
    private VehicleDriveOutingPolicyRuntime runtime;

    @AfterEach
    void stopRuntime() {
        if (runtime != null) runtime.stop();
        runtime = null;
        FakeCanBusManager.failRead = false;
        FakeDriveManager.failReadAfterSet = false;
        FakeDriveManager.failSet = false;
        installed.clear();
    }

    @Test
    void transientFeedbackReadPreservesHistoryButRequiresFreshOutingConfirmation()
            throws Throwable {
        FakeCanBusManager.failRead = false;
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_ECO;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        fireAcc(1);
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        VehicleDriveOutingPolicyState state = stateOf(runtime);
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        VehicleDriveOutingPolicyConfig config =
                VehicleDriveOutingPolicyConfig.original().withExitTarget("previous");
        assertEquals(
                VehicleDriveOutingPolicyState.Action.RESTORE_PREVIOUS,
                state.decide(config, VehicleDriveOutingPolicyState.MODE_OUTING).action);
        FakeCanBusManager.failRead = true;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        assertEquals(
                VehicleDriveOutingPolicyState.MODE_ECO,
                state.previousMode(),
                "a transport failure must retain confirmed same-ACC history");
        assertEquals(
                VehicleDriveOutingPolicyState.Action.OEM,
                state.decide(config, VehicleDriveOutingPolicyState.MODE_OUTING).action,
                "history alone must not authorize control while feedback is unknown");
        FakeCanBusManager.failRead = false;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        assertEquals(
                VehicleDriveOutingPolicyState.Action.RESTORE_PREVIOUS,
                state.decide(config, VehicleDriveOutingPolicyState.MODE_OUTING).action);
        assertEquals(
                VehicleDriveOutingPolicyState.MODE_ECO,
                state.decide(config, VehicleDriveOutingPolicyState.MODE_OUTING).targetMode);
    }

    @Test
    void actualRestoreExitQueuesOnlyItsConfirmedPreviousMode() throws Throwable {
        final java.util.List<Runnable> queued = new java.util.ArrayList<>();
        final java.util.List<Integer> shown = new java.util.ArrayList<>();
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_INDIVIDUAL;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        setField(
                runtime,
                "notificationSurface",
                new VehicleDriveOutingNotifications.Surface(
                        ScenarioSpeed.class.getDeclaredMethod("onVehicleSpeedChanged", int.class),
                        ScenarioToast.class.getDeclaredMethod(
                                "makeText",
                                android.content.Context.class,
                                CharSequence.class,
                                long.class),
                        ScenarioDialog.class.getDeclaredMethod("show")) {
                    @Override
                    void showConfirmed(android.content.Context host, int mode) {
                        shown.add(mode);
                    }
                });
        setField(
                runtime,
                "notificationExecutor",
                new java.util.concurrent.Executor() {
                    @Override
                    public void execute(Runnable task) {
                        queued.add(task);
                    }
                });
        invokeBootstrap(runtime, 1L, capabilities());
        setPolicy(VehicleDriveOutingPolicyConfig.original().withExitTarget("previous"));
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        FakeDriveManager.lastMode = -1;
        assertTrue(!fireFallback(new FakeFallback()));
        assertEquals(VehicleDriveOutingPolicyState.MODE_INDIVIDUAL, FakeDriveManager.lastMode);
        assertEquals(0, queued.size(), "setter request alone is not confirmed feedback");
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_INDIVIDUAL;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        assertEquals(1, queued.size(), "duplicate confirmation must not duplicate the toast");
        assertEquals(0, shown.size());
        queued.remove(0).run();
        assertEquals(
                java.util.Collections.singletonList(VehicleDriveOutingPolicyState.MODE_INDIVIDUAL),
                shown);
    }

    @Test
    void successfulPreviousSetterSuppressesOemEvenWhenImmediateReadbackFails() throws Throwable {
        preparePreviousModeFallback();
        FakeDriveManager.failReadAfterSet = true;
        assertTrue(
                !fireFallback(new FakeFallback()), "successful request must suppress OEM Comfort");
        assertEquals(VehicleDriveOutingPolicyState.MODE_ECO, FakeDriveManager.lastMode);
    }

    @Test
    void failedPreviousSetterStillAllowsOriginalFallback() throws Throwable {
        preparePreviousModeFallback();
        FakeDriveManager.failSet = true;
        assertTrue(fireFallback(new FakeFallback()), "failed request must preserve OEM fallback");
    }

    private void preparePreviousModeFallback() throws Throwable {
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_ECO;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        fireAcc(1);
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        setPolicy(VehicleDriveOutingPolicyConfig.original().withExitTarget("previous"));
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
    }

    public static class ScenarioSpeed {
        public void onVehicleSpeedChanged(int speed) {}
    }

    public static class ScenarioToast {
        public static ScenarioDialog makeText(
                android.content.Context context, CharSequence text, long duration) {
            return new ScenarioDialog();
        }
    }

    public static class ScenarioDialog {
        public void show() {}
    }

    @Test
    void aFullBootstrapInstallsFiveHooksAndReportsReady() throws Exception {
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<JSONObject> ready = new AtomicReference<>();
        prepare(runtime, 1L, callbackReady(ready));

        invokeBootstrap(runtime, 1L, capabilities());

        assertNotNull(ready.get(), "the runtime must report ready");
        assertEquals(5, installed.size(), "five hooks must be installed");
        runningIsTrue(runtime);
    }

    @Test
    void accOnReadsCurrentModeBeforeTheFirstOutingTransition() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        fireAcc(0);
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_ECO;
        fireAcc(1);
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        assertEquals(VehicleDriveOutingPolicyState.MODE_ECO, stateOf(runtime).previousMode());
    }

    @Test
    void accFeedbackAndConfirmedModeFlowThroughTheStateMachine() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<JSONObject> ready = new AtomicReference<>();
        prepare(runtime, 1L, callbackReady(ready));
        invokeBootstrap(runtime, 1L, capabilities());
        VehicleDriveOutingPolicyState state = stateOf(runtime);

        // A confirmed mode change while ACC is off must stay ignored.
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        assertEquals(VehicleDriveOutingPolicyState.MODE_UNKNOWN, state.previousMode());

        // ACC on: the first confirmed non-outing mode becomes the previous
        // mode, a confirmed outing does not overwrite it.
        fireAcc(1);
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_COMFORT;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        assertEquals(VehicleDriveOutingPolicyState.MODE_COMFORT, state.previousMode());
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        assertEquals(
                VehicleDriveOutingPolicyState.MODE_COMFORT,
                state.previousMode(),
                "outing confirmation must not displace the previous mode");

        // A status other than 1 never confirms anything.
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 0);
        assertEquals(VehicleDriveOutingPolicyState.MODE_COMFORT, state.previousMode());

        // The wrong changed-field sentinel never confirms anything.
        fireFeedback(new Object(), 1);
        assertEquals(VehicleDriveOutingPolicyState.MODE_COMFORT, state.previousMode());
        runningIsTrue(runtime);
    }

    @Test
    void theDelayedFallbackSuppressesOnlyAConfirmedOuting() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<JSONObject> ready = new AtomicReference<>();
        prepare(runtime, 1L, callbackReady(ready));
        invokeBootstrap(runtime, 1L, capabilities());
        VehicleDriveOutingPolicyState state = stateOf(runtime);

        // Without confirmed outing the fallback is an OEM pass-through: the
        // original runnable keeps running (no suppression).
        FakeFallback receiver = new FakeFallback();
        assertTrue(fireFallback(receiver), "an unconfirmed fallback must run the original");

        // Confirm an outing with a keeps-outing policy: the fallback must
        // short-circuit the original (suppression) without touching the
        // drive manager.
        fireAcc(1);
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        setPolicy(VehicleDriveOutingPolicyConfig.original().withAboveSpeed("keep"));
        assertTrue(!fireFallback(receiver), "the confirmed-outing fallback must be suppressed");
        runningIsTrue(runtime);
    }

    @Test
    void liveOutingStillHonorsKeepWhenModeNotificationWasMissed() throws Throwable {
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_COMFORT;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        setPolicy(VehicleDriveOutingPolicyConfig.original().withAboveSpeed("keep"));
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        assertTrue(
                !fireFallback(new FakeFallback()),
                "live CAN must not require a duplicate callback");
    }

    @Test
    void restoresModeReadAtBootstrapWhenOutingWasSelectedByAnotherProcess() throws Throwable {
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_PERF;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        setPolicy(VehicleDriveOutingPolicyConfig.original().withExitTarget("previous"));

        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(FakeStates.DRIVING_MODE_SET, VehicleDriveOutingPolicyState.MODE_OUTING);
        FakeDriveManager.lastMode = -1;

        assertTrue(!fireFallback(new FakeFallback()), "the OEM Comfort write must be skipped");
        assertEquals(VehicleDriveOutingPolicyState.MODE_PERF, FakeDriveManager.lastMode);
    }

    @Test
    void capturesModeBeforeOemTransitionWhenModeNotificationsWereMissed() throws Throwable {
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_COMFORT;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_SNOW;
        HookCallback setter =
                installed.get(FakeDriveManager.class.getDeclaredMethod("setDriveMode", int.class));
        assertNotNull(setter, "observe the live mode before the OEM transition");
        setter.invoke(
                new Object[] {
                    new FakeDriveManager(),
                    Integer.valueOf(VehicleDriveOutingPolicyState.MODE_OUTING)
                });
        assertEquals(VehicleDriveOutingPolicyState.MODE_SNOW, stateOf(runtime).previousMode());
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        setPolicy(VehicleDriveOutingPolicyConfig.original().withExitTarget("previous"));
        assertTrue(
                !fireFallback(new FakeFallback()),
                "restore the recorded live mode without BCM feedback");
        assertEquals(VehicleDriveOutingPolicyState.MODE_SNOW, FakeDriveManager.lastMode);
    }

    @Test
    void startupAutomaticComfortIsSuppressedButExplicitComfortStillRuns() throws Throwable {
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_COMFORT;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        setPolicy(VehicleDriveOutingPolicyConfig.original().withAboveSpeed("keep"));
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        final FakeService service = new FakeService();
        final HookCallback setter =
                installed.get(FakeDriveManager.class.getDeclaredMethod("setDriveMode", int.class));
        final HookCallback create = installed.get(FakeService.class.getDeclaredMethod("onCreate"));
        service.startup =
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            setter.invoke(
                                    new Object[] {
                                        service.driveModeViewManager, Integer.valueOf(2)
                                    });
                        } catch (Throwable failure) {
                            throw new RuntimeException(failure);
                        }
                    }
                };
        FakeDriveManager.lastMode = -1;
        create.invoke(new Object[] {service});
        assertEquals(
                -1, FakeDriveManager.lastMode, "only the automatic startup exit is suppressed");
        setter.invoke(new Object[] {service.driveModeViewManager, Integer.valueOf(2)});
        assertEquals(
                2, FakeDriveManager.lastMode, "explicit Comfort remains available after onCreate");
    }

    @Test
    void startupScopeIsClearedEvenWhenOemCreationThrows() throws Throwable {
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_COMFORT;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        setPolicy(VehicleDriveOutingPolicyConfig.original().withAboveSpeed("keep"));
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        FakeService service = new FakeService();
        service.startup =
                new Runnable() {
                    @Override
                    public void run() {
                        throw new IllegalStateException("OEM creation failed");
                    }
                };
        HookCallback create = installed.get(FakeService.class.getDeclaredMethod("onCreate"));
        org.junit.jupiter.api.Assertions.assertThrows(
                Throwable.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        create.invoke(new Object[] {service});
                    }
                });
        HookCallback setter =
                installed.get(FakeDriveManager.class.getDeclaredMethod("setDriveMode", int.class));
        FakeDriveManager.lastMode = -1;
        setter.invoke(new Object[] {service.driveModeViewManager, Integer.valueOf(2)});
        assertEquals(
                2,
                FakeDriveManager.lastMode,
                "an exception must not retain automatic-exit authority");
    }

    @Test
    void startupAutomaticComfortRestoresTheLastObservedMode() throws Throwable {
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_SNOW;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        setPolicy(VehicleDriveOutingPolicyConfig.original().withExitTarget("previous"));
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        final FakeService service = new FakeService();
        final HookCallback setter =
                installed.get(FakeDriveManager.class.getDeclaredMethod("setDriveMode", int.class));
        HookCallback create = installed.get(FakeService.class.getDeclaredMethod("onCreate"));
        service.startup =
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            setter.invoke(
                                    new Object[] {
                                        service.driveModeViewManager, Integer.valueOf(2)
                                    });
                        } catch (Throwable failure) {
                            throw new RuntimeException(failure);
                        }
                    }
                };
        FakeDriveManager.lastMode = -1;
        create.invoke(new Object[] {service});
        assertEquals(VehicleDriveOutingPolicyState.MODE_SNOW, FakeDriveManager.lastMode);
    }

    @Test
    void nestedCreationRestoresTheOuterStartupScope() throws Throwable {
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_COMFORT;
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, 1L, callbackReady(new AtomicReference<JSONObject>()));
        invokeBootstrap(runtime, 1L, capabilities());
        setPolicy(VehicleDriveOutingPolicyConfig.original().withAboveSpeed("keep"));
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        final FakeService outer = new FakeService();
        final FakeService inner = new FakeService();
        final HookCallback setter =
                installed.get(FakeDriveManager.class.getDeclaredMethod("setDriveMode", int.class));
        final HookCallback create = installed.get(FakeService.class.getDeclaredMethod("onCreate"));
        outer.startup =
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            create.invoke(new Object[] {inner});
                            setter.invoke(
                                    new Object[] {outer.driveModeViewManager, Integer.valueOf(2)});
                        } catch (Throwable failure) {
                            throw new RuntimeException(failure);
                        }
                    }
                };
        FakeDriveManager.lastMode = -1;
        create.invoke(new Object[] {outer});
        assertEquals(
                -1,
                FakeDriveManager.lastMode,
                "the outer owner must regain its scope after nested creation");
        setter.invoke(new Object[] {outer.driveModeViewManager, Integer.valueOf(2)});
        assertEquals(2, FakeDriveManager.lastMode, "the complete nested scope must drain");
    }

    // ------------------------------------------------------------------
    // Fixture
    // ------------------------------------------------------------------

    private void prepare(
            VehicleDriveOutingPolicyRuntime target,
            long generation,
            AgentReadinessCallback callback)
            throws Exception {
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
        setField(target, "readiness", callback);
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
                        VehicleDriveOutingPolicyProfile.Capabilities.class);
        bootstrap.setAccessible(true);
        bootstrap.invoke(target, Long.valueOf(generation), capabilities);
    }

    private static VehicleDriveOutingPolicyProfile.Capabilities capabilities() throws Exception {
        Constructor<?> constructor =
                VehicleDriveOutingPolicyProfile.Capabilities.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (VehicleDriveOutingPolicyProfile.Capabilities)
                constructor.newInstance(
                        FakeFallback.class,
                        FakeParty.class,
                        FakeFallback.class.getDeclaredMethod("run"),
                        FakeListener.class.getDeclaredMethod(
                                "onVehicleStateChanged", Object.class, int.class),
                        FakeCanBusListener.class.getDeclaredMethod("onAccStateChanged", int.class),
                        FakeCanBusManager.class.getDeclaredMethod("getInstance"),
                        FakeCanBusManager.class.getDeclaredMethod("getVehicleState", Object.class),
                        FakeCanBusManager.class.getDeclaredMethod("getAccStatus"),
                        FakeDriveManager.class.getDeclaredMethod("setDriveMode", int.class),
                        FakeFallback.class.getDeclaredField("this$1"),
                        FakeListener.class.getDeclaredField("service"),
                        FakeService.host.driveModeViewManagerField(),
                        FakeStates.DRIVING_MODE_SET,
                        FakeStates.BCM_DRIVEMODE_CHANGE);
    }

    private void fireAcc(int accState) throws Throwable {
        HookCallback callback =
                installed.get(
                        FakeCanBusListener.class.getDeclaredMethod("onAccStateChanged", int.class));
        assertNotNull(callback, "ACC hook must be installed");
        callback.invoke(new Object[] {new FakeCanBusListener(), Integer.valueOf(accState)});
    }

    private void fireFeedback(Object changed, int status) throws Throwable {
        HookCallback callback =
                installed.get(
                        FakeListener.class.getDeclaredMethod(
                                "onVehicleStateChanged", Object.class, int.class));
        assertNotNull(callback, "feedback hook must be installed");
        callback.invoke(new Object[] {new FakeListener(), changed, Integer.valueOf(status)});
    }

    /** Fires the delayed fallback; true when the original runnable ran. */
    private boolean fireFallback(FakeFallback receiver) throws Throwable {
        HookCallback callback = installed.get(FakeFallback.class.getDeclaredMethod("run"));
        assertNotNull(callback, "fallback runnable hook must be installed");
        int before = FakeFallback.originalRuns.get();
        callback.invoke(new Object[] {receiver});
        return FakeFallback.originalRuns.get() > before;
    }

    private static AgentReadinessCallback callbackReady(
            final AtomicReference<JSONObject> readyDetails) {
        return new AgentReadinessCallback() {
            @Override
            public void ready(JSONObject details) {
                readyDetails.set(details);
            }

            @Override
            public void failed(String reason, JSONObject details) {}
        };
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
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

    private static void runningIsTrue(VehicleDriveOutingPolicyRuntime target) throws Exception {
        Field field = target.getClass().getDeclaredField("running");
        field.setAccessible(true);
        assertTrue(field.getBoolean(target), "the runtime must stay running");
    }

    // ------------------------------------------------------------------
    // Fake capability classes (the shape the profile resolves on the car)
    // ------------------------------------------------------------------

    static final class FakeStates {
        static final Object DRIVING_MODE_SET = new Object();
        static final Object BCM_DRIVEMODE_CHANGE = new Object();
    }

    /** Fakes the OEM delayed runnable (VoiceListenerService$1 anonymous class). */
    public static class FakeFallback implements Runnable {
        static final AtomicInteger originalRuns = new AtomicInteger();

        /** Synthetic outer reference, mirroring this$1 on a real anonymous class. */
        public final FakeListener this$1 = new FakeListener();

        @Override
        public void run() {
            originalRuns.incrementAndGet();
        }
    }

    public interface FakeParty {}

    public static class FakeListener implements FakeParty {
        final FakeService service = new FakeService();

        public void onVehicleStateChanged(Object vehicleState, int status) {}
    }

    public static class FakeService {
        Runnable startup;

        public void onCreate() {
            if (startup != null) startup.run();
        }

        static final FakeService host = new FakeService();

        final FakeDriveManager driveModeViewManager = new FakeDriveManager();

        Field driveModeViewManagerField() throws Exception {
            Field field = FakeService.class.getDeclaredField("driveModeViewManager");
            field.setAccessible(true);
            return field;
        }
    }

    public static class FakeDriveManager {
        static int lastMode;
        static boolean failReadAfterSet;
        static boolean failSet;

        public void setDriveMode(int mode) {
            if (failSet) throw new IllegalStateException("setter failed");
            lastMode = mode;
            if (failReadAfterSet) FakeCanBusManager.failRead = true;
        }
    }

    public static class FakeCanBusListener implements FakeParty {
        public void onAccStateChanged(int state) {}
    }

    public static class FakeCanBusManager {
        static volatile int mode = VehicleDriveOutingPolicyState.MODE_UNKNOWN;
        static volatile boolean failRead;

        public static FakeCanBusManager getInstance() {
            return new FakeCanBusManager();
        }

        public int getVehicleState(Object drivingModeSet) {
            if (failRead) throw new IllegalStateException("transient CAN read");
            return mode;
        }

        public int getAccStatus() {
            return 1;
        }
    }
}
