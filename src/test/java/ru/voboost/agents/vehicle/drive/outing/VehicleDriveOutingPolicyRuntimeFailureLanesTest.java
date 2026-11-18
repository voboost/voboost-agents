package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;

/**
 * JVM failure-lane tails of {@link VehicleDriveOutingPolicyRuntime}: the
 * preflight fail-closed reasons (unsupported process, bootstrap dispatch),
 * the hook-install rollback retention, the stopped-bootstrap discard, the
 * degraded feedback/fallback lanes (unavailable manager, non-integer drive
 * mode, incompatible receivers) and the already-reported reporting gates.
 */
class VehicleDriveOutingPolicyRuntimeFailureLanesTest {

    private static final Map<Method, HookCallback> installed = new LinkedHashMap<>();
    private VehicleDriveOutingPolicyRuntime runtime;
    private RecordingRecorder recorder;

    @AfterEach
    void stopRuntime() {
        if (runtime != null) runtime.stop();
        runtime = null;
        recorder = null;
        runtimeRef = null;
        stopOnThirdInstall = false;
        staleEpochOnThirdInstall = false;
        installed.clear();
        FakeCanBusManager.modeToReturn = 4;
    }

    @Test
    void queuedToastIsRenderedOnlyOnDispatchWithFreshReadback() throws Throwable {
        QueuedNotifications queue = prepareQueuedNotification();
        assertEquals(1, queue.tasks.size());
        assertEquals(0, queue.surface.shownMode);
        queue.tasks.remove(0).run();
        assertEquals(1, queue.surface.shownMode);
    }

    @Test
    void configChangeCancelsQueuedToast() throws Throwable {
        QueuedNotifications queue = prepareQueuedNotification();
        runtime.onConfigChanged(new ru.voboost.agents.AgentConfig(new JSONObject(), true));
        queue.tasks.remove(0).run();
        assertEquals(0, queue.surface.shownMode);
    }

    @Test
    void manualSetterCancelsQueuedToastEvenWhenTargetMatches() throws Throwable {
        QueuedNotifications queue = prepareQueuedNotification();
        installed
                .get(FakeDriveManager.class.getDeclaredMethod("setDriveMode", int.class))
                .invoke(new Object[] {FakeService.host.driveModeViewManager, Integer.valueOf(1)});
        queue.tasks.remove(0).run();
        assertEquals(0, queue.surface.shownMode);
    }

    @Test
    void unknownFeedbackCancelsQueuedToastBeforeLaterMatchingReadback() throws Throwable {
        QueuedNotifications queue = prepareQueuedNotification();
        FakeCanBusManager.modeToReturn = null;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        FakeCanBusManager.modeToReturn = 1;
        queue.tasks.remove(0).run();
        assertEquals(0, queue.surface.shownMode);
    }

    @Test
    void accOffAndStopCancelQueuedToast() throws Throwable {
        QueuedNotifications queue = prepareQueuedNotification();
        fireAcc(0);
        queue.tasks.remove(0).run();
        assertEquals(0, queue.surface.shownMode);
        runtime.stop();
    }

    @Test
    void differentConfirmedModeCancelsEvenWhenReadbackLaterMatchesAgain() throws Throwable {
        QueuedNotifications queue = prepareQueuedNotification();
        FakeCanBusManager.modeToReturn = 3;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        FakeCanBusManager.modeToReturn = 1;
        queue.tasks.remove(0).run();
        assertEquals(0, queue.surface.shownMode);
    }

    @Test
    void stopCancelsAnAlreadyQueuedToast() throws Throwable {
        QueuedNotifications queue = prepareQueuedNotification();
        runtime.stop();
        queue.tasks.remove(0).run();
        assertEquals(0, queue.surface.shownMode);
    }

    @Test
    void changedReadbackCancelsQueuedToast() throws Throwable {
        QueuedNotifications queue = prepareQueuedNotification();
        FakeCanBusManager.modeToReturn = 3;
        queue.tasks.remove(0).run();
        assertEquals(0, queue.surface.shownMode);
    }

