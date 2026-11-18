package com.qinggan.app.qgime;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Test-only hook dispatch seam for the OEM save-input-mode native boundary
 * (stage 048, mirroring the stage-031 {@link ImeHookAdapter} pattern for the
 * processKey member).
 *
 * Production hooks the private-ish origin save member
 * {@code InputModeSwitcher.saveInputMode(I)V} through LSPlant
 * (HookEngine.NativeBridge -> HookCallback). The host JVM has no ART, so this
 * adapter plays the NativeBridge role for the slice save member ONLY when the
 * {@code switchModeForUserKey} instance entry performs its internal save.
 *
 * <p>DECLARED TEST ADAPTATION (stubs module, not shipping): registrations are
 * keyed by the EXACT {@link java.lang.reflect.Member} object. The save
 * boundary consults ONLY the exact {@code InputModeSwitcher.saveInputMode(I)V}
 * member; a registration made against any other Member is IGNORED (the stock
 * save runs). Ownership/cleanup: this registry belongs to the stage-048
 * switchModeForUserKey chain suite and is cleared by that suite only; the
 * stage-046 saveInputModeHookBackupLeg suite keeps its own separate test-side
 * registry (no mutable statics shared across suites).
 */
public final class InputModeSaveHookAdapter {

    private static final Map<Member, Registration> REGISTRATIONS = new LinkedHashMap<>();

    /** Observed native-entry dispatch count (no-hook/wrong-member oracles). */
    public static int dispatchCount;

    private static final class Registration {
        final Object callback;
        final Method callbackMethod;

        Registration(Object callback, Method callbackMethod) {
            this.callback = callback;
            this.callbackMethod = callbackMethod;
        }
    }

    private InputModeSaveHookAdapter() {}

    /** Install the armed production callback for the exact target member. */
    public static void install(Member target, Object callback, Method callbackMethod) {
        REGISTRATIONS.put(target, new Registration(callback, callbackMethod));
    }

    /** Unhook every registration and reset the dispatch counter. */
    public static void clear() {
        REGISTRATIONS.clear();
        dispatchCount = 0;
    }

    /** True while at least one registration is armed (mirrors ImeHookAdapter). */
    public static boolean installed() {
        return !REGISTRATIONS.isEmpty();
    }

    /**
     * Test-only dispatch of the internal save entry the OEM
     * {@code switchModeForUserKey} body uses, for OEM-internal save
     * requests the branch-limited entry does not carry (stage-069 EN chain).
     */
    public static void saveThroughBoundaryForTest(InputModeSwitcher receiver, int mode) {
        saveThroughBoundary(receiver, mode);
    }

    /**
     * Native-save native entry the {@code switchModeForUserKey} body
     * dispatches its internal save through: with an EXACT registration on
     * {@code InputModeSwitcher.saveInputMode(I)V} the armed production
     * callback object/method supplied by the test is invoked with the LSPlant
     * raw instance layout {@code [receiver, requestedMode]}; without it (or
     * with a wrong-member registration only) the stock
     * {@code saveInputMode(requested)} runs untouched.
     */
    static void saveThroughBoundary(InputModeSwitcher receiver, int mode) {
        Member saveMember;
        try {
            saveMember = InputModeSwitcher.class
                    .getDeclaredMethod("saveInputMode", int.class);
        } catch (NoSuchMethodException missing) {
            throw new IllegalStateException("slice-save-member-missing", missing);
        }
        Registration reg = REGISTRATIONS.get(saveMember);
        if (reg == null) {
            // Stock leg: virtual dispatch so a probe receiver still observes
            // the save; a probe override calls super directly, never re-entering
            // this adapter (no recursion).
            receiver.saveInputMode(mode);
            return;
        }
        dispatchCount++;
        Object[] raw = new Object[] {receiver, Integer.valueOf(mode)};
        try {
            reg.callbackMethod.invoke(reg.callback, new Object[] {raw});
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
            throw new IllegalStateException("save-hook-callback-failed", cause);
        } catch (ReflectiveOperationException | IllegalArgumentException failure) {
            throw new IllegalStateException("save-hook-callback-failed", failure);
        }
    }
}
