package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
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
 * native layer. Passive Android lifecycle callbacks can admit the policy after an empty
 * bootstrap but must never admit another or ambiguous service. An observed loss closes
 * policy admission immediately, then revokes readiness and removes both hook sets.
 */
class VehicleDriveOutingPolicyRuntimeSubjectTest {

    private static final String UI_SERVICE = "com.qinggan.app.vehiclebase.ui.VoiceListenerService";
    private static final String UI97_SERVICE =
            "com.qinggan.app.vehiclebase.ui97.VoiceListenerService";
    private final Map<Method, HookCallback> installed = new LinkedHashMap<>();
    private int hookAttempts;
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
    void completeUi97ContractDoesNotInstallHooksWhenOemStartsUi() throws Exception {
        assertServiceWaiting(() -> Collections.singletonMap(UI_SERVICE, new Object()));
    }

    @Test
    void noRunningVoiceServiceDoesNotInstallHooks() throws Exception {
        assertServiceWaiting(Collections::emptyMap);
    }

    @Test
    void unavailableRunningServicesQueryDoesNotInstallHooks() throws Exception {
        assertServiceWaiting(
                () -> {
                    throw new SecurityException("running services unavailable");
                });
    }

    @Test
    void bothRunningVoiceServicesDoNotInstallHooks() throws Exception {
        assertServiceWaiting(
                () -> {
                    Map<String, Object> services = new LinkedHashMap<>(startedUi97());
                    services.put(UI_SERVICE, new Object());
                    return services;
                });
    }

    @Test
    void lateUi97StartsPolicyOnTheSameRuntimeAndStopRevokesReady() throws Throwable {
        ServiceLifecycleFixture services = observeServices();
        services.assertWaiting();
        assertTrue(services.main.isEmpty(), "waiting must not poll");

        services.create(UI97_SERVICE);
        assertEquals(1, services.main.size());
        services.drainMain();
        assertEquals("ready", services.status.get());
        assertEquals(1, services.readyCalls);
        assertEquals(7, installed.size(), "two observers plus five policy hooks");

        services.stop(UI97_SERVICE);
        assertTrue(!running(), "policy must be disabled before deferred cleanup");
        services.create(UI_SERVICE);
        services.drainMain();
        assertEquals("oem-service-unconfirmed", services.status.get());
        assertEquals(1, services.readyCalls);
        assertEquals(0, installed.size());
    }

    @Test
    void lifecycleEventsForUiAndBothServicesNeverAdmitPolicy() throws Throwable {
        ServiceLifecycleFixture services = observeServices();
        services.create(UI_SERVICE);
        services.drainMain();
        services.assertWaiting();
        services.create(UI97_SERVICE);
        services.drainMain();
        services.assertWaiting();

        services.stop(UI_SERVICE);
        services.drainMain();
        assertEquals("ready", services.status.get());

        services.create(UI_SERVICE);
        assertTrue(!running());
        services.drainMain();
        assertEquals("oem-service-unsupported", services.status.get());
        assertEquals(0, installed.size());
    }

    @Test
    void fallbackInsideUiCreateRunsStockBeforeAfterHook() throws Throwable {
        ServiceLifecycleFixture services = activeKeepPolicy();
        services.thread.insideTransition = () -> assertTrue(fireFallback(new FakeFallback()));
        services.create(UI_SERVICE);
        services.drainMain();
        assertEquals("oem-service-unsupported", services.status.get());
    }

    @Test
    void fallbackInsideUi97StopRunsStockBeforeAfterHook() throws Throwable {
        ServiceLifecycleFixture services = activeKeepPolicy();
        services.thread.insideTransition = () -> assertTrue(fireFallback(new FakeFallback()));
        services.stop(UI97_SERVICE);
        services.drainMain();
        assertEquals("oem-service-unconfirmed", services.status.get());
    }

    @Test
    void nestedAndQueuedServiceTransitionsOnlyResumeFromTheLatestStableSnapshot() throws Throwable {
        ServiceLifecycleFixture services = activeKeepPolicy();
        services.create("unrelated.first");
        services.thread.insideTransition =
                () -> {
                    services.thread.insideTransition = () -> {};
                    services.create("unrelated.nested");
                    services.drainMain(); // Stale resume queued by the first transition.
                    assertTrue(
                            fireFallback(new FakeFallback()),
                            "the outer OEM method is still running");
                };
        services.create("unrelated.outer");
        assertTrue(fireFallback(new FakeFallback()), "no resume before a fresh snapshot");
        services.drainMain();
        assertTrue(!fireFallback(new FakeFallback()), "the stable ui97 may resume policy");
        assertEquals(1, services.readyCalls);
        assertEquals(7, hookAttempts, "resume must reuse the same transaction");
    }

