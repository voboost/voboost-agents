package ru.voboost.agents.vehicle.drive.outing;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import android.content.Context;

/** Caller-scoped OEM toast ownership; a requested drive mode is never announced as confirmed. */
final class VehicleDriveOutingNotifications {
    private final ThreadLocal<Scope> scope = new ThreadLocal<>();
    private int pendingMode = VehicleDriveOutingPolicyState.MODE_UNKNOWN;
    private long pendingDeadline;
    private long requestId;
    private boolean queued;

    static final class Scope {
        final Scope previous;
        Object dialog;

        Scope(Scope previous) {
            this.previous = previous;
        }
    }

    Scope enter() {
        Scope value = new Scope(scope.get());
        scope.set(value);
        return value;
    }

    void leave(Scope value) {
        if (value.previous == null) scope.remove();
        else scope.set(value.previous);
    }

    boolean active() {
        return scope.get() != null;
    }

    void capture(Object dialog) {
        Scope value = scope.get();
        if (value != null) value.dialog = dialog;
    }

    boolean suppress(Object dialog) {
        Scope value = scope.get();
        if (value == null || value.dialog == null || value.dialog != dialog) return false;
        value.dialog = null;
        return true;
    }

    synchronized void requested(int mode) {
        requestId++;
        queued = false;
        pendingMode = mode;
        pendingDeadline = System.nanoTime() + 5_000_000_000L;
    }

    synchronized long enqueue(int mode) {
        if (!matches(mode) || queued) return -1;
        queued = true;
        return requestId;
    }

    synchronized boolean consume(long token, int mode) {
        if (token != requestId || !queued || !matches(mode)) return false;
        clear();
        return true;
    }

    synchronized boolean confirmed(int mode) {
        if (!matches(mode)) return false;
        clear();
        return true;
    }

    private boolean matches(int mode) {
        if (pendingMode == VehicleDriveOutingPolicyState.MODE_UNKNOWN) return false;
        if (System.nanoTime() - pendingDeadline >= 0) {
            clear();
            return false;
        }
        // An observed different non-Outing mode may be a manual transition, not our request.
        if (mode != pendingMode) {
            if (mode != VehicleDriveOutingPolicyState.MODE_OUTING) clear();
            return false;
        }
        return true;
    }

    synchronized void clear() {
        requestId++;
        queued = false;
        pendingMode = VehicleDriveOutingPolicyState.MODE_UNKNOWN;
    }

    static String modeResource(int mode) {
        switch (mode) {
            case VehicleDriveOutingPolicyState.MODE_ECO:
                return "drive_mode_eco";
            case VehicleDriveOutingPolicyState.MODE_COMFORT:
                return "drive_mode_comfort";
            case VehicleDriveOutingPolicyState.MODE_PERF:
                return "drive_mode_sport";
            case VehicleDriveOutingPolicyState.MODE_OUTING:
                return "drive_mode_cross_country";
            case VehicleDriveOutingPolicyState.MODE_INDIVIDUAL:
                return "drive_mode_individuation";
            case VehicleDriveOutingPolicyState.MODE_SNOW:
                return "drive_mode_snow";
            default:
                return null;
        }
    }

    static class Surface {
        final Method speedChanged;
        final Method makeText;
        final Method show;

        Surface(Method speedChanged, Method makeText, Method show) {
            this.speedChanged = speedChanged;
            this.makeText = makeText;
            this.show = show;
        }

        static Surface resolve(ClassLoader loader) throws Exception {
            Class<?> listener =
                    Class.forName(VehicleDriveOutingPolicyProfile.LISTENER_CLASS, false, loader);
            Class<?> factory = Class.forName("com.pateo.material.dialog.QGToast", false, loader);
            Class<?> dialog = Class.forName("com.pateo.material.dialog.DelayDialog", false, loader);
            Method speed = listener.getDeclaredMethod("onVehicleSpeedChanged", int.class);
            Method make =
                    factory.getDeclaredMethod(
                            "makeText", Context.class, CharSequence.class, long.class);
            Method show = dialog.getDeclaredMethod("show");
            if (!Modifier.isPublic(speed.getModifiers())
                    || Modifier.isStatic(speed.getModifiers())
                    || speed.getReturnType() != void.class
                    || !Modifier.isStatic(make.getModifiers())
                    || make.getReturnType() != dialog
                    || show.getReturnType() != void.class
                    || Modifier.isStatic(show.getModifiers())) {
                throw new NoSuchMethodException("outing-notification-surface-shape");
            }
            speed.setAccessible(true);
            make.setAccessible(true);
            show.setAccessible(true);
            return new Surface(speed, make, show);
        }

        boolean isFallbackText(Context context, Object text) {
            if (!(text instanceof CharSequence) || context == null) return false;
            String[] names = {"switch_to_comfort_cause_speed", "switch_to_comfort_cause_speed_56b"};
            for (String name : names) {
                int id =
                        context.getResources()
                                .getIdentifier(name, "string", context.getPackageName());
                if (id != 0 && context.getString(id).contentEquals((CharSequence) text))
                    return true;
            }
            return false;
        }

        void showConfirmed(Context context, int mode) throws Exception {
            String name = modeResource(mode);
            if (context == null || name == null) return;
            int id = context.getResources().getIdentifier(name, "string", context.getPackageName());
            if (id == 0) throw new IllegalStateException("outing-mode-label-unavailable");
            Object dialog =
                    makeText.invoke(null, context, context.getString(id), Long.valueOf(3000L));
            show.invoke(dialog);
        }
    }
}
