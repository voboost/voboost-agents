package ru.voboost.agents;

/** Handle to remove a hook. Idempotent. */
public interface HookHandle {
    /** Whether the native hook is currently installed. */
    boolean installed();

    void unhook();
}
