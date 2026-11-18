package ru.voboost.agents.launcher.apps;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;

import ru.voboost.agents.*;

/** Resolves only the catalog's exact current package component. */
public final class LauncherAppsAndroidLaunchIntentResolver
        implements LauncherAppsClickHandler.LaunchIntentResolver {
    private final PackageManager packageManager;

    public LauncherAppsAndroidLaunchIntentResolver(PackageManager packageManager) {
        if (packageManager == null) throw new IllegalArgumentException("package-manager-required");
        this.packageManager = packageManager;
    }

    @Override
    public Object resolve(LauncherAppsInstalledAppDescriptor descriptor) {
        Intent resolved = packageManager.getLaunchIntentForPackage(descriptor.packageName());
        ComponentName component = resolved == null ? null : resolved.getComponent();
        if (component == null || !descriptor.componentName().equals(component.flattenToString())) {
            return null;
        }
        Intent safe = new Intent(resolved);
        safe.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return safe;
    }
}
