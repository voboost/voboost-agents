package ru.voboost.agents;

/**
 * User hook for before/after semantics. Override before() to read/short-circuit
 * the original (setResult/setThrowable to skip it), after() to observe/modify
 * the result after the original ran.
 *
 * Semantics (Xposed / LSPlant): setResult or setThrowable in before() SKIP the
 * original; otherwise the original runs, then after(). invokeOriginal calls the
 * backup method regardless (use from within before() to run it explicitly).
 */
public abstract class HookMethod {
    protected void before(HookParam p) throws Throwable {}

    protected void after(HookParam p) throws Throwable {}

    /** Lifecycle wrappers use these dispatchers without weakening override visibility. */
    public final void dispatchBefore(HookParam p) throws Throwable {
        before(p);
    }

    public final void dispatchAfter(HookParam p) throws Throwable {
        after(p);
    }
}