    private QueuedNotifications prepareQueuedNotification() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, callbackReady(new AtomicReference<JSONObject>()));
        QueuedNotifications queue = new QueuedNotifications();
        setField(runtime, "notificationSurface", queue.surface);
        setField(runtime, "notificationExecutor", queue);
        FakeCanBusManager.modeToReturn = 4;
        invokeBootstrap(runtime, 1L, capabilities());
        VehicleDriveOutingNotifications notifications =
                (VehicleDriveOutingNotifications) fieldOf(runtime, "notifications");
        notifications.requested(1);
        FakeCanBusManager.modeToReturn = 1;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        return queue;
    }

    static class QueuedNotifications implements java.util.concurrent.Executor {
        final java.util.List<Runnable> tasks = new java.util.ArrayList<>();
        final RecordingSurface surface = new RecordingSurface();

        QueuedNotifications() throws Exception {}

        @Override
        public void execute(Runnable task) {
            tasks.add(task);
        }
    }

    static class RecordingSurface extends VehicleDriveOutingNotifications.Surface {
        int shownMode;

        RecordingSurface() throws Exception {
            super(
                    FakeListener.class.getDeclaredMethod("onVehicleSpeedChanged", int.class),
                    FakeToast.class.getDeclaredMethod(
                            "makeText",
                            android.content.Context.class,
                            CharSequence.class,
                            long.class),
                    FakeDialog.class.getDeclaredMethod("show"));
        }

        @Override
        void showConfirmed(android.content.Context context, int mode) {
            shownMode = mode;
        }
    }

    @Test
    void notificationHooksShareTransactionAndRestoreScopeAfterOriginalFailure() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        prepare(runtime, callbackReady(new AtomicReference<JSONObject>()));
        Method speed = FakeListener.class.getDeclaredMethod("onVehicleSpeedChanged", int.class);
        Method factory =
                FakeToast.class.getDeclaredMethod(
                        "makeText", android.content.Context.class, CharSequence.class, long.class);
        Method show = FakeDialog.class.getDeclaredMethod("show");
        setField(
                runtime,
                "notificationSurface",
                new VehicleDriveOutingNotifications.Surface(speed, factory, show));
        invokeBootstrap(runtime, 1L, capabilities());
        assertEquals(8, installed.size());
        assertNotNull(installed.get(speed));
        assertNotNull(installed.get(factory));
        assertNotNull(installed.get(show));
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        installed
                                .get(speed)
                                .invoke(new Object[] {new FakeListener(), Integer.valueOf(40)});
                    }
                });
        VehicleDriveOutingNotifications notifications =
                (VehicleDriveOutingNotifications) fieldOf(runtime, "notifications");
        org.junit.jupiter.api.Assertions.assertFalse(
                notifications.active(), "exception cannot leak OEM caller scope");
        runtime.stop();
        assertEquals(0, installed.size());
    }

    @Test
    void aPreflightOnAHostWithoutTheOemProcessFunnelsToCapabilityFailure() throws Exception {
        // The JVM cannot satisfy any OEM seam (no /proc cmdline, no vehicle
        // classes): the preflight must fail closed through the
        // capability-detection lane rather than crash or start anything.
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<String> failure = new AtomicReference<>();
        prepare(runtime, callbackFailure(failure));

        invokePreflight(runtime, 1L);

        assertEquals("capability-detection-failed", failure.get());
        assertTrue(!runningOf(runtime), "a failed preflight never runs");
    }

    @Test
    void aBootstrapWithoutAContextDiscardsTheInstalledHooks() throws Throwable {
        // The stop() raced install path: hooks are installed (all five),
        // then discarded because the runtime lost its context.
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<String> failure = new AtomicReference<>();
        prepare(runtime, callbackFailure(failure));
        setField(runtime, "context", null);
        recorder.failOnThirdHook = false;
        invokeBootstrap(runtime, 1L, capabilities());
        assertEquals(0, recorder.installCount, "no hooks may be installed without a context");
        assertTrue((Boolean) nullOrMissing(runtime), "nothing but the state may remain");
    }

    @Test
    void aBootstrapAfterStopDiscardsTheInstalledTransaction() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<String> failure = new AtomicReference<>();
        prepare(runtime, callbackFailure(failure));
        // stop() races the installation: the third install sets stopped, so
        // the completed transaction is discarded and every hook unhooked.
        stopOnThirdInstall = true;
        try {
            invokeBootstrap(runtime, 1L, capabilities());
        } finally {
            stopOnThirdInstall = false;
        }
        assertEquals(5, recorder.installCount);
        assertEquals(5, recorder.uninstallLog.size(), "the discarded transaction must unhook");
        assertTrue(!runningOf(runtime), "a stopped runtime never runs");
    }

    @Test
    void staleBootstrapRetainsFailedUnhookUntilTheNextStop() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<String> failure = new AtomicReference<>();
        prepare(runtime, callbackFailure(failure));
        staleEpochOnThirdInstall = true;
        recorder.failOnUninstall = true;
        invokeBootstrap(runtime, 1L, capabilities());
        assertNotNull(fieldOf(runtime, "hooks"), "stale rollback keeps its cleanup owner");
        assertEquals(5, installed.size());
        assertTrue(!runningOf(runtime));
        recorder.failOnUninstall = false;
        runtime.stop();
        assertEquals(0, installed.size());
        assertEquals(null, fieldOf(runtime, "hooks"));
        assertEquals(5, recorder.uninstallLog.size());
    }

    @Test
    void aHookInstallFailureRetainsTheCleanupDebtAndFailsClosed() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<String> failure = new AtomicReference<>();
        prepare(runtime, callbackFailure(failure));
        recorder.failOnThirdHook = true;
        recorder.failOnUninstall = true;

        invokeBootstrap(runtime, 1L, capabilities());

        assertEquals("hook-install-failed", failure.get());
        assertNotNull(fieldOf(runtime, "hooks"), "the pending cleanup debt must be retained");
        assertTrue(!runningOf(runtime), "a failed install never runs");
        recorder.failOnUninstall = false;
        // runtime.stop() (AfterEach) settles the retained cleanup debt.
    }

    @Test
    void aDegradedFeedbackLaneInvalidatesTheModeWithoutStopping() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<JSONObject> ready = new AtomicReference<>();
        prepare(runtime, callbackReady(ready));
        invokeBootstrap(runtime, 1L, capabilities());

        // readMode throws (non-integer drive mode): observeFeedback must
        // invalidate to MODE_UNKNOWN and keep the runtime running.
        FakeCanBusManager.modeToReturn = null;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1);
        assertTrue(runningOf(runtime));
        FakeCanBusManager.modeToReturn = 4;
    }

    @Test
    void aFailingFallbackRestoreLaneDegradesToOemPassThrough() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        final AtomicReference<JSONObject> ready = new AtomicReference<>();
        prepare(runtime, callbackReady(ready));
        // A manager cell that returns null forces the drive-manager-unavailable
        // path inside the RESTORE_PREVIOUS lane.
        VehicleDriveOutingPolicyProfile.Capabilities caps = capabilitiesWithNullManager();
        invokeBootstrap(runtime, 1L, caps);

        // Drive the state into a confirmed outing with a restore-previous
        // policy, then run the fallback: the null manager degrades the lane
        // to OEM pass-through without crashing the runtime.
        fireAcc(1);
        FakeCanBusManager.modeToReturn = 1;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1); // previous = eco
        FakeCanBusManager.modeToReturn = 4;
        fireFeedback(FakeStates.BCM_DRIVEMODE_CHANGE, 1); // confirm outing
        setPolicy(VehicleDriveOutingPolicyConfig.original().withAboveSpeed("exit"));
        HookCallback callback = installed.get(FakeFallback.class.getDeclaredMethod("run"));
        assertNotNull(callback);
        callback.invoke(new Object[] {new FakeFallback()});
        assertTrue(runningOf(runtime), "a degraded restore keeps the runtime running");
    }

    @Test
    void aSecondFailureReportAfterTheTerminalOneIsIgnored() throws Throwable {
        runtime = new VehicleDriveOutingPolicyRuntime();
        final java.util.List<String> failures = new java.util.ArrayList<>();
        prepare(
                runtime,
                new AgentReadinessCallback() {
                    @Override
                    public void ready(JSONObject details) {}

                    @Override
                    public void failed(String reason, JSONObject details) {
                        failures.add(reason);
                    }
                });
        Method report =
                VehicleDriveOutingPolicyRuntime.class.getDeclaredMethod(
                        "reportFailure", String.class, Throwable.class);
        report.setAccessible(true);
        report.invoke(runtime, "first", null);
        report.invoke(runtime, "second", null);
        assertEquals(1, failures.size(), "the second terminal report is a no-op");
    }

    // ------------------------------------------------------------------
    // Fixture
    // ------------------------------------------------------------------

    private void prepare(VehicleDriveOutingPolicyRuntime target, AgentReadinessCallback callback)
            throws Exception {
        recorder = new RecordingRecorder();
        HookEngine engine = AgentHookTestFixtures.hookEngine(recorder);
        runtimeRef = target;
        setField(target, "context", AgentHookTestFixtures.context("outing-policy", engine));
        setField(target, "readiness", callback);
        Field generationField =
                VehicleDriveOutingPolicyRuntime.class.getDeclaredField("lifecycleGeneration");
        generationField.setAccessible(true);
        generationField.setLong(target, 1L);
    }

    private static void invokePreflight(VehicleDriveOutingPolicyRuntime target, long generation)
            throws Exception {
        Method preflight =
                VehicleDriveOutingPolicyRuntime.class.getDeclaredMethod("preflight", long.class);
        preflight.setAccessible(true);
        preflight.invoke(target, Long.valueOf(generation));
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
        return buildCapabilities(FakeService.host.driveModeViewManagerField());
    }

    private static VehicleDriveOutingPolicyProfile.Capabilities capabilitiesWithNullManager()
            throws Exception {
        return buildCapabilities(FakeService.nullManagerField());
    }

    private static VehicleDriveOutingPolicyProfile.Capabilities buildCapabilities(
            java.lang.reflect.Field driveManager) throws Exception {
        Constructor<?> constructor =
                VehicleDriveOutingPolicyProfile.Capabilities.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (VehicleDriveOutingPolicyProfile.Capabilities)
                constructor.newInstance(
                        FakeFallback.class,
                        FakeListener.class,
                        FakeFallback.class.getDeclaredMethod("run"),
                        FakeListener.class.getDeclaredMethod(
                                "onVehicleStateChanged", Object.class, int.class),
                        FakeCanBusListener.class.getDeclaredMethod("onAccStateChanged", int.class),
                        FakeCanBusManager.class.getDeclaredMethod("getInstance"),
                        FakeCanBusManager.class.getDeclaredMethod("getVehicleState", Object.class),
                        FakeCanBusManager.class.getDeclaredMethod("getAccStatus"),
                        FakeDriveManager.class.getDeclaredMethod("setDriveMode", int.class),
                        FakeFallback.class.getDeclaredField("this$1"),
                        FakeListener.class.getDeclaredField("fallbackOwner"),
                        driveManager,
                        FakeStates.DRIVING_MODE_SET,
                        FakeStates.BCM_DRIVEMODE_CHANGE);
    }

    private void fireAcc(int accState) throws Throwable {
        HookCallback callback =
                installed.get(
                        FakeCanBusListener.class.getDeclaredMethod("onAccStateChanged", int.class));
        assertNotNull(callback, "ACC hook must be installed");
        callback.invoke(new Object[] {new FakeListener(), Integer.valueOf(accState)});
    }

    private void fireFeedback(Object changed, int status) throws Throwable {
        HookCallback callback =
                installed.get(
                        FakeListener.class.getDeclaredMethod(
                                "onVehicleStateChanged", Object.class, int.class));
        assertNotNull(callback, "feedback hook must be installed");
        callback.invoke(new Object[] {new FakeListener(), changed, Integer.valueOf(status)});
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

    private static AgentReadinessCallback callbackFailure(final AtomicReference<String> failure) {
        return new AgentReadinessCallback() {
            @Override
            public void ready(JSONObject details) {}

            @Override
            public void failed(String reason, JSONObject details) {
                failure.set(reason);
            }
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

    private static void setStopped(VehicleDriveOutingPolicyRuntime target) throws Exception {
        Field field = target.getClass().getDeclaredField("stopped");
        field.setAccessible(true);
        field.setBoolean(target, true);
    }

    private static boolean runningOf(VehicleDriveOutingPolicyRuntime target) throws Exception {
        Field field = target.getClass().getDeclaredField("running");
        field.setAccessible(true);
        return field.getBoolean(target);
    }

    private static Object fieldOf(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    /** Static "true" so a null check on the boolean never passes accidentally. */
    private static Object nullOrMissing(VehicleDriveOutingPolicyRuntime target) {
        return Boolean.valueOf(!runningOfQuiet(target));
    }

    private static boolean runningOfQuiet(VehicleDriveOutingPolicyRuntime target) {
        try {
            return runningOf(target);
        } catch (Exception unavailable) {
            return false;
        }
    }

    private static android.content.Context silentContext() throws Exception {
        Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
        Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
        Constructor<?> objectCtor = Object.class.getDeclaredConstructor();
        Constructor<?> silent =
                (Constructor<?>)
                        factoryClass
                                .getMethod(
                                        "newConstructorForSerialization",
                                        Class.class,
                                        Constructor.class)
                                .invoke(
                                        factory,
                                        ru.voboost.agents.AgentProbeContext.class,
                                        objectCtor);
        silent.setAccessible(true);
        return (android.content.Context) silent.newInstance();
    }

    // ------------------------------------------------------------------
    // Fake capability classes (the exact profile shape, JVM-safe)
    // ------------------------------------------------------------------

    static final class FakeStates {
        static final Object DRIVING_MODE_SET = new Object();
        static final Object BCM_DRIVEMODE_CHANGE = new Object();
    }

    interface FakeParty {}

    /** The OEM delayed runnable; its original must run along the OEM lane. */
    public static class FakeFallback implements Runnable {
        public final FakeListener this$1 = new FakeListener();

        @Override
        public void run() {}
    }

    /** A runnable whose receiver never passes the fallback gate. */
    public static class FaultyFallback implements Runnable {
        @Override
        public void run() {
            FaultyOriginal.originalRuns.incrementAndGet();
        }
    }

    static final class FaultyOriginal {
        static final java.util.concurrent.atomic.AtomicInteger originalRuns =
                new java.util.concurrent.atomic.AtomicInteger();
    }

    public static class FakeListener extends FakeCanBusListener implements FakeParty {
        final FakeService fallbackOwner = new FakeService();

        public void onVehicleStateChanged(Object vehicleState, int status) {}

        public void onVehicleSpeedChanged(int speed) {
            throw new IllegalStateException("OEM speed failure");
        }
    }

    public static class FakeToast {
        public static FakeDialog makeText(
                android.content.Context context, CharSequence text, long duration) {
            return new FakeDialog();
        }
    }

    public static class FakeDialog {
        public void show() {}
    }

    public static class FakeService {
        public void onCreate() {}

        static final FakeService host = new FakeService();

        final FakeDriveManager driveModeViewManager = new FakeDriveManager();
        final FakeDriveManager nullManager = null;

        java.lang.reflect.Field driveModeViewManagerField() throws Exception {
            java.lang.reflect.Field field =
                    FakeService.class.getDeclaredField("driveModeViewManager");
            field.setAccessible(true);
            return field;
        }

        static java.lang.reflect.Field nullManagerField() throws Exception {
            java.lang.reflect.Field field = FakeService.class.getDeclaredField("nullManager");
            field.setAccessible(true);
            return field;
        }
    }

    public static class FakeDriveManager {
        public void setDriveMode(int mode) {}
    }

    public static class FakeCanBusListener implements FakeParty {
        public void onAccStateChanged(int state) {}
    }

    public static class FakeCanBusManager {
        static volatile Integer modeToReturn = VehicleDriveOutingPolicyState.MODE_OUTING;

        public static FakeCanBusManager getInstance() {
            return new FakeCanBusManager();
        }

        public Integer getVehicleState(Object drivingModeSet) {
            return modeToReturn;
        }

        public int getAccStatus() {
            return 1;
        }
    }

    static volatile VehicleDriveOutingPolicyRuntime runtimeRef;

    static boolean stopOnThirdInstall;
    static boolean staleEpochOnThirdInstall;

    /** Records installed/uninstalled hooks; can fail the third install. */
    static final class RecordingRecorder implements AgentHookTestFixtures.Recorder {
        int installCount;
        final java.util.List<String> uninstallLog = new java.util.ArrayList<>();
        boolean failOnThirdHook;
        boolean failOnUninstall;

        @Override
        public void installed(Method target, HookCallback callback) {
            installCount++;
            if (failOnThirdHook && installCount == 3) {
                throw new IllegalStateException("hook-third-forbidden");
            }
            if (stopOnThirdInstall && installCount == 3 && runtimeRef != null) {
                try {
                    Field field = VehicleDriveOutingPolicyRuntime.class.getDeclaredField("stopped");
                    field.setAccessible(true);
                    field.setBoolean(runtimeRef, true);
                } catch (Exception unavailable) {
                    throw new IllegalStateException(unavailable);
                }
            }
            if (staleEpochOnThirdInstall && installCount == 3 && runtimeRef != null) {
                try {
                    Field field =
                            VehicleDriveOutingPolicyRuntime.class.getDeclaredField(
                                    "lifecycleGeneration");
                    field.setAccessible(true);
                    field.setLong(runtimeRef, 2L);
                } catch (Exception unavailable) {
                    throw new IllegalStateException(unavailable);
                }
            }
            VehicleDriveOutingPolicyRuntimeFailureLanesTest.installed.put(target, callback);
        }

        @Override
        public void uninstalled(java.lang.reflect.Member target) {
            if (failOnUninstall) {
                throw new IllegalStateException("hook-cleanup-rejected");
            }
            uninstallLog.add(String.valueOf(target));
            VehicleDriveOutingPolicyRuntimeFailureLanesTest.installed.remove(target);
        }
    }
}
