package ru.voboost.agents.keyboard.ru;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import com.qinggan.app.qgime.InputModeSwitcher;

import ru.voboost.agents.HookCallback;

/**
 * Stage-046 test-owned native entry adapter for the production
 * saveInputMode hook/backup leg on the A09 slice.
 *
 * Production hooks {@code InputModeSwitcher.saveInputMode(int)} through
 * LSPlant (HookEngine.NativeBridge -> HookCallback). The host JVM has no ART,
 * so this adapter plays the native side for the enumerated saveInputMode
 * entry: the test installs the production {@link HookCallback} (obtained
 * from the recording NativeBridge fixture via the production
 * {@code KeyboardRuAgent.installSaveInputModeHook}), and this adapter
 * invokes it with the LSPlant raw instance layout
 * {@code [receiver, requestedMode]} and reports the outcome.
 *
 * <p><b>DECLARED TEST BOUNDARY (stage 046):</b> this is the hook/backup leg
 * only. The real OEM {@code switchModeForUserKey(-2, false)} internal save
 * call is NOT exercised here - the OEM caller is a test-owned stub handing
 * the raw shape straight to this native entry, NOT the full OEM internal
 * caller chain, CORE11/12 or a public positive lifecycle. The slice
 * {@code InputModeSwitcher.saveInputMode} is the declared test adaptation of
 * the origin PRIVATE {@code saveInputMode} (origin field {@code mInputMode};
 * slice field {@code inputMode}; raw DEX evidence in the stage-045 dump,
 * not retained in this repository).
 *
 * <p>Adapter semantics mirrored from the production native contract:
 * <ul>
 *   <li>NO registration for the saveInputMode key: the native entry is not
 *       hooked and the stock member runs unchanged (exact production
 *       behavior of an un-hooked method; recorded as fail-open to stock
 *       in the stage-046 report);</li>
 *   <li>registration present: the production callback is invoked ONCE with
 *       the raw instance layout {@code [receiver, mode]}; the backup method
 *       (the member the bridge reports for "the original") runs inside
 *       production {@code HookCallback.invoke} after
 *       {@code before()}.</li>
 * </ul>
 */
final class KeyboardRuSaveInputModeNativeEntryFixture {

    /** The enumerated native entry this adapter owns. */
    static final String KEY = "saveInputMode";

    private static final Map<String, Registration> REGISTRATIONS = new LinkedHashMap<>();

    /** Observed native-entry dispatch count (recursion/no-hook oracles). */
    static int dispatchCount;

    private KeyboardRuSaveInputModeNativeEntryFixture() {}

    private static final class Registration {
        final HookCallback callback;
        final Method callbackMethod;

        Registration(HookCallback callback, Method callbackMethod) {
            this.callback = callback;
            this.callbackMethod = callbackMethod;
        }
    }

    /** Install-time view: the production callback the agent armed. */
    static void install(HookCallback callback, Method callbackMethod) {
        install(KEY, callback, callbackMethod);
    }

    /**
     * Same, for an explicit entry key. Stage-047 wrong-member control: the
     * production callback may be registered against a DIFFERENT entry key
     * than "saveInputMode"; the save native entry must not use it. The
     * stage-046 single-key semantics are unchanged (the default overload
     * still targets {@link #KEY}).
     */
    static void install(String key, HookCallback callback, Method callbackMethod) {
        REGISTRATIONS.put(key, new Registration(callback, callbackMethod));
    }

    static boolean installed() {
        return REGISTRATIONS.containsKey(KEY);
    }

    static void clear() {
        REGISTRATIONS.clear();
        dispatchCount = 0;
    }

    /** Outcome of one native entry dispatch handed back to the test. */
    static final class LegOutcome {
        boolean stock;
        boolean threw;
        Throwable failure;

        boolean threwFailure() {
            return threw;
        }
    }

    /**
     * Backup probe: test-owned {@code (I)V} member with the exact origin
     * signature that counts calls, records each observed receiver and mode,
     * and applies the mode to the current stub switcher through the slice
     * super class. This is a declared test boundary, NOT the OEM original
     * body (stage-045 raw DEX for the full body: mPrevious/mInputMode
     * field writes only).
     */
    public static final class ProbeSwitcher extends InputModeSwitcher {
        int calls;
        Object lastReceiver;
        Object lastMode;

        @Override
        public void saveInputMode(int mode) {
            calls++;
            lastReceiver = this;
            lastMode = mode;
            super.saveInputMode(mode);
        }
    }

    /**
     * The native entry LSPlant replaces the member with: invoke the armed
     * production callback with the raw instance layout, or run the stock
     * member when this entry is not hooked.
     */
    static LegOutcome nativeEntry(InputModeSwitcher receiver, int mode) {
        LegOutcome outcome = new LegOutcome();
        Registration reg = REGISTRATIONS.get(KEY);
        if (reg == null) {
            outcome.stock = true;
            receiver.saveInputMode(mode);
            return outcome;
        }
        dispatchCount++;
        Object[] raw = new Object[] {receiver, Integer.valueOf(mode)};
        try {
            reg.callbackMethod.invoke(reg.callback, new Object[] {raw});
        } catch (InvocationTargetException ite) {
            outcome.threw = true;
            outcome.failure = ite.getCause() != null ? ite.getCause() : ite;
        } catch (Throwable failure) {
            outcome.threw = true;
            outcome.failure = failure;
        }
        return outcome;
    }
}
