package ru.voboost.agents;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Internal: the LSPlant hooker_object. LSPlant calls
 * {@link #invoke(Object[])} instead of the target method; this orchestrates
 * the user's HookMethod before/after around the original (backup method).
 *
 * <p>User-facing arg layout (normalized, see {@link HookParam#args()}):
 * {@code args[0]} is the receiver ({@code null} for static targets) and
 * {@code args[1..]} are the method arguments. LSPlant's raw layout differs
 * between builds for STATIC targets — some prepend a {@code null} this-slot,
 * some pass the arguments directly — so the raw array is normalized here
 * before it reaches the hook, and {@link HookParam#invokeOriginal} accepts the
 * same normalized shape.
 */
public final class HookCallback {
    private static final String TAG = "voboost-hooker";

    private final HookMethod hook;
    private final Member target;
    private final HookOriginalFailure.Sink failureSink;
    private final AtomicInteger failureReports = new AtomicInteger();
    private volatile Method backup; // the backup method from lsplant::Hook

    /** Package-private ctor for the HookEngine facade. */
    HookCallback(HookMethod hook) {
        this(hook, null);
    }

    HookCallback(HookMethod hook, Member target) {
        this(hook, target, HookOriginalFailure.PRODUCTION);
    }

    HookCallback(HookMethod hook, Member target, HookOriginalFailure.Sink failureSink) {
        this.hook = hook;
        this.target = target;
        this.failureSink = failureSink;
    }

    /** LSPlant requires the backup to run the original; set after nativeHook. */
    public void setBackup(Method backup) {
        this.backup = backup;
    }

    /** The callback LSPlant invokes. Signature MUST be Object(Object[]). */
    public Object invoke(Object[] args) throws Throwable {
        Object[] normalized = normalize(args);
        Object targetThis = normalized.length > 0 ? normalized[0] : null;
        ParamImpl p = new ParamImpl(targetThis, normalized);

        // before: may short-circuit via setResult/setThrowable.
        try {
            hook.before(p);
        } catch (Throwable t) {
            AgentLog.error(TAG, "before threw: " + t);
            throw t;
        }
        if (p.shortCircuited) {
            // before set a result or throwable; skip the original.
            if (p.throwableValue != null) throw p.throwableValue;
            return p.resultValue;
        }

        // run the original via the backup method. The normalized layout always
        // carries the receiver in slot 0 (null for static targets).
        Method invokedOriginal = null;
        boolean originalThrew = false;
        try {
            Method original = requireBackup();
            invokedOriginal = original;
            p.resultValue = original.invoke(targetThis, methodArgs(normalized));
        } catch (java.lang.reflect.InvocationTargetException ite) {
            originalThrew = true;
            p.throwableValue = ite.getCause() != null ? ite.getCause() : ite;
        } catch (Throwable originalFailure) {
            p.throwableValue = originalFailure;
        }

        if (p.throwableValue != null) {
            int report = claimFailureReport();
            try {
                HookOriginalFailure.report(
                        failureSink,
                        this,
                        hook,
                        target,
                        invokedOriginal,
                        targetThis,
                        normalized,
                        p.throwableValue,
                        originalThrew,
                        report >= Integer.MAX_VALUE - 1 ? Integer.MAX_VALUE : report + 1);
            } catch (Throwable ignored) {
                // Includes linkage/class initialization failures of diagnostics.
            }
        }

        // after: may observe/modify a successful result and always gets a
        // cleanup opportunity after an original throwable.
        p.afterStarted = true;
        try {
            hook.after(p);
        } catch (Throwable afterFailure) {
            AgentLog.error(TAG, "after threw: " + afterFailure);
            if (p.throwableValue != null) {
                p.throwableValue.addSuppressed(afterFailure);
            } else {
                throw afterFailure;
            }
        }
        if (p.throwableValue != null) throw p.throwableValue;
        return p.resultValue;
    }

    private int claimFailureReport() {
        for (; ; ) {
            int current = failureReports.get();
            if (current == Integer.MAX_VALUE) return current;
            if (failureReports.compareAndSet(current, current + 1)) return current;
        }
    }

    /** HookParam implementation bound to the current invocation. */
    private final class ParamImpl implements HookParam {
        private final Object targetThis;
        private final Object[] rawArgs;
        boolean shortCircuited = false;
        Object resultValue = null;
        Throwable throwableValue = null;
        boolean afterStarted = false;

        ParamImpl(Object targetThis, Object[] rawArgs) {
            this.targetThis = targetThis;
            this.rawArgs = rawArgs;
        }

        public Object thiz() {
            return targetThis;
        }

        public Object[] args() {
            return rawArgs;
        }

        public Object result() {
            return resultValue;
        }

        public void setResult(Object r) {
            resultValue = r;
            if (!afterStarted) {
                shortCircuited = true;
                throwableValue = null;
            }
        }

        public Throwable throwable() {
            return throwableValue;
        }

        public void setThrowable(Throwable t) {
            if (!afterStarted || throwableValue == null) {
                throwableValue = t;
                resultValue = null;
            }
            if (!afterStarted) shortCircuited = true;
        }

        public Object invokeOriginal(Object... args) throws Throwable {
            Method original = requireBackup();
            try {
                // args follow the same normalized convention as args():
                // args[0] is the receiver (null for static), args[1..] are
                // the method arguments. A raw LSPlant-shaped array works too
                // because normalize() repairs a missing this-slot.
                Object[] shaped = normalize(args);
                return original.invoke(shaped.length > 0 ? shaped[0] : null, methodArgs(shaped));
            } catch (java.lang.reflect.InvocationTargetException ite) {
                throw ite.getCause() != null ? ite.getCause() : ite;
            }
        }
    }

    private Method requireBackup() {
        Method original = backup;
        if (original == null) {
            throw new IllegalStateException("LSPlant hook has no backup method");
        }
        return original;
    }

    /**
     * Repair the raw LSPlant array into the normalized {@code [this, args...]}
     * shape: static targets on some LSPlant builds omit the this-slot, so a
     * null receiver is prepended when the raw length equals the backup's
     * parameter count. An already-normalized (or instance-shaped) array is
     * returned unchanged.
     */
    private Object[] normalize(Object[] rawArgs) {
        if (rawArgs == null) return new Object[] {null};
        Method original = backup;
        if (original == null) return rawArgs;
        int paramCount = original.getParameterCount();
        boolean staticTarget = Modifier.isStatic(original.getModifiers());
        if (rawArgs.length == paramCount && staticTarget) {
            Object[] shaped = new Object[rawArgs.length + 1];
            shaped[0] = null;
            System.arraycopy(rawArgs, 0, shaped, 1, rawArgs.length);
            return shaped;
        }
        return rawArgs;
    }

    /** Strip the normalized leading {@code this} slot, leaving the method args. */
    private static Object[] methodArgs(Object[] normalized) {
        if (normalized == null || normalized.length <= 1) return new Object[0];
        return java.util.Arrays.copyOfRange(normalized, 1, normalized.length);
    }
}
