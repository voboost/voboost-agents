package ru.voboost.agents;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Test-only hook routing for OEM slices in Robolectric (DEV-PLAN step 1).
 *
 * The production runtime hooks OEM methods through LSPlant
 * (HookEngine.NativeBridge). Robolectric has no ART, so this boundary plays
 * the NativeBridge role on the DECLARED entrypoints of the OEM slice: it
 * records the exact resolved Member with its production
 * {@link HookCallback} and callback Method, and the OEM slice animates the
 * dispatch by calling the registered callback around the original body at
 * the adaptation points declared in the fixture manifest.
 *
 * Contract mirrored from production HookCallback semantics:
 *   - without registration the original runs unchanged (stock trace);
 *   - the production callback runs before/original/after with short-circuit
 *     and exception semantics — the boundary never computes agent results;
 *   - calling the backup (original) does not re-enter the adapter;
 *   - unhook removes the exact registration; foreign hooks are preserved.
 *
 * The boundary covers ANY Member the test registers, but the OEM slice has
 * exactly the adaptation points listed here: createFragmentByTag(String).
 * HookSetting additionally hooks onCreate/onDestroy/updateTheme/
 * onWindowFocusChanged; those are dispatched by the test-side activity
 * lifecycle, which calls {@link #dispatchBefore}/{@link #dispatchAfter}
 * around super/stock logic (see HookOemBoundaryTest for the wiring proof).
 */
public final class HookOemBoundary implements AutoCloseable {

    // java.lang.reflect.Member does not override equals/hashCode, and Method
    // objects returned by separate reflective lookups are distinct copies,
    // so registrations are keyed by their semantic identity (declaring class
    // + name + parameter types), never by the Member object itself.
    private final Map<String, Registration> registrations = new HashMap<>();
    // Members whose production callback chain is currently executing. A
    // re-entrant dispatch of the SAME member is the callback's backup invoke
    // of the slice method itself: it must run the stock body exactly once
    // (the guard below reports it as unconsumed), never the chain again.
    private final java.util.Set<String> inFlight = new java.util.HashSet<>();
    private int dispatchCount;
    private boolean dispatching;

    private static final class Registration {
        final Object callback;
        final Method callbackMethod;
        final Method backup;

        Registration(Object callback, Method callbackMethod, Method backup) {
            this.callback = callback;
            this.callbackMethod = callbackMethod;
            this.backup = backup;
        }
    }

    /** Install-time view: the boundary is driven through HookEngine. */
    public AgentFixtureContexts.Hooks asHooks() {
        return new AgentFixtureContexts.Hooks() {
            @Override
            public Method hook(Member target, Object callback, Method callbackMethod) {
                synchronized (HookOemBoundary.this) {
                    if (registrations.containsKey(keyOf(target))) {
                        throw new IllegalStateException(
                                "oem-hook-duplicate-member: " + target);
                    }
                    // The "backup" in this adapter is the original Method
                    // itself: invoking it must NOT re-enter the adapter
                    // (guard below), matching production backup semantics.
                    Method backup = (Method) target;
                    backup.setAccessible(true);
                    Registration reg =
                            new Registration(callback, callbackMethod, backup);
                    registrations.put(keyOf(target), reg);
                    return backup;
                }
            }

            @Override
            public boolean unhook(Member target) {
                synchronized (HookOemBoundary.this) {
                    return registrations.remove(keyOf(target)) != null;
                }
            }
        };
    }

    private static String keyOf(Member target) {
        if (target instanceof Method) {
            Method m = (Method) target;
            StringBuilder sb = new StringBuilder(m.getDeclaringClass().getName());
            sb.append('#').append(m.getName()).append('(');
            Class<?>[] pts = m.getParameterTypes();
            for (int i = 0; i < pts.length; i++) {
                if (i > 0) sb.append(',');
                sb.append(pts[i].getName());
            }
            return sb.append(')').toString();
        }
        return target.toString();
    }

    /** Whether the exact member currently has an active registration. */
    public synchronized boolean isHooked(Member target) {
        return registrations.containsKey(keyOf(target));
    }

    /** How many dispatches were attempted (diagnostics for route tests). */
    public synchronized int dispatchCount() {
        return dispatchCount;
    }

    /** Number of active registrations (stock control: zero after unhook). */
    public synchronized int size() {
        return registrations.size();
    }

    /**
     * Entry point the OEM slice adapter uses when the fixture animates a
     * hooked method call. Runs the production HookCallback.invoke in its
     * actual argument layout with the receiver at slot 0 (the layout
     * production HookCallback normalizes). When no registration exists the
     * original runs directly and no adapter code executes (stock trace).
     *
     * @return true when a registration consumed the call (callback invoked
     *         through the backup); false when the caller must run stock.
     */
    public boolean dispatch(Object receiver, Member target, Object[] args,
                            DispatchOutcome outcome) throws Exception {
        final String key = keyOf(target);
        Registration reg;
        synchronized (this) {
            dispatchCount++;
            // Backup re-entry: the production HookCallback is invoking the
            // original (the slice method) from within a dispatch of the same
            // member. The stock body must run now (the caller sees
            // unconsumed) — "the backup invoke does not re-enter the chain".
            if (inFlight.contains(key)) {
                return false;
            }
            reg = registrations.get(key);
        }
        if (reg == null) {
            return false;
        }
        synchronized (this) {
            inFlight.add(key);
        }
        Object[] layout = new Object[args == null ? 1 : args.length + 1];
        layout[0] = receiver;
        if (args != null) {
            System.arraycopy(args, 0, layout, 1, args.length);
        }
        dispatching = true;
        try {
            Object result;
            try {
                result = reg.callbackMethod.invoke(reg.callback, new Object[] {layout});
            } catch (InvocationTargetException ite) {
                Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
                if (outcome != null) outcome.exceptionally(cause);
                return true;
            }
            if (outcome != null) outcome.returned(result);
            return true;
        } finally {
            dispatching = false;
            synchronized (this) {
                inFlight.remove(key);
            }
        }
    }

    /** Whether a dispatch is currently running (re-entrancy control). */
    public synchronized boolean isDispatching() {
        return dispatching;
    }

    /** Sink for the outcome of one dispatched call. */
    public interface DispatchOutcome {
        void returned(Object value);

        void exceptionally(Throwable t);
    }

    /** Stock fallback for a member with no registration: invoke original. */
    public static Object invokeOriginal(Member target, Object receiver, Object... args)
            throws Exception {
        Method m = (Method) target;
        try {
            return m.invoke(receiver, args);
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
            if (cause instanceof Exception) throw (Exception) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IllegalStateException("non-vm-throwable-from-original", cause);
        }
    }

    @Override
    public synchronized void close() {
        // Closing is the sandbox teardown: stale registrations are dropped
        // so one leaking test cannot bleed into the next (a dirty close is
        // observable through size() below, and the clean-close contract is
        // asserted by HookOemBoundaryTest.closeAfterUnhookIsEmpty).
        registrations.clear();
    }

    /** Whether all registrations were removed before close (clean sandbox). */
    public synchronized boolean isClean() {
        return registrations.isEmpty();
    }
}
