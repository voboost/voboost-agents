package ru.voboost.agents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Collections;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.content.pm.ApplicationInfo;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Process;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.Implementation;
import org.robolectric.shadows.ShadowApplicationPackageManager;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowAppTask;
import org.robolectric.shadows.ShadowProcess;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30}, shadows = AgentProcessRestartTest.LaunchPackageManager.class)
public class AgentProcessRestartTest {
    private static Intent launchEntry;
    private static ActivityInfo activityOverride;

    @Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
    public static class LaunchPackageManager extends ShadowApplicationPackageManager {
        @Implementation
        protected ActivityInfo getActivityInfo(ComponentName component, int flags)
                throws PackageManager.NameNotFoundException {
            if (activityOverride != null) return activityOverride;
            return super.getActivityInfo(component, flags);
        }

        @Implementation
        protected Intent getLaunchIntentForPackage(String packageName) {
            return launchEntry == null ? null : new Intent(launchEntry);
        }
    }

    private Context context;
    private AgentContext agent;
    private String process;
    private long acknowledgedGeneration = 2;

    @Before
    public void setUp() {
        launchEntry = null;
        activityOverride = null;
        context = RuntimeEnvironment.getApplication();
        ShadowProcess.setPid(4332);
        ShadowProcess.setUid(12345);
        ShadowProcess.clearKilledProcesses();
        context.getApplicationInfo().uid = Process.myUid();
        context.getApplicationInfo().flags = 0;
        process = context.getPackageName();
        ActivityManager.RunningAppProcessInfo current = new ActivityManager.RunningAppProcessInfo();
        current.pid = Process.myPid();
        current.uid = Process.myUid();
        current.processName = process;
        Shadows.shadowOf((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE))
                .setProcesses(Collections.singletonList(current));
        agent = AgentContext.createFixture(
                "launcher-apps", new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                context, getClass().getClassLoader(), process);
        AgentEvents.installNativeBridge(new AgentEvents.NativeBridge() {
            private long emitted;

            @Override
            public void emit(long request, String source, String type, String payload) {
                assertEquals("runtime", source);
                assertEquals("restart", type);
                assertEquals("process:2", payload);
                emitted = request;
            }

            @Override
            public String takeMutationAck(long request) {
                assertEquals(emitted, request);
                return "{\"schemaVersion\":1,\"documentGeneration\":" + acknowledgedGeneration + "}";
            }
        });
    }

    @After
    public void clearBridge() {
        AgentEvents.installNativeBridge(null);
    }

    @Test
    public void staleRootAcknowledgementCannotScheduleOrKillAnything() {
        context.getApplicationInfo().flags = ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_PERSISTENT;
        acknowledgedGeneration = 1;
        assertThrows(IllegalStateException.class,
                () -> AgentProcessRestart.request(agent, process, 2));
        assertNull(alarms().peekNextScheduledAlarm());
        assertFalse(ShadowProcess.wasKilled(Process.myPid()));
    }

    @Test
    public void wrongProcessCannotScheduleOrKillAnything() {
        assertThrows(IllegalStateException.class,
                () -> AgentProcessRestart.request(agent, "another.process", 2));
        assertNull(alarms().peekNextScheduledAlarm());
        assertFalse(ShadowProcess.wasKilled(Process.myPid()));
    }

    @Test
    public void wrongUidCannotScheduleOrKillAnything() {
        context.getApplicationInfo().uid++;
        assertThrows(IllegalStateException.class,
                () -> AgentProcessRestart.request(agent, process, 2));
        assertNull(alarms().peekNextScheduledAlarm());
        assertFalse(ShadowProcess.wasKilled(Process.myPid()));
    }

    @Test
    public void persistentSystemApplicationOnlyExitsItsOwnProcess() throws Exception {
        context.getApplicationInfo().flags = ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_PERSISTENT;
        AgentProcessRestart.request(agent, process, 2);
        awaitOwnExit();
        assertNull(alarms().peekNextScheduledAlarm());
        assertFalse(ShadowProcess.wasKilled(Process.myPid() + 1));
    }

    @Test
    public void runningOwnServiceIsScheduledBeforeOwnExit() throws Exception {
        ActivityManager.RunningServiceInfo service = new ActivityManager.RunningServiceInfo();
        service.pid = Process.myPid();
        service.uid = Process.myUid();
        service.service = new ComponentName(context.getPackageName(), "example.OwnService");
        Shadows.shadowOf((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE))
                .setServices(Collections.singletonList(service));
        AgentProcessRestart.request(agent, process, 2);
        assertNotNull(alarms().peekNextScheduledAlarm());
        assertEquals(1, alarms().getScheduledAlarms().size());
        awaitOwnExit();
        assertFalse(ShadowProcess.wasKilled(Process.myPid() + 1));
    }

