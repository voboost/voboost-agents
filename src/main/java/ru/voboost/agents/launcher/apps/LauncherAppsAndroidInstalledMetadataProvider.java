package ru.voboost.agents.launcher.apps;

import android.content.pm.PackageManager;

import ru.voboost.agents.*;

/** Resolves current package icon at bind time; the immutable label stays in the catalog. */
public final class LauncherAppsAndroidInstalledMetadataProvider
        implements LauncherAppsItemBinder.MetadataProvider {
    private final PackageManager packageManager;

    public LauncherAppsAndroidInstalledMetadataProvider(PackageManager packageManager) {
        if (packageManager == null) throw new IllegalArgumentException("package-manager-required");
        this.packageManager = packageManager;
    }

    @Override
    public Object icon(LauncherAppsInstalledAppDescriptor descriptor) throws Throwable {
        android.content.pm.ActivityInfo activity =
                packageManager.getActivityInfo(
                        android.content.ComponentName.unflattenFromString(
                                descriptor.componentName()),
                        0);
        int resource = activity.getIconResource();
        return loadResourceIcon(
                packageManager, descriptor.packageName(), activity.applicationInfo, resource);
    }

    static android.graphics.drawable.Drawable loadResourceIcon(
            PackageManager packageManager,
            String packageName,
            android.content.pm.ApplicationInfo application,
            int resource)
            throws PackageManager.NameNotFoundException {
        if (resource == 0) return packageManager.getApplicationIcon(packageName);
        android.graphics.drawable.Drawable icon =
                packageManager.getDrawable(packageName, resource, application);
        if (icon == null) return null;
        icon =
                LauncherAppsColorResolution.select(
                        packageManager.getResourcesForApplication(application), resource, icon);
        return packageManager.getUserBadgedIcon(icon, android.os.Process.myUserHandle());
    }
}
