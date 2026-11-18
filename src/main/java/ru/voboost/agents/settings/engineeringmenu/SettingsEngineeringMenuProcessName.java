package ru.voboost.agents.settings.engineeringmenu;

/**
 * Authoritative current-process name (review-tail B1), shared by the
 * concrete agents that previously hard-wired one platform entry point.
 *
 * <p>Order: the guarded optional platform path
 * ({@code android.os.Process.myProcessName()}, hidden until API 33, invoked
 * via reflection so an older OEM framework cannot fail class resolution),
 * then the API 28 contract path
 * {@code android.app.Application.getProcessName()} with the result verified,
 * then {@code /proc/self/cmdline}. An empty or failed intermediate step
 * falls through; a name that is absent on every leg is NOT a PID guess —
 * the caller receives {@code null} and must fail closed as unsupported.
 */
final class SettingsEngineeringMenuProcessName {
    private SettingsEngineeringMenuProcessName() {}

    /** @return the trimmed authoritative process name, or null when absent. */
    public static String current() {
        String name = guardedPlatformName();
        if (name == null || name.isEmpty()) name = applicationName();
        if (name == null || name.isEmpty()) name = cmdlineName();
        if (name == null) return null;
        String trimmed = name.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * The guarded optional platform path: {@code Process.myProcessName()}
     * exists only from API 33 and must never fail resolution on API 28/30
     * hosts, so the call stays reflective.
     */
    static String guardedPlatformName() {
        try {
            Object name =
                    Class.forName("android.os.Process").getMethod("myProcessName").invoke(null);
            return name instanceof String ? (String) name : null;
        } catch (Throwable unavailable) {
            return null;
        }
    }

    /** The API 28 contract path with the result verified (AgentEntry order). */
    static String applicationName() {
        try {
            android.app.Application app =
                    (android.app.Application)
                            Class.forName("android.app.ActivityThread")
                                    .getMethod("currentApplication")
                                    .invoke(null);
            return app == null ? null : app.getProcessName();
        } catch (Throwable unavailable) {
            return null;
        }
    }

    static String cmdlineName() {
        java.io.BufferedReader reader = null;
        try {
            reader = new java.io.BufferedReader(new java.io.FileReader("/proc/self/cmdline"));
            String line = reader.readLine();
            return line == null ? null : line.split("\0")[0].trim();
        } catch (Throwable unavailable) {
            return null;
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Throwable ignored) {
                    // best effort close of a read-only handle
                }
            }
        }
    }
}
