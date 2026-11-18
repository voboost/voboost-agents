package ru.voboost.agents.steering.mediaappswitcher;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;

import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.media.apps.MediaAppsAppCatalog;

/** Agent-owned package scanner so discovery diagnostics and eligibility remain attributable. */
final class SteeringMediaAppSwitcherScanner {
    static final String MEDIA_BROWSER_SERVICE = "android.media.browse.MediaBrowserService";

    private static final String[] OEM_PACKAGE_PREFIXES = {
        "com.qinggan",
        "com.pateo",
        "com.reachauto",
        "com.tencent.wecarflow",
        "com.kaolafm",
        "com.ex.dabplayer.pad",
        "com.android.bluetooth"
    };

    private final PackageManager packageManager;

    SteeringMediaAppSwitcherScanner(PackageManager packageManager) {
        if (packageManager == null) throw new IllegalArgumentException("package-manager-required");
        this.packageManager = packageManager;
    }

    MediaAppsAppCatalog scan(long generation, Locale locale) {
        List<ResolveInfo> resolved =
                packageManager.queryIntentServices(new Intent(MEDIA_BROWSER_SERVICE), 0);
        Map<String, ServiceInfo> candidates = new HashMap<String, ServiceInfo>();
        if (resolved != null) {
            for (ResolveInfo item : resolved) {
                ServiceInfo service = item == null ? null : item.serviceInfo;
                if (!eligibleService(service)) continue;
                ServiceInfo previous = candidates.get(service.packageName);
                if (previous == null || componentOf(service).compareTo(componentOf(previous)) < 0) {
                    candidates.put(service.packageName, service);
                }
            }
        }

        List<MediaAppsAppCatalog.Entry> entries = new ArrayList<MediaAppsAppCatalog.Entry>();
        for (Map.Entry<String, ServiceInfo> candidate : candidates.entrySet()) {
            String packageName = candidate.getKey();
            try {
                Intent launch = packageManager.getLaunchIntentForPackage(packageName);
                ResolveInfo resolution =
                        launch == null ? null : packageManager.resolveActivity(launch, 0);
                ActivityInfo activity = resolution == null ? null : resolution.activityInfo;
                ComponentName launchComponent =
                        activity == null
                                ? (launch == null ? null : launch.getComponent())
                                : new ComponentName(activity.packageName, activity.name);
                if (launchComponent == null || activity != null && !activity.enabled) continue;
                ApplicationInfo application = candidate.getValue().applicationInfo;
                if (!eligibleApplication(application)) continue;
                CharSequence label = packageManager.getApplicationLabel(application);
                if (label == null || label.length() == 0) continue;
                PackageInfo packageInfo = packageManager.getPackageInfo(packageName, 0);
                entries.add(
                        new MediaAppsAppCatalog.Entry(
                                packageName,
                                componentOf(candidate.getValue()),
                                launchComponent.flattenToString(),
                                label.toString(),
                                packageInfo.lastUpdateTime));
            } catch (Throwable failure) {
                AgentDiagnostics.debug(
                        SteeringMediaAppSwitcherAgent.AGENT_ID,
                        "catalog.candidate",
                        "ignored-package-race",
                        "package",
                        packageName,
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        }
        return MediaAppsAppCatalog.create(generation, entries, locale);
    }

    static boolean excludedPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return true;
        for (String prefix : OEM_PACKAGE_PREFIXES) {
            if (packageName.equals(prefix) || packageName.startsWith(prefix + ".")) return true;
        }
        return false;
    }

    private static boolean eligibleService(ServiceInfo service) {
        return service != null
                && service.enabled
                && service.exported
                && !excludedPackage(service.packageName)
                && eligibleApplication(service.applicationInfo);
    }

    private static boolean eligibleApplication(ApplicationInfo application) {
        if (application == null || !application.enabled) return false;
        int systemFlags = ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP;
        return (application.flags & systemFlags) == 0;
    }

    private static String componentOf(ServiceInfo service) {
        return new ComponentName(service.packageName, service.name).flattenToString();
    }
}
