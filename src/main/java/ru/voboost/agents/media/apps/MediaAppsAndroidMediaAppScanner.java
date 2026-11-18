package ru.voboost.agents.media.apps;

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

import ru.voboost.agents.*;

/** Package-manager scanner for launchable MediaBrowserService applications. */
public final class MediaAppsAndroidMediaAppScanner {
    public static final String MEDIA_BROWSER_SERVICE = "android.media.browse.MediaBrowserService";

    private static final String[] OEM_PACKAGE_PREFIXES = {
        "com.qinggan.",
        "com.pateo.",
        "com.reachauto.",
        "com.tencent.wecarflow",
        "com.kaolafm.",
        "com.ex.dabplayer.pad",
        "com.android.bluetooth"
    };

    private final PackageManager packageManager;
    private final String agentId;

    public MediaAppsAndroidMediaAppScanner(PackageManager packageManager) {
        this(packageManager, MediaAppsAgent.AGENT_ID);
    }

    MediaAppsAndroidMediaAppScanner(PackageManager packageManager, String agentId) {
        if (packageManager == null) throw new IllegalArgumentException("package-manager-required");
        if (agentId == null || agentId.trim().isEmpty()) {
            throw new IllegalArgumentException("agent-id-required");
        }
        this.packageManager = packageManager;
        this.agentId = agentId;
    }

    public MediaAppsAppCatalog scan(long generation, Locale locale) {
        Intent query = new Intent(MEDIA_BROWSER_SERVICE);
        List<ResolveInfo> resolved = packageManager.queryIntentServices(query, 0);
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
                ResolveInfo launchResolution =
                        launch == null ? null : packageManager.resolveActivity(launch, 0);
                ActivityInfo activity =
                        launchResolution == null ? null : launchResolution.activityInfo;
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
            } catch (Throwable ignored) {
                // Package lifecycle may race this scan; the next generation retries it.
                AgentDiagnostics.debug(
                        agentId,
                        "catalog.candidate",
                        "ignored-package-race",
                        "package",
                        packageName,
                        "exception",
                        AgentDiagnostics.failureClass(ignored));
            }
        }
        return MediaAppsAppCatalog.create(generation, entries, locale);
    }

    static boolean excludedPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return true;
        for (String prefix : OEM_PACKAGE_PREFIXES) {
            if (packageName.equals(prefix) || packageName.startsWith(prefix)) return true;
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
