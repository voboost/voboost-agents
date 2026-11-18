package com.qinggan.app.qgime;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Test-only hook dispatch seam for the OEM {@code QingganIME.responseSoftKeyEvent}
 * member (remediation 2026-10-04 R15, mirroring the stage-064
 * {@link SwitchModeForUserKeyHookAdapter} pattern).
 *
 * <p>Production hooks {@code QingganIME.responseSoftKeyEvent(Lcom/qinggan/app/qgime/SoftKey;)V}
 * through LSPlant; the host JVM has no ART, so this adapter plays the
 * NativeBridge role: the test installs the production {@code HookCallback}
 * (obtained from the recording HookEngine fixture, exactly as production
 * receives it) and the slice consults it around the stock branch-limited
 * body.</p>
 *
 * <p>DECLARED TEST ADAPTATION (stubs module, not shipping): the production
 * callback wraps the stock body through its backup (set to the target member
 * by the test bridge, the stand-in for the LSPlant pair); a reentrant call
 * under an in-flight callback routes straight to the stock body, mirroring
 * LSPlant's never-re-hooked backup. The member is void, so no result
 * short-circuit surface exists — the outcome only distinguishes dispatched /
 * failed from stock-body-owned.</p>
 */
public final class ImeResponseSoftKeyHookAdapter {

    /** Result bundle the slice dispatch reads from the callback outcome. */
    public static final class Outcome {
        public boolean dispatched;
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

    private ImeResponseSoftKeyHookAdapter() {}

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
     * Dispatch consulted by the OEM entry (QingganIME.responseSoftKeyEvent):
     * without a registration (or while the original runs on this thread) the
     * stock body owns the call; with one, the production callback receives the
     * LSPlant raw layout {@code [receiver, softKey]} and runs the stock body
     * itself through its backup before the production after-hook.
     */
    public static Outcome interceptDispatch(QingganIME receiver, SoftKey softKey) {
        Outcome outcome = new Outcome();
        if (DISPATCH_IN_FLIGHT.get()) {
            return outcome;
        }
        Member target;
        try {
            target = QingganIME.class.getDeclaredMethod("responseSoftKeyEvent", SoftKey.class);
        } catch (NoSuchMethodException missing) {
            return outcome;
        }
        Registration reg = REGISTRATIONS.get(target);
        if (reg == null) {
            return outcome;
        }
        DISPATCH_IN_FLIGHT.set(Boolean.TRUE);
        try {
            reg.callbackMethod.invoke(
                    reg.callback, new Object[] {new Object[] {receiver, softKey}});
            outcome.dispatched = true;
            return outcome;
        } catch (InvocationTargetException ite) {
            outcome.throwable = ite.getCause() != null ? ite.getCause() : ite;
            outcome.dispatched = true;
            return outcome;
        } catch (ReflectiveOperationException | IllegalArgumentException failure) {
            outcome.throwable = failure;
            outcome.dispatched = true;
            return outcome;
        } finally {
            DISPATCH_IN_FLIGHT.set(Boolean.FALSE);
        }
    }
}