    @Test
    public void applicationWithoutLaunchEntryExitsOnlyAfterRootPermission() throws Exception {
        acknowledgedGeneration = 1;
        assertThrows(IllegalStateException.class,
                () -> AgentProcessRestart.request(agent, process, 2));
        assertNull(alarms().peekNextScheduledAlarm());
        assertFalse(ShadowProcess.wasKilled(Process.myPid()));
        acknowledgedGeneration = 2;
        AgentProcessRestart.request(agent, process, 2);
        awaitOwnExit();
        assertNull(alarms().peekNextScheduledAlarm());
        assertFalse(ShadowProcess.wasKilled(Process.myPid() + 1));
    }

    @Test
    public void foreignLaunchComponentCannotScheduleOrKillAnything() {
        installLaunchEntry("foreign.application");
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> AgentProcessRestart.request(agent, process, 2));
        assertEquals("restart-entry-unavailable", failure.getMessage());
        assertNull(alarms().peekNextScheduledAlarm());
        assertFalse(ShadowProcess.wasKilled(Process.myPid()));
    }

    @Test
    public void ownLaunchActivityIsScheduledBeforeOwnExit() throws Exception {
        installLaunchEntry(context.getPackageName());
        AgentProcessRestart.request(agent, process, 2);
        assertNotNull(alarms().peekNextScheduledAlarm());
        awaitOwnExit();
        assertFalse(ShadowProcess.wasKilled(Process.myPid() + 1));
    }

    @Test
    public void foregroundOwnTaskTakesPriorityOverRunningService() throws Exception {
        ComponentName component = installForegroundTask();
        AgentProcessRestart.request(agent, process, 2);
        assertTrue(Shadows.shadowOf(alarms().peekNextScheduledAlarm().operation).isActivity());
        assertEquals(component, Shadows.shadowOf(alarms().peekNextScheduledAlarm().operation).getSavedIntent().getComponent());
        assertEquals(7, Shadows.shadowOf(alarms().peekNextScheduledAlarm().operation).getSavedIntent().getIntExtra("task-state", -1));
        awaitOwnExit();
    }

    @Test
    public void backgroundTaskKeepsServiceRestartWithoutOpeningActivity() throws Exception {
        installForegroundTask();
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.RunningAppProcessInfo current = manager.getRunningAppProcesses().get(0);
        current.importance = ActivityManager.RunningAppProcessInfo.IMPORTANCE_BACKGROUND;
        Shadows.shadowOf(manager).setProcesses(Collections.singletonList(current));
        AgentProcessRestart.request(agent, process, 2);
        assertTrue(Shadows.shadowOf(alarms().peekNextScheduledAlarm().operation).isService());
        awaitOwnExit();
    }

    @Test
    public void ambiguousForegroundTasksKeepServiceRestartWithoutChoosingActivity() throws Exception {
        installTwoForegroundTasks();
        AgentProcessRestart.request(agent, process, 2);
        assertTrue(Shadows.shadowOf(alarms().peekNextScheduledAlarm().operation).isService());
        awaitOwnExit();
        assertFalse(ShadowProcess.wasKilled(Process.myPid() + 1));
    }

    @Test
    public void ambiguousForegroundTasksWithoutEntryOnlyExitOwnProcess() throws Exception {
        installTwoForegroundTasks();
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        Shadows.shadowOf(manager).setServices(Collections.emptyList());
        AgentProcessRestart.request(agent, process, 2);
        awaitOwnExit();
        assertNull(alarms().peekNextScheduledAlarm());
        assertFalse(ShadowProcess.wasKilled(Process.myPid() + 1));
    }

    private void installTwoForegroundTasks() {
        installForegroundTask();
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.AppTask first = manager.getAppTasks().get(0);
        ComponentName component = new ComponentName(context.getPackageName(), "example.SecondActivity");
        ActivityInfo activity = new ActivityInfo();
        activity.name = component.getClassName(); activity.packageName = context.getPackageName();
        activity.applicationInfo = context.getApplicationInfo(); activity.enabled = true; activity.processName = process;
        Shadows.shadowOf(context.getPackageManager()).addOrUpdateActivity(activity);
        ActivityManager.RecentTaskInfo info = new ActivityManager.RecentTaskInfo();
        info.topActivity = component; info.baseIntent = new Intent().setComponent(component);
        ActivityManager.AppTask second = ShadowAppTask.newInstance();
        Shadows.shadowOf(second).setTaskInfo(info);
        Shadows.shadowOf(manager).setAppTasks(java.util.Arrays.asList(first, second));
    }

    @Test
    public void foreignForegroundActivityIdentityCannotScheduleOrKillAnything() throws Exception {
        ComponentName component = installForegroundTask();
        ActivityInfo activity = context.getPackageManager().getActivityInfo(component, 0);
        activity.applicationInfo = new ApplicationInfo(context.getApplicationInfo());
        activity.applicationInfo.uid++;
        activityOverride = activity;
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> AgentProcessRestart.request(agent, process, 2));
        assertEquals("restart-activity-identity-mismatch", failure.getMessage());
        activity.applicationInfo.uid = Process.myUid();
        activity.processName = process + ":foreign";
        failure = assertThrows(IllegalStateException.class,
                () -> AgentProcessRestart.request(agent, process, 2));
        assertEquals("restart-activity-identity-mismatch", failure.getMessage());
        assertNull(alarms().peekNextScheduledAlarm());
        assertFalse(ShadowProcess.wasKilled(Process.myPid()));
    }

    private ComponentName installForegroundTask() {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.RunningAppProcessInfo current = new ActivityManager.RunningAppProcessInfo();
        current.pid = Process.myPid(); current.uid = Process.myUid(); current.processName = process;
        current.importance = ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
        Shadows.shadowOf(manager).setProcesses(Collections.singletonList(current));
        ComponentName component = new ComponentName(context.getPackageName(), "example.ActiveActivity");
        ActivityInfo activity = new ActivityInfo();
        activity.name = component.getClassName(); activity.packageName = context.getPackageName();
        activity.applicationInfo = context.getApplicationInfo(); activity.enabled = true; activity.processName = process;
        PackageInfo packageInfo = new PackageInfo(); packageInfo.packageName = context.getPackageName();
        packageInfo.applicationInfo = context.getApplicationInfo(); packageInfo.activities = new ActivityInfo[] {activity};
        Shadows.shadowOf(context.getPackageManager()).installPackage(packageInfo);
        ActivityManager.RecentTaskInfo info = new ActivityManager.RecentTaskInfo();
        info.topActivity = component;
        info.baseIntent = new Intent().setComponent(component).putExtra("task-state", 7);
        ActivityManager.AppTask task = ShadowAppTask.newInstance();
        Shadows.shadowOf(task).setTaskInfo(info);
        Shadows.shadowOf(manager).setAppTasks(Collections.singletonList(task));
        ActivityManager.RunningServiceInfo service = new ActivityManager.RunningServiceInfo();
        service.pid = Process.myPid(); service.uid = Process.myUid();
        service.service = new ComponentName(context.getPackageName(), "example.OwnService");
        Shadows.shadowOf(manager).setServices(Collections.singletonList(service));
        return component;
    }

    @Test
    public void executorRestartStateFailureCannotBlockAuthorizedOwnExit() throws Exception {
        java.lang.reflect.Field field = AgentEntry.class.getDeclaredField("executors"); field.setAccessible(true);
        @SuppressWarnings("unchecked") java.util.List<Object> slots = (java.util.List<Object>) field.get(null);
        assertTrue(slots.isEmpty());
        Class<?> type = Class.forName("ru.voboost.agents.AgentEntry$ExecutorSlot");
        java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor(String.class, AgentExecutor.class); constructor.setAccessible(true);
        slots.add(constructor.newInstance("broken", new AgentExecutor() {
            @Override public void start(AgentContext ignored) {}
            @Override public void stop() {}
            @Override public Bundle captureRestartState(ComponentName target) { throw new IllegalStateException("fixture"); }
        }));
        try {
            installLaunchEntry(context.getPackageName());
            launchEntry.putExtra(AgentExecutor.restartStateKey("broken"), "stale");
            AgentProcessRestart.request(agent, process, 2);
            android.content.Intent saved = Shadows.shadowOf(alarms().peekNextScheduledAlarm().operation).getSavedIntent();
            assertEquals(context.getPackageName(), saved.getComponent().getPackageName());
            assertFalse(saved.hasExtra(AgentExecutor.restartStateKey("broken")));
            awaitOwnExit();
        } finally { slots.clear(); }
    }

    private void installLaunchEntry(String packageName) {
        launchEntry = new Intent(Intent.ACTION_MAIN)
                .setComponent(new ComponentName(packageName, packageName + ".MainActivity"));
    }

    private ShadowAlarmManager alarms() {
        return Shadows.shadowOf((AlarmManager) context.getSystemService(Context.ALARM_SERVICE));
    }

    private void awaitOwnExit() throws Exception {
        long deadline = System.nanoTime() + 2_000_000_000L;
        while (!ShadowProcess.wasKilled(Process.myPid()) && System.nanoTime() < deadline) Thread.sleep(10);
        assertTrue(ShadowProcess.wasKilled(Process.myPid()));
    }
}
