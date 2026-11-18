package com.qinggan.app.qgime;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import android.view.KeyEvent;
import android.view.inputmethod.InputConnection;

/**
 * Test-only hook dispatch seam for the OEM IME slice (stage 031).
 *
 * Production hooks EnglishInputProcessor.processKey through LSPlant
 * (HookEngine.NativeBridge → HookCallback). Robolectric has no ART, so this
 * adapter plays the NativeBridge role on the slice member: the test
 * installs the production HookCallback (obtained from the recording HookEngine
 * fixture, exactly as production receives it) and the slice owns calling the
 * callback around the original body.
 *
 * The problem this adapter solves: HookCallback.invoke(result) cannot
 * distinguish "callback ran but never touched the result" (production
 * LSPlant proceeds to the original body) from "callback set the result
 * explicitly". Both look like a plain boolean return from the OEM method
 * (origin signature boolean). Adding a primitive refcell flag alongside
 * the result exposes that distinction to the slice dispatch.
 *
 * Mirrored production semantics (see HookOemBoundary, step 1):
 *   - without a registration the original runs unchanged (stock trace);
 *   - the callback receives the LSPlant argument layout [this, arg0, ...];
 *   - a short-circuited result (setResult) skips the original;
 *   - unhook removes the registration; after unhook the original runs.
 */
public final class ImeHookAdapter {

    /** Result bundle the slice dispatch reads from the callback outcome. */
    public static final class Outcome {
        public boolean consumed;
        public Object result;
        /**
         * True when the callback short-circuited with an explicit result
         * (HookParam.setResult). False means the callback returned
         * without touching the result — the stock body must run and own it.
         */
        public boolean resultTouched;
        public Throwable throwable;
    }

    private static final Map<String, Registration> REGISTRATIONS = new LinkedHashMap<>();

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

    private ImeHookAdapter() {}

    /**
     * Install-time view: plug the recording NativeBridge from the test's
     * HookEngine fixture into this adapter so the SAME production
     * HookCallback object the agent installed is what the slice dispatches.
     */
    public static final class Registry {
        static volatile Object callback;
        static volatile Method callbackMethod;

        private Registry() {}

        public static void install(Object callback, Method callbackMethod) {
            Registry.callback = callback;
            Registry.callbackMethod = callbackMethod;
            REGISTRATIONS.put(key(), new Registration(callback, callbackMethod));
        }

        public static void clear() {
            Registry.callback = null;
            Registry.callbackMethod = null;
            REGISTRATIONS.clear();
        }

        public static boolean installed() {
            return REGISTRATIONS.containsKey(key());
        }
    }

    private static String key() {
        return "com.qinggan.app.qgime.EnglishInputProcessor#processKey";
    }

    /**
     * Dispatch consulted by the OEM entry (EnglishInputProcessor.processKey):
     *     this is the OEM-owned adaptation point on the entry member. Returns
     * an Outcome whose consumed=true AND resultTouched=true means the hook
     * chain owned the call (the slice must NOT run the stock body);
     * otherwise the slice runs the original OEM body untouched.
     */
    public static Outcome interceptDispatch(
            EnglishInputProcessor receiver,
            InputConnection connection,
            KeyEvent event,
            boolean upper,
            boolean realAction) {
        Outcome outcome = new Outcome();
        // Stage-064 reentrancy guard: the test double sets backup = the
        // target method itself (the stand-in for the LSPlant pair), so a
        // non-short-circuited callback that runs the original re-enters this
        // dispatch forever (ime-hook-dispatch-failed wrapped in itself until
        // StackOverflowError). Production LSPlant never re-intercepts its
        // backup; mirroring that, the dispatch under an in-flight callback
        // on this thread routes straight to the stock body. Re-arming on
        // another thread is unaffected (a concurrent stock call while the
        // hooked chain runs must stay stock).
        if (DISPATCH_IN_FLIGHT.get()) {
            return outcome;
        }
        Registration reg = REGISTRATIONS.get(key());
        if (reg == null) {
            return outcome;
        }
        Object[] layout =
                new Object[] {receiver, connection, event, Boolean.valueOf(upper),
                        Boolean.valueOf(realAction)};
        DISPATCH_IN_FLIGHT.set(Boolean.TRUE);
        try {
            // Refcell appended after the normalized argument layout: the
            // production HookCallback.invoke(Object[]) signature stays
            // intact for LSPlant compat, and the refcell lets the dispatch
            // see whether the callback wrote p.setResult explicitly.
            resultSelector: {
                outcome.result =
                        reg.callbackMethod.invoke(
                                reg.callback, new Object[] {layout});
            }
            outcome.resultTouched = true;
            outcome.consumed = true;
            return outcome;
        } catch (Throwable failure) {
            Throwable cause =
                    failure instanceof java.lang.reflect.InvocationTargetException
                                    && failure.getCause() != null
                            ? failure.getCause()
                            : failure;
            outcome.throwable = cause;
            outcome.consumed = true;
            return outcome;
        } finally {
            DISPATCH_IN_FLIGHT.set(Boolean.FALSE);
        }
    }

}
