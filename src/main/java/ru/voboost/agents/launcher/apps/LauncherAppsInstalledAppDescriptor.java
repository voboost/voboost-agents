package ru.voboost.agents.launcher.apps;

import java.util.Objects;

import ru.voboost.agents.*;

/** Immutable package metadata captured by one package-manager scan. */
public final class LauncherAppsInstalledAppDescriptor {
    private final String packageName;
    private final String componentName;
    private final String label;
    private final long lastUpdateTime;

    public LauncherAppsInstalledAppDescriptor(
            String packageName, String componentName, String label, long lastUpdateTime) {
        this.packageName = requireText(packageName, "packageName");
        this.componentName = requireText(componentName, "componentName");
        this.label = requireText(label, "label");
        if (lastUpdateTime < 0) throw new IllegalArgumentException("invalid-last-update-time");
        this.lastUpdateTime = lastUpdateTime;
    }

    public String packageName() {
        return packageName;
    }

    public String componentName() {
        return componentName;
    }

    public String label() {
        return label;
    }

    public long lastUpdateTime() {
        return lastUpdateTime;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof LauncherAppsInstalledAppDescriptor)) return false;
        LauncherAppsInstalledAppDescriptor that = (LauncherAppsInstalledAppDescriptor) other;
        return lastUpdateTime == that.lastUpdateTime
                && packageName.equals(that.packageName)
                && componentName.equals(that.componentName)
                && label.equals(that.label);
    }

    @Override
    public int hashCode() {
        return Objects.hash(packageName, componentName, label, lastUpdateTime);
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isEmpty())
            throw new IllegalArgumentException(field + "-required");
        return value;
    }
}
