package com.qinggan.app.qgime;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import android.content.Context;

/**
 * Test-only hook dispatch seam for the OEM SkbPool slice (stage 069, T2).
 *
 * Mirrors {@link ImeHookAdapter}: the production agent hooks
 * SkbPool.getSoftKeyboard through LSPlant on the device; this adapter plays
 * that role on the host so the production callback drives the REAL slice
 * member. Without a registration the original stock body runs unchanged.
 *
 * The same reentrancy guard semantics apply: a backup call from inside the
 * callback on this thread routes straight to the stock body (production
 * LSPlant never re-intercepts its backup).
 */
public final class SoftKeyPoolHookAdapter {

    /** Result bundle the slice dispatch reads from the callback outcome. */
    public static final class Outcome {
        public boolean consumed;
        public Object result;
        public boolean resultTouched;
        public Throwable throwable;
    }

    private static final Map<String, Registration> REGISTRATIONS =
            new LinkedHashMap<>();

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

    private SoftKeyPoolHookAdapter() {}

    /** Install-time view mirroring {@link ImeHookAdapter.Registry}. */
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
        return "com.qinggan.app.qgime.SkbPool#getSoftKeyboard";
    }

    /**
     * Dispatch consulted by the OEM entry (SkbPool.getSoftKeyboard): the
     * callback receives the LSPlant argument layout
     * [this, cacheId, skbXmlId, width, height, context]; an explicitly set
     * result owns the call, otherwise the stock body runs.
     */
    public static Outcome interceptDispatch(SkbPool receiver, int cacheId,
            int skbXmlId, int width, int height, Context context) {
        Outcome outcome = new Outcome();
        if (DISPATCH_IN_FLIGHT.get()) {
            return outcome;
        }
        Registration reg = REGISTRATIONS.get(key());
        if (reg == null) {
            return outcome;
        }
        Object[] layout = new Object[] {receiver, Integer.valueOf(cacheId),
                Integer.valueOf(skbXmlId), Integer.valueOf(width),
                Integer.valueOf(height), context};
        DISPATCH_IN_FLIGHT.set(Boolean.TRUE);
        try {
            outcome.result = Registry.callbackMethod.invoke(
                    Registry.callback, new Object[] {layout});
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