    @Test
    void unrelatedServiceTransitionPreservesConfirmedPreviousModeInSameAccSession()
            throws Throwable {
        ServiceLifecycleFixture services = activePreviousPolicy();
        services.thread.insideTransition =
                () ->
                        assertTrue(
                                fireFallback(new FakeFallback()),
                                "fallback must remain stock during the transition");
        services.create("unrelated.service");
        services.drainMain();

        FakeDriveManager.lastMode = -1;
        assertTrue(
                !fireFallback(new FakeFallback()), "same-session previous mode must be restored");
        assertEquals(VehicleDriveOutingPolicyState.MODE_ECO, FakeDriveManager.lastMode);
        assertEquals(1, services.readyCalls);
    }

    @Test
    void accCycleInsideAnUnrelatedServiceTransitionDiscardsPreviousMode() throws Throwable {
        ServiceLifecycleFixture services = activePreviousPolicy();
        services.thread.insideTransition =
                () -> {
                    fireAcc(0);
                    fireAcc(1);
                };
        services.create("unrelated.service");
        services.drainMain();

        FakeDriveManager.lastMode = -1;
        assertTrue(fireFallback(new FakeFallback()), "ACC is ON again but the old session is gone");
        assertEquals(-1, FakeDriveManager.lastMode, "no stale mode restoration");
        assertEquals("ready", services.status.get());
    }

    @Test
    void lossOfUi97DoesNotUseThePreviousMode() throws Throwable {
        ServiceLifecycleFixture services = activePreviousPolicy();
        FakeDriveManager.lastMode = -1;
        services.thread.insideTransition = () -> assertTrue(fireFallback(new FakeFallback()));
        services.stop(UI97_SERVICE);
        assertTrue(fireFallback(new FakeFallback()), "no restoration while revocation is queued");
        services.drainMain();
        assertEquals("oem-service-unconfirmed", services.status.get());
        assertEquals(-1, FakeDriveManager.lastMode);
        assertEquals(0, installed.size());
    }

    @Test
    void replacingUi97InsideOneTransitionCannotReuseItsHistory() throws Throwable {
        ServiceLifecycleFixture services = activePreviousPolicy();
        FakeDriveManager.lastMode = -1;
        services.thread.insideTransition =
                () -> {
                    services.thread.insideTransition = () -> {};
                    services.stop(UI97_SERVICE);
                    services.create(UI97_SERVICE);
                };
        services.create("unrelated.outer");
        assertTrue(fireFallback(new FakeFallback()), "no restoration before stable confirmation");
        services.drainMain();
        assertEquals("oem-service-unconfirmed", services.status.get());
        assertEquals(-1, FakeDriveManager.lastMode);
        assertEquals(0, installed.size());
    }

    private ServiceLifecycleFixture activePreviousPolicy() throws Throwable {
        ServiceLifecycleFixture services = observeServices();
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_ECO;
        setPolicy(VehicleDriveOutingPolicyConfig.original().withExitTarget("previous"));
        services.create(UI97_SERVICE);
        services.drainMain();
        assertEquals("ready", services.status.get());
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        assertEquals(VehicleDriveOutingPolicyState.MODE_ECO, stateOf(runtime).previousMode());
        return services;
    }

    private ServiceLifecycleFixture activeKeepPolicy() throws Throwable {
        ServiceLifecycleFixture services = observeServices();
        FakeCanBusManager.mode = VehicleDriveOutingPolicyState.MODE_OUTING;
        setPolicy(VehicleDriveOutingPolicyConfig.original().withAboveSpeed("keep"));
        services.create(UI97_SERVICE);
        services.drainMain();
        assertEquals("ready", services.status.get());
        assertTrue(!fireFallback(new FakeFallback()), "positive control: policy owns the fallback");
        return services;
    }

    @Test
    void aServiceThatStopsBeforeDeferredAdmissionCannotReportReady() throws Throwable {
        ServiceLifecycleFixture services = observeServices();
        services.create(UI97_SERVICE);
        services.stop(UI97_SERVICE);
        services.drainMain();
        services.assertWaiting();
    }

    @Test
    void stoppingWhileWaitingCancelsDeferredAdmission() throws Throwable {
        ServiceLifecycleFixture services = observeServices();
        services.create(UI97_SERVICE);
        runtime.stop();
        services.drainMain();
        assertEquals("waiting", services.status.get());
        assertEquals(2, hookAttempts, "only the passive observers were installed");
        assertEquals(0, installed.size());
    }

