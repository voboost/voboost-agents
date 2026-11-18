package ru.voboost.ui.qinggan;

import java.lang.reflect.Field;
import java.util.Map;

/**
 * Resolves the live Settings Activity for the confirm dialog (remediation
 * 2026-10-04 R2). The executor flow runs in the OEM Setting process, but on
 * the event-bus thread with only an Application context — an application
 * window without an Activity token is rejected by the window manager, so the
 * dialog must attach to a live Activity.
 *
 * <p>The platform-owned surface is {@code ActivityThread.mActivities}: the
 * process's own {@link android.app.ActivityThread} record map. The resolver
 * prefers a visible (not paused, not stopped) record, falls back to any
 * non-finishing Activity of this process, and returns null when the surface
 * is unavailable — the caller fails closed to its retryable outcome instead
 * of showing a window that cannot attach.</p>
 *
 * <p>{@code ActivityClientRecord} is a hidden framework class whose
 * {@code activity}/{@code paused}/{@code stopped} fields are package-private
 * (verified on API28 and API30: a public {@code getField("activity")} throws
 * NoSuchFieldException, and the declared field reads only through
 * {@code setAccessible}). Every read therefore walks declared fields up the
 * class hierarchy with accessible override; a missing field degrades to
 * "unknown", never to a wrong answer.</p>
 */
final class CurrentActivity {

    private CurrentActivity() {}

    /** The live Activity to own the dialog, or null when none is resolvable. */
    static android.app.Activity resolve() {
        try {
            Class<?> threadClass = Class.forName("android.app.ActivityThread");
            Object thread = threadClass.getMethod("currentActivityThread").invoke(null);
            if (thread == null) return null;
            Field activitiesField = declaredField(threadClass, "mActivities");
            if (activitiesField == null) return null;
            activitiesField.setAccessible(true);
            Object activities = activitiesField.get(thread);
            if (!(activities instanceof Map)) return null;
            android.app.Activity visible = null;
            android.app.Activity anyLive = null;
            for (Object record : ((Map<?, ?>) activities).values()) {
                android.app.Activity activity = recordActivity(record);
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                    continue;
                }
                if (anyLive == null) {
                    anyLive = activity;
                }
                if (visible == null && !isBackground(record)) {
                    visible = activity;
                }
            }
            return visible != null ? visible : anyLive;
        } catch (Throwable unavailable) {
            // The reflection surface is a platform implementation detail;
            // failing closed keeps the flow's retryable outcome.
            return null;
        }
    }

    /**
     * ActivityClientRecord.activity — package-private on the supported APIs,
     * so the declared field is resolved up the hierarchy with accessible
     * override (remediation review round 2: public getField misses it).
     */
    private static android.app.Activity recordActivity(Object record) {
        if (record == null) return null;
        Field field = declaredField(record.getClass(), "activity");
        if (field == null) return null;
        try {
            field.setAccessible(true);
            Object activity = field.get(record);
            return activity instanceof android.app.Activity
                    ? (android.app.Activity) activity
                    : null;
        } catch (Throwable unavailable) {
            return null;
        }
    }

    /** True when the record reports both the paused and the stopped state. */
    private static boolean isBackground(Object record) {
        Boolean paused = booleanField(record, "paused");
        Boolean stopped = booleanField(record, "stopped");
        if (paused != null && paused.booleanValue()) return true;
        return stopped != null && stopped.booleanValue();
    }

    private static Boolean booleanField(Object record, String name) {
        Field field = declaredField(record.getClass(), name);
        if (field == null) return null;
        try {
            field.setAccessible(true);
            return (Boolean) field.get(record);
        } catch (Throwable unavailable) {
            return null;
        }
    }

    /**
     * The named declared field on the type or its superclasses; the record
     * class is framework-owned, so every miss (renamed/moved field on a
     * future API) degrades to null instead of a wrong read.
     */
    private static Field declaredField(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                // Keep walking; a missing field is "unknown", not an error.
            }
        }
        return null;
    }
}
