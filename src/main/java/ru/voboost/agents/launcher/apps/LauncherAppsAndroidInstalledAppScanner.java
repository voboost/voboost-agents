package ru.voboost.agents.launcher.apps;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Process;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentDiagnostics;

/** Off-main-thread Android package discovery for launcher activities. */
public final class LauncherAppsAndroidInstalledAppScanner {
    private static final String AGENT_ID = "launcher-apps";

    private final PackageManager packageManager;
    private final String launcherPackage;

    public LauncherAppsAndroidInstalledAppScanner(
            PackageManager packageManager, String launcherPackage) {
        if (packageManager == null) throw new IllegalArgumentException("package-manager-required");
        if (launcherPackage == null || launcherPackage.isEmpty()) {
            throw new IllegalArgumentException("launcher-package-required");
        }
        this.packageManager = packageManager;
        this.launcherPackage = launcherPackage;
    }

    public LauncherAppsInstalledAppCatalog scan(
            long generation, Set<String> observedBuiltInPackages, Locale locale) {
        AgentDiagnostics.debug(
                AGENT_ID,
                "catalog.scan",
                "started",
                "generation",
                generation,
                "built_in_packages",
                observedBuiltInPackages == null ? 0 : observedBuiltInPackages.size());
        Set<String> builtIn =
                observedBuiltInPackages == null
                        ? new HashSet<String>()
                        : new HashSet<String>(observedBuiltInPackages);
        Intent query = new Intent(Intent.ACTION_MAIN);
        query.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = packageManager.queryIntentActivities(query, 0);
        Map<String, ApplicationInfo> candidates = new HashMap<>();
        if (resolved != null) {
            for (ResolveInfo item : resolved) {
                if (item == null || item.activityInfo == null) {
                    AgentDiagnostics.debug(
                            AGENT_ID, "catalog.candidate", "skipped-missing-activity");
                    continue;
                }
                ApplicationInfo application = item.activityInfo.applicationInfo;
                if (application == null || !application.enabled || !item.activityInfo.enabled) {
                    AgentDiagnostics.debug(
                            AGENT_ID, "catalog.candidate", "skipped-disabled-activity");
                    continue;
                }
                boolean applicationUid = Process.isApplicationUid(application.uid);
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "catalog.candidate",
                        "identity-observed",
                        "package_name",
                        item.activityInfo.packageName,
                        "uid",
                        application.uid,
                        "flags",
                        application.flags,
                        "application_uid",
                        applicationUid);
                if (!applicationUid) {
                    AgentDiagnostics.debug(
                            AGENT_ID,
                            "catalog.candidate",
                            "skipped-non-application-uid",
                            "package_name",
                            item.activityInfo.packageName,
                            "uid",
                            application.uid,
                            "flags",
                            application.flags);
                    continue;
                }
                if ((application.flags
                                & (ApplicationInfo.FLAG_SYSTEM
                                        | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))
                        != 0) {
                    AgentDiagnostics.debug(
                            AGENT_ID,
                            "catalog.candidate",
                            "skipped-system-application",
                            "package_name",
                            item.activityInfo.packageName,
                            "uid",
                            application.uid,
                            "flags",
                            application.flags);
                    continue;
                }
                String packageName = item.activityInfo.packageName;
                if (packageName == null
                        || packageName.equals(launcherPackage)
                        || builtIn.contains(packageName)) {
                    AgentDiagnostics.debug(
                            AGENT_ID,
                            "catalog.candidate",
                            "skipped-excluded",
                            "package_name",
                            packageName);
                    continue;
                }
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "catalog.candidate",
                        "qualified",
                        "package_name",
                        packageName,
                        "uid",
                        application.uid,
                        "flags",
                        application.flags);
                candidates.put(packageName, application);
            }
        }

        List<LauncherAppsInstalledAppDescriptor> descriptors = new ArrayList<>();
        for (Map.Entry<String, ApplicationInfo> candidate : candidates.entrySet()) {
            String packageName = candidate.getKey();
            try {
                Intent launch = packageManager.getLaunchIntentForPackage(packageName);
                ComponentName component = launch == null ? null : launch.getComponent();
                if (component == null) {
                    AgentDiagnostics.debug(
                            AGENT_ID,
                            "catalog.candidate",
                            "skipped-no-launch-component",
                            "package_name",
                            packageName);
                    continue;
                }
                PackageInfo info = packageManager.getPackageInfo(packageName, 0);
                CharSequence label = packageManager.getApplicationLabel(candidate.getValue());
                if (label == null || label.length() == 0) {
                    AgentDiagnostics.debug(
                            AGENT_ID,
                            "catalog.candidate",
                            "skipped-empty-label",
                            "package_name",
                            packageName);
                    continue;
                }
                descriptors.add(
                        new LauncherAppsInstalledAppDescriptor(
                                packageName,
                                component.flattenToString(),
                                label.toString(),
                                info.lastUpdateTime));
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "catalog.candidate",
                        "skipped-scan-failure",
                        "package_name",
                        packageName,
                        "error_type",
                        AgentDiagnostics.failureClass(failure),
                        "error_message",
                        AgentDiagnostics.failureMessage(failure));
            }
        }
        LauncherAppsInstalledAppCatalog catalog =
                LauncherAppsInstalledAppCatalog.create(generation, descriptors, locale);
        AgentDiagnostics.info(
                AGENT_ID,
                "catalog.scan",
                "complete",
                "generation",
                generation,
                "candidates",
                candidates.size(),
                "applications",
                catalog.ordered().size());
        return catalog;
    }
}
