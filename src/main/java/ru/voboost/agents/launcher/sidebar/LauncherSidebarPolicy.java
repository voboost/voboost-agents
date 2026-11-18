package ru.voboost.agents.launcher.sidebar;

/** Eligibility only. OEM owns queued requests, activity checks and movement replay. */
public final class LauncherSidebarPolicy {
    private LauncherSidebarPolicy() {}

    public static boolean forceShow(boolean admitted, Integer liftState) {
        return admitted && liftState != null && liftState == 2;
    }

    public static boolean suppressDismiss(
            boolean eligible, boolean mainMoving, boolean secondMoving) {
        return eligible && !mainMoving && !secondMoving;
    }

    public static String packageOf(String component) {
        if (component == null) return null;
        int slash = component.indexOf('/');
        return slash > 0 && slash < component.length() - 1 ? component.substring(0, slash) : null;
    }
}
