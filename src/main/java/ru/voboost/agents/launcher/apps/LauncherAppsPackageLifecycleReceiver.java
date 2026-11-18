package ru.voboost.agents.launcher.apps;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentDiagnostics;

/** Thin package-broadcast adapter; worker debounce/reconcile is owned by the agent. */
public final class LauncherAppsPackageLifecycleReceiver extends BroadcastReceiver {
    private static final String AGENT_ID = "launcher-apps";

    public interface Listener {
        void onPackageGeneration(LauncherAppsPackageLifecycleGeneration.Request request);
    }

    private final LauncherAppsPackageLifecycleGeneration generations;
    private final Listener listener;

    public LauncherAppsPackageLifecycleReceiver(
            LauncherAppsPackageLifecycleGeneration generations, Listener listener) {
        if (generations == null || listener == null) {
            throw new IllegalArgumentException("package-listener-required");
        }
        this.generations = generations;
        this.listener = listener;
    }

    public static IntentFilter intentFilter() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        filter.addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED);
        filter.addDataScheme("package");
        return filter;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getData() == null) {
            AgentDiagnostics.debug(AGENT_ID, "package.broadcast", "ignored-missing-data");
            return;
        }
        LauncherAppsPackageLifecycleGeneration.Event event = event(intent.getAction());
        if (event == null) {
            AgentDiagnostics.debug(
                    AGENT_ID, "package.broadcast", "ignored-action", "action", intent.getAction());
            return;
        }
        LauncherAppsPackageLifecycleGeneration.Request request =
                generations.request(
                        intent.getData().getSchemeSpecificPart(),
                        event,
                        intent.getBooleanExtra(Intent.EXTRA_REPLACING, false));
        if (request != null) {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "package.broadcast",
                    "accepted",
                    "package_name",
                    intent.getData().getSchemeSpecificPart(),
                    "package_event",
                    event.name(),
                    "generation",
                    request.generation());
            listener.onPackageGeneration(request);
        } else {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "package.broadcast",
                    "ignored-replacing-remove",
                    "package_name",
                    intent.getData().getSchemeSpecificPart());
        }
    }

    private static LauncherAppsPackageLifecycleGeneration.Event event(String action) {
        if (Intent.ACTION_PACKAGE_ADDED.equals(action)) {
            return LauncherAppsPackageLifecycleGeneration.Event.ADDED;
        }
        if (Intent.ACTION_PACKAGE_REMOVED.equals(action)) {
            return LauncherAppsPackageLifecycleGeneration.Event.REMOVED;
        }
        if (Intent.ACTION_PACKAGE_CHANGED.equals(action)) {
            return LauncherAppsPackageLifecycleGeneration.Event.CHANGED;
        }
        if (Intent.ACTION_PACKAGE_REPLACED.equals(action)) {
            return LauncherAppsPackageLifecycleGeneration.Event.REPLACED;
        }
        if (Intent.ACTION_PACKAGE_FULLY_REMOVED.equals(action)) {
            return LauncherAppsPackageLifecycleGeneration.Event.FULLY_REMOVED;
        }
        return null;
    }
}
