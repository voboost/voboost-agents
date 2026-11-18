package com.qinggan.app.qgime;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Test-only hook dispatch seam for the OEM user-key mode-switch member
 * (stage 064, mirroring the stage-031 {@link ImeHookAdapter} pattern for the
 * processKey member).
 *
 * Production hooks the origin member
 * {@code InputModeSwitcher.switchModeForUserKey(IZ)I} through LSPlant
 * (HookEngine.NativeBridge -> HookCallback). The host JVM has no ART, so this
 * adapter plays the NativeBridge role for the slice switch member: the
 * positive public-lifecycle test installs the production callback (obtained
 * from the recording HookEngine fixture, exactly as production receives it)
 * and the slice owns calling the callback around the original body.
 *
 * <p>DECLARED TEST ADAPTATION (stubs module, not shipping): the dispatch
 * sits AFTER the branch-limited guards (only the legitimate {@code -2}
 * branch reaches the production callback), because the save-chain suite
 * (stage 048) already fixes the no-wrong-branch-dispatch oracle for the
 * guarded entries. Reentrancy: a callback that runs the original (the test
 * double sets backup = the target) must not re-enter the dispatch — the
 * thread-local guard mirrors the LSPlant backup that is never re-hooked.
 */
public final class SwitchModeForUserKeyHookAdapter {

    /** Result bundle the slice dispatch reads from the callback outcome. */
    public static final class Outcome {
        public boolean consumed;
        public Object result;
        public boolean resultTouched;
        public Throwable throwable;
    }

    private static final Map<Member, Registration> REGISTRATIONS = new LinkedHashMap<>();

    /** True while a hooked callback runs on this thread (reentrancy guard). */
    private static final ThreadLocal<Boolean> DISPATCH_IN_FLIGHT =
            new ThreadLocal<Boolean>() {
                @Override
                protected Boolean initialValue() {
                    return Boolean.FALSE;
                }
            };

    private static final class Registration {
        final Object callback;
        final Method callbackMethod;

        Registration(Object callback, Method callbackMethod) {
            this.callback = callback;
            this.callbackMethod = callbackMethod;
        }
    }

    private SwitchModeForUserKeyHookAdapter() {}

    /** Install the armed production callback for the exact target member. */
    public static void install(Member target, Object callback, Method callbackMethod) {
        REGISTRATIONS.put(target, new Registration(callback, callbackMethod));
    }

    /** Unhook every registration. */
    public static void clear() {
        REGISTRATIONS.clear();
    }

    public static boolean installed() {
        return !REGISTRATIONS.isEmpty();
    }

    /**
     * Dispatch the {@code -2} user-key branch consults: without a
     * registration (or while the original runs on this thread) the stock
     * body owns the call; with one, the production callback receives the
     * LSPlant raw layout {@code [receiver, userKey, longPress]} and a
     * short-circuited result skips the stock body.
     */
    static Outcome interceptDispatch(
            InputModeSwitcher receiver, int userKey, boolean longPress) {
        Outcome outcome = new Outcome();
        if (DISPATCH_IN_FLIGHT.get()) {
            return outcome;
        }
        Member target;
        try {
            target = InputModeSwitcher.class
                    .getDeclaredMethod("switchModeForUserKey", int.class, boolean.class);
        } catch (NoSuchMethodException missing) {
            return outcome;
        }
        Registration reg = REGISTRATIONS.get(target);
        if (reg == null) {
            return outcome;
        }
        Object[] raw =
                new Object[] {receiver, Integer.valueOf(userKey), Boolean.valueOf(longPress)};
        DISPATCH_IN_FLIGHT.set(Boolean.TRUE);
        try {
            outcome.result = reg.callbackMethod.invoke(reg.callback, new Object[] {raw});
            outcome.resultTouched = true;
            outcome.consumed = true;
            return outcome;
        } catch (InvocationTargetException ite) {
            outcome.throwable = ite.getCause() != null ? ite.getCause() : ite;
            outcome.consumed = true;
            return outcome;
        } catch (ReflectiveOperationException | IllegalArgumentException failure) {
            outcome.throwable = failure;
            outcome.consumed = true;
            return outcome;
        } finally {
            DISPATCH_IN_FLIGHT.set(Boolean.FALSE);
        }
    }
}
