package ru.voboost.agents;

import java.util.List;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Process;
import android.os.SystemClock;

import org.json.JSONObject;

/** Restarts only the application containing this injected runtime. */
final class AgentProcessRestart {
    private AgentProcessRestart() {}

    static void request(AgentContext agentContext, String process, long generation) {
        Context context = agentContext.androidContext();
        if (context == null) throw new IllegalStateException("restart-context-unavailable");
        final int pid = Process.myPid();
        ApplicationInfo application = context.getApplicationInfo();
        if (application == null || application.uid != Process.myUid()) {
            throw new IllegalStateException("restart-application-identity-mismatch");
        }
        ActivityManager manager =
                (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningAppProcessInfo> processes =
                manager == null ? null : manager.getRunningAppProcesses();
        boolean ownProcess = false;
        int importance = ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE;
        if (processes != null) {
            for (ActivityManager.RunningAppProcessInfo current : processes) {
                if (current.pid == pid
                        && current.uid == application.uid
                        && process.equals(current.processName)) {
                    ownProcess = true;
                    importance = current.importance;
                }
            }
        }
        if (!ownProcess) throw new IllegalStateException("restart-process-identity-unavailable");

        final PendingIntent launch;
        final AlarmManager alarm;
        if ((application.flags & ApplicationInfo.FLAG_PERSISTENT) != 0
                && (application.flags
                                & (ApplicationInfo.FLAG_SYSTEM
                                        | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))
                        != 0) {
            // ActivityManager owns recreation of persistent applications after process death.
            launch = null;
            alarm = null;
        } else {
            Intent intent = foregroundActivity(context, manager, process, importance);
            final boolean foreground = intent != null;
            boolean service = false;
            List<ActivityManager.RunningServiceInfo> services = manager.getRunningServices(64);
            if (intent == null && services != null) {
                for (ActivityManager.RunningServiceInfo current : services) {
                    ComponentName component = current.service;
                    if (current.pid == pid
                            && current.uid == application.uid
                            && component != null
                            && context.getPackageName().equals(component.getPackageName())) {
                        intent = new Intent().setComponent(component);
                        service = true;
                        break;
                    }
                }
            }
            if (intent == null) {
                intent =
                        context.getPackageManager()
                                .getLaunchIntentForPackage(context.getPackageName());
            }
            if (intent == null) {
                // A background package need not expose an entry point. Its caller or Android
                // owns the next activation; disabled hooks must not survive in this process.
                launch = null;
                alarm = null;
                AgentDiagnostics.info(
                        "runtime",
                        "process.restart.route",
                        "next-activation",
                        "process",
                        process,
                        "pid",
                        pid,
                        "applicationFlags",
                        application.flags);
            } else {
                if (intent.getComponent() == null
                        || !context.getPackageName()
                                .equals(intent.getComponent().getPackageName())) {
                    throw new IllegalStateException("restart-entry-unavailable");
                }
                alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
                if (alarm == null) throw new IllegalStateException("restart-alarm-unavailable");
                if (!service) AgentEntry.prepareRestartIntent(intent);
                int request = ("ru.voboost.restart:" + generation).hashCode();
                launch =
                        service
                                ? PendingIntent.getService(
                                        context, request, intent, PendingIntent.FLAG_CANCEL_CURRENT)
                                : PendingIntent.getActivity(
                                        context,
                                        request,
                                        intent,
                                        PendingIntent.FLAG_CANCEL_CURRENT
                                                | PendingIntent.FLAG_ONE_SHOT);
                AgentDiagnostics.info(
                        "runtime",
                        "process.restart.route",
                        service
                                ? "service"
                                : foreground ? "foreground-activity" : "launch-activity",
                        "process",
                        process,
                        "pid",
                        pid,
                        "component",
                        intent.getComponent().flattenToShortString(),
                        "applicationFlags",
                        application.flags);
            }
        }

        try {
            awaitPermission(generation);
            if (alarm != null) {
                alarm.setExact(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        SystemClock.elapsedRealtime() + 1000,
                        launch);
            }
            Thread exit =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    SystemClock.sleep(250);
                                    Process.killProcess(pid);
                                }
                            },
                            "voboost-process-restart");
            exit.setDaemon(true);
            exit.start();
        } catch (Throwable failure) {
            if (alarm != null) alarm.cancel(launch);
            if (launch != null) launch.cancel();
            throw failure;
        }
    }

    private static Intent foregroundActivity(
            Context context, ActivityManager manager, String process, int importance) {
        if (importance != ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                && importance != ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE)
            return null;
        List<ActivityManager.AppTask> tasks = manager.getAppTasks();
        if (tasks == null) return null;
        Intent selected = null;
        int candidates = 0;
        for (ActivityManager.AppTask task : tasks) {
            ActivityManager.RecentTaskInfo info = task.getTaskInfo();
            if (info == null
                    || info.baseIntent == null
                    || info.topActivity == null
                    || !context.getPackageName().equals(info.topActivity.getPackageName())
                    || !info.topActivity.equals(info.baseIntent.getComponent())) continue;
            final ActivityInfo activity;
            try {
                activity = context.getPackageManager().getActivityInfo(info.topActivity, 0);
            } catch (PackageManager.NameNotFoundException failure) {
                throw new IllegalStateException("restart-activity-unavailable", failure);
            }
            if (activity.applicationInfo == null
                    || activity.applicationInfo.uid != Process.myUid()
                    || !context.getPackageName().equals(activity.packageName)
                    || !process.equals(activity.processName)
                    || !activity.enabled
                    || !activity.applicationInfo.enabled) {
                throw new IllegalStateException("restart-activity-identity-mismatch");
            }
            candidates++;
            if (selected == null)
                selected = new Intent(info.baseIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        if (candidates > 1) {
            AgentDiagnostics.info(
                    "runtime",
                    "process.restart.task",
                    "route-declined",
                    "process",
                    process,
                    "reason",
                    "ambiguous-own-tasks",
                    "count",
                    candidates);
            return null;
        }
        return selected;
    }

    private static void awaitPermission(long generation) {
        long request = AgentEvents.emit("runtime", "restart", "process:" + generation);
        if (request <= 0) throw new IllegalStateException("restart-request-unavailable");
        long deadline = SystemClock.elapsedRealtime() + 5000;
        while (SystemClock.elapsedRealtime() < deadline) {
            String acknowledgement = AgentEvents.pollMutationAck(request);
            if (acknowledgement != null) {
                try {
                    JSONObject document = new JSONObject(acknowledgement);
                    if (document.getInt("schemaVersion") != 1
                            || document.getLong("documentGeneration") < generation) {
                        throw new IllegalStateException("restart-acknowledgement-mismatch");
                    }
                    return;
                } catch (org.json.JSONException failure) {
                    throw new IllegalStateException("restart-acknowledgement-invalid", failure);
                }
            }
            SystemClock.sleep(10);
        }
        throw new IllegalStateException("restart-acknowledgement-timeout");
    }
}