    private void assertServiceWaiting(
            VehicleDriveOutingRuntimeProbe.Resolver<Map<String, Object>> services)
            throws Exception {
        runtime = new VehicleDriveOutingPolicyRuntime();
        ServiceLifecycleFixture fixture = new ServiceLifecycleFixture();
        prepare(runtime, 1L, fixture);
        // Provide a complete ui97 structural contract regardless of which OEM service is running.
        invokeBootstrap(runtime, 1L, capabilities(), services);
        assertAll(
                () -> assertEquals(0, hookAttempts, "no policy hooks may be installed"),
                () -> assertEquals("waiting", fixture.status.get()));
    }

    private ServiceLifecycleFixture observeServices() throws Exception {
        runtime = new VehicleDriveOutingPolicyRuntime();
        ServiceLifecycleFixture fixture = new ServiceLifecycleFixture();
        prepare(runtime, 1L, fixture);
        runtime.observeServicesOnMain(
                1L,
                capabilities(),
                new VehicleDriveOutingRuntimeProbe.ServiceLifecycle(
                        fixture.create, fixture.stop, () -> fixture.thread.registered),
                fixture.main::add);
        return fixture;
    }

    private boolean running() throws Exception {
        Field field = VehicleDriveOutingPolicyRuntime.class.getDeclaredField("running");
        field.setAccessible(true);
        return field.getBoolean(runtime);
    }

    private final class ServiceLifecycleFixture implements AgentReadinessCallback {
        final Method create = FakeActivityThread.class.getMethod("create", String.class);
        final Method stop = FakeActivityThread.class.getMethod("stop", String.class);
        final FakeActivityThread thread = new FakeActivityThread();
        final Queue<Runnable> main = new ArrayDeque<>();
        final AtomicReference<String> status = new AtomicReference<>("waiting");
        int readyCalls;

        ServiceLifecycleFixture() throws Exception {}

        @Override
        public void ready(JSONObject details) {
            readyCalls++;
            status.set("ready");
        }

        @Override
        public void failed(String reason, JSONObject details) {
            status.set(reason);
            // Like the shared controller, stop on terminal readiness failure.
            runtime.stop();
        }

        void create(String name) throws Throwable {
            installed.get(create).invoke(new Object[] {thread, name});
        }

        void stop(String name) throws Throwable {
            installed.get(stop).invoke(new Object[] {thread, name});
        }

        void drainMain() {
            while (!main.isEmpty()) main.remove().run();
        }

        void assertWaiting() {
            assertEquals("waiting", status.get());
            assertEquals(0, readyCalls);
            assertEquals(2, hookAttempts, "only passive observation is permitted");
            assertEquals(2, installed.size());
        }
    }

    public static final class FakeActivityThread {
        final Map<String, Object> registered = new LinkedHashMap<>();
        org.junit.jupiter.api.function.Executable insideTransition = () -> {};

        public void create(String name) throws Throwable {
            registered.put(name, new Object());
            insideTransition.execute();
        }

        public void stop(String name) throws Throwable {
            registered.remove(name);
            insideTransition.execute();
        }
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
    void runningUi97WithCompleteContractInstallsHooksAndReportsReady() throws Exception {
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
                                hookAttempts++;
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

    static Map<String, Object> startedUi97() {
        return Collections.singletonMap(UI97_SERVICE, new Object());
    }

    private static void invokeBootstrap(
            VehicleDriveOutingPolicyRuntime target, long generation, Object capabilities)
            throws Exception {
        invokeBootstrap(
                target,
                generation,
                capabilities,
                VehicleDriveOutingPolicyRuntimeSubjectTest::startedUi97);
    }

    private static void invokeBootstrap(
            VehicleDriveOutingPolicyRuntime target,
            long generation,
            Object capabilities,
            VehicleDriveOutingRuntimeProbe.Resolver<Map<String, Object>> startedServices)
            throws Exception {
        Method bootstrap =
                VehicleDriveOutingPolicyRuntime.class.getDeclaredMethod(
                        "bootstrapOnMain",
                        long.class,
                        VehicleDriveOutingPolicyProfile.Capabilities.class,
                        VehicleDriveOutingRuntimeProbe.Resolver.class);
        bootstrap.setAccessible(true);
        bootstrap.invoke(target, Long.valueOf(generation), capabilities, startedServices);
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
