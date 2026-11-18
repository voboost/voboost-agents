package ru.voboost.agents.settings.engineeringmenu;

import ru.voboost.agents.HookHandle;

/** Exclusive physical seam declaration plus idempotent ownership of its single hook. */
public final class SettingsEngineeringMenuOwnership {
    public static final String AGENT_ID = "settings-engineering-menu";
    public static final String SEAM =
            "com.qinggan.app.setting::ValidationView.showValidationView()V";
    public static final String CONFLICT_REASON = "engineering-validation-owner-conflict";

    private HookHandle hook;
    private boolean passThrough = true;

    public static String conflictReason(String candidateAgentId, String candidateSeam) {
        if (SEAM.equals(candidateSeam) && !AGENT_ID.equals(candidateAgentId)) {
            return CONFLICT_REASON;
        }
        return null;
    }

    synchronized boolean install(HookHandle candidate) {
        if (candidate == null) return false;
        if (hook != null) {
            candidate.unhook();
            throw new IllegalStateException("engineering-hook-already-owned");
        }
        boolean installed;
        try {
            installed = candidate.installed();
        } catch (Throwable failure) {
            try {
                candidate.unhook();
            } catch (Throwable rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw new IllegalStateException("engineering-hook-state-failed", failure);
        }
        if (!installed) {
            candidate.unhook();
            passThrough = true;
            return false;
        }
        hook = candidate;
        passThrough = false;
        return true;
    }

    public synchronized void armPassThrough() {
        passThrough = true;
    }

    synchronized boolean callbackEnabled() {
        return !passThrough && hook != null && hook.installed();
    }

    public synchronized boolean release() {
        passThrough = true;
        HookHandle current = hook;
        if (current == null) return true;
        try {
            current.unhook();
            if (current.installed()) return false;
            hook = null;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    synchronized boolean ownsHook() {
        return hook != null;
    }
}
