package ru.voboost.agents.launcher.window;

/** Per-application policy; never a device-wide Configuration. */
public final class LauncherWindowPolicy {
    public static final int LANDSCAPE = 2;

    private LauncherWindowPolicy() {}

    public static boolean eligible(int uid, int applicationFlags, boolean inputMethod) {
        // Android FIRST_APPLICATION_UID and FLAG_SYSTEM / FLAG_UPDATED_SYSTEM_APP.
        return uid % 100000 >= 10000
                && uid % 100000 < 90000
                && (applicationFlags & (1 | 128)) == 0
                && !inputMethod;
    }

    /** Original apps are opt-in; privileged surfaces and keyboards never enter this path. */
    public static boolean originalEligible(int uid, String packageName, boolean inputMethod) {
        return originalEligible(uid, packageName, packageName, inputMethod);
    }

    public static boolean originalEligible(
            int uid, String packageName, String processName, boolean inputMethod) {
        int appId = uid % 100000;
        return appId >= 1000
                && appId < 90000
                && !inputMethod
                && packageName != null
                && processName != null
                && !"android".equals(packageName)
                && !"android".equals(processName)
                && !"system".equals(processName)
                && !"system_server".equals(processName)
                && !processName.startsWith("com.android.systemui")
                && !"com.android.systemui".equals(packageName)
                && !"com.android.settings".equals(packageName)
                && !"com.qinggan.app.setting".equals(packageName)
                && !"com.qinggan.setting".equals(packageName)
                && !"com.qinggan.app.launcher".equals(packageName);
    }

    /** Bounds come from the native display policy, including OEM dock occlusion. */
    public static final class Bounds {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public Bounds(int left, int top, int right, int bottom) {
            if (right <= left || bottom <= top) {
                throw new IllegalArgumentException("launcher-window-empty-bounds");
            }
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public boolean contains(Bounds other) {
            return other != null
                    && left <= other.left
                    && top <= other.top
                    && right >= other.right
                    && bottom >= other.bottom;
        }

        @Override
        public boolean equals(Object value) {
            if (!(value instanceof Bounds)) return false;
            Bounds other = (Bounds) value;
            return left == other.left
                    && top == other.top
                    && right == other.right
                    && bottom == other.bottom;
        }

        @Override
        public int hashCode() {
            return (((left * 31) + top) * 31 + right) * 31 + bottom;
        }
    }

    public static Bounds displayArea(
            Bounds display,
            java.util.List<Bounds> docks,
            java.util.List<Bounds> statuses,
            ru.voboost.agents.launcher.apps.LauncherAppsConfig.DisplayMode mode) {
        if (display == null || mode == null)
            throw new IllegalArgumentException("launcher-window-mode-required");
        if (mode == ru.voboost.agents.launcher.apps.LauncherAppsConfig.DisplayMode.FULLSCREEN)
            return display;
        return mode == ru.voboost.agents.launcher.apps.LauncherAppsConfig.DisplayMode.LEFT_INSET
                ? workArea(display, docks, java.util.Collections.<Bounds>emptyList(), false)
                : workArea(display, docks, statuses);
    }

    /** Native bar rectangles only; order and overlap must not subtract an inset twice. */
    public static Bounds workArea(
            Bounds display, java.util.List<Bounds> docks, java.util.List<Bounds> statuses) {
        return workArea(display, docks, statuses, true);
    }

    private static Bounds workArea(
            Bounds display,
            java.util.List<Bounds> docks,
            java.util.List<Bounds> statuses,
            boolean requireStatus) {
        if (display == null || docks == null || statuses == null) {
            throw new IllegalArgumentException("launcher-window-bars-required");
        }
        int left = display.left;
        int top = display.top;
        boolean dockFound = false;
        for (Bounds dock : docks) {
            if (!display.contains(dock))
                throw new IllegalArgumentException("launcher-window-bar-outside-display");
            if (dock.left == display.left
                    && dock.top == display.top
                    && dock.bottom == display.bottom
                    && dock.right < display.right) {
                left = Math.max(left, dock.right);
                dockFound = true;
            }
        }
        boolean statusFound = false;
        for (Bounds status : statuses) {
            if (!display.contains(status))
                throw new IllegalArgumentException("launcher-window-bar-outside-display");
            if (status.top == display.top
                    && status.right == display.right
                    && status.left <= left
                    && status.bottom < display.bottom) {
                top = Math.max(top, status.bottom);
                statusFound = true;
            }
        }
        if (!dockFound || (requireStatus && !statusFound)) {
            throw new IllegalArgumentException("launcher-window-work-area-unavailable");
        }
        return new Bounds(left, top, display.right, display.bottom);
    }
}
