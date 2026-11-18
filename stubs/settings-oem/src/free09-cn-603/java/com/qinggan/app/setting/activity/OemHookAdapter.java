package com.qinggan.app.setting.activity;

import java.lang.reflect.Member;

import androidx.fragment.app.Fragment;

import ru.voboost.agents.HookOemBoundary;

/**
 * Adaptation points for the offline OEM hook route (fixture-generated).
 * The retained OEM code runs under LSPlant in production; in Robolectric the
 * slice calls these points at the same method boundaries so a registered
 * production callback (through HookOemBoundary) runs with the production
 * HookCallback semantics. Without a registration every point is a no-op and
 * the stock slice behavior is unchanged.
 */
public final class OemHookAdapter {

    private static final String MAIN_ACTIVITY =
            "com.qinggan.app.setting.activity.MainActivity";

    private OemHookAdapter() {}

    private static HookOemBoundary boundary() {
        return Registry.boundary;
    }

    /** Fixture registry: installed by the test before the activity runs. */
    public static final class Registry {
        static volatile HookOemBoundary boundary;

        private Registry() {}

        public static void install(HookOemBoundary b) {
            boundary = b;
        }
    }

    /** createFragmentByTag adaptation: consumed means the hook chain owns the result. */
    public static CreateFragmentOutcome interceptCreateFragment(Object receiver, String tag) {
        HookOemBoundary b = boundary();
        final CreateFragmentOutcome outcome = new CreateFragmentOutcome();
        if (b == null) {
            return outcome;
        }
        try {
            Member target = mainActivityMethod(receiver, "createFragmentByTag", String.class);
            boolean hooked = b.dispatch(receiver, target, new Object[] {tag},
                    new HookOemBoundary.DispatchOutcome() {
                        public void returned(Object value) {
                            outcome.fragment = (Fragment) value;
                            outcome.consumed = true;
                        }

                        public void exceptionally(Throwable t) {
                            throw new IllegalStateException("oem-hook-dispatch-failed", t);
                        }
                    });
            outcome.consumed = hooked && outcome.consumed;
            return outcome;
        } catch (IllegalStateException failure) {
            throw failure;
        } catch (Throwable unavailable) {
            // No registration/resolution: stock path.
            return outcome;
        }
    }

    /**
     * Interception outcome for lifecycle seams. When consumed the hook chain
     * already ran the original inside its backup invoke, so the slice must
     * skip the stock body (it executes exactly once).
     */
    public static final class CreateFragmentOutcome {
        public boolean consumed;
        public Fragment fragment;
    }

    /** onCreate interception: true means the hook chain consumed the call. */
    public static boolean interceptOnCreate(Object receiver, Object bundle) {
        return interceptVoid(receiver, "onCreate", new Object[] {bundle}, android.os.Bundle.class);
    }

    /** onDestroy interception. */
    public static boolean interceptOnDestroy(Object receiver) {
        return interceptVoid(receiver, "onDestroy", new Object[0]);
    }

    /** updateTheme interception. */
    public static boolean interceptUpdateTheme(Object receiver) {
        return interceptVoid(receiver, "updateTheme", new Object[0]);
    }

    /** onWindowFocusChanged interception. */
    public static boolean interceptOnWindowFocusChanged(Object receiver, boolean hasFocus) {
        return interceptVoid(receiver, "onWindowFocusChanged",
                new Object[] {Boolean.valueOf(hasFocus)}, boolean.class);
    }

    private static boolean interceptVoid(Object receiver, String name,
            Object[] args, Class<?>... params) {
        HookOemBoundary b = boundary();
        if (b == null) {
            return false;
        }
        try {
            Member target = mainActivityMethod(receiver, name, params);
            // Re-entrant calls (the callback's backup invoke re-enters the
            // slice method) must run the stock body, not the hook chain again;
            // the boundary enforces that by reporting the member as
            // unconsumed while a dispatch for it is already in flight.
            boolean hooked = b.dispatch(receiver, target, args,
                    new HookOemBoundary.DispatchOutcome() {
                        public void returned(Object ignored) {}

                        public void exceptionally(Throwable t) {
                            throw new IllegalStateException("oem-hook-dispatch-failed", t);
                        }
                    });
            return hooked;
        } catch (IllegalStateException failure) {
            throw failure;
        } catch (Throwable unavailable) {
            // Stock path: no boundary registration for this member.
            return false;
        }
    }

    private static Member mainActivityMethod(Object receiver, String name,
            Class<?>... params) throws Exception {
        return Class.forName(MAIN_ACTIVITY, false, receiver.getClass().getClassLoader())
                .getDeclaredMethod(name, params);
    }
}
