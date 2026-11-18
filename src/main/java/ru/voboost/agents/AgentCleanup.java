package ru.voboost.agents;

import java.util.List;

/** Retry-safe cleanup primitives shared by agent stop paths. */
public final class AgentCleanup {
    private static final String TAG = "AgentCleanup";

    private AgentCleanup() {}

    /** Unhook and prove the handle is no longer installed. */
    public static void unhook(HookHandle handle) {
        AgentLog.debug(
                TAG, "unhook: handle=" + (handle == null ? "null" : handle.getClass().getName()));
        if (handle == null) {
            AgentLog.debug(TAG, "unhook: null handle, returning");
            return;
        }
        handle.unhook();
        AgentLog.debug(TAG, "unhook: unhook() called, checking installed");
        if (handle.installed()) {
            AgentLog.debug(TAG, "unhook: still installed, throwing");
            throw new IllegalStateException("agent-hook-cleanup-pending");
        }
        AgentLog.debug(TAG, "unhook: cleanup confirmed");
    }

    /** Remove only handles whose cleanup was proved; retain every failed handle for retry. */
    public static void unhookAllReverse(List<HookHandle> handles) {
        AgentLog.debug(
                TAG, "unhookAllReverse: handles=" + (handles == null ? "null" : handles.size()));
        if (handles == null) {
            AgentLog.debug(TAG, "unhookAllReverse: null handles, returning");
            return;
        }
        Throwable failure = null;
        for (int index = handles.size() - 1; index >= 0; index--) {
            AgentLog.debug(TAG, "unhookAllReverse: index=" + index);
            try {
                unhook(handles.get(index));
                handles.remove(index);
                AgentLog.debug(TAG, "unhookAllReverse: removed index=" + index);
            } catch (Throwable current) {
                AgentLog.debug(
                        TAG,
                        "unhookAllReverse: failed index="
                                + index
                                + " error="
                                + current.getClass().getName());
                if (failure == null) failure = current;
                else failure.addSuppressed(current);
            }
        }
        if (failure instanceof RuntimeException) {
            AgentLog.debug(TAG, "unhookAllReverse: rethrowing RuntimeException");
            throw (RuntimeException) failure;
        }
        if (failure instanceof Error) {
            AgentLog.debug(TAG, "unhookAllReverse: rethrowing Error");
            throw (Error) failure;
        }
        if (failure != null) {
            AgentLog.debug(TAG, "unhookAllReverse: throwing IllegalStateException");
            throw new IllegalStateException("agent-hook-cleanup-pending", failure);
        }
        AgentLog.debug(TAG, "unhookAllReverse: done, no failures");
    }
}
