package ru.voboost.agents.launcher.apps;

import java.lang.reflect.Member;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ru.voboost.agents.*;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;

/** Installs one ordered hook transaction and unwinds every partial install in reverse. */
public final class LauncherAppsHookTransaction {
    public interface Installer {
        HookHandle install(Member member, HookMethod callback);
    }

    public static final class Request {
        private final Member member;
        private final HookMethod callback;

        public Request(Member member, HookMethod callback) {
            if (member == null || callback == null) {
                throw new IllegalArgumentException("hook-request-required");
            }
            this.member = member;
            this.callback = callback;
        }
    }

    /** Partial install whose still-live handles must be retained by the caller for stop retry. */
    public static final class InstallCleanupPending extends IllegalStateException {
        private final LauncherAppsHookTransaction transaction;

        private InstallCleanupPending(
                Throwable installFailure,
                Throwable cleanupFailure,
                LauncherAppsHookTransaction transaction) {
            super("launcher-hook-install-cleanup-pending", installFailure);
            if (cleanupFailure != null) addSuppressed(cleanupFailure);
            this.transaction = transaction;
        }

        public LauncherAppsHookTransaction transaction() {
            return transaction;
        }
    }

    private final List<HookHandle> installed;
    private boolean closed;

    private LauncherAppsHookTransaction(List<HookHandle> installed) {
        this.installed = installed;
    }

    public static LauncherAppsHookTransaction install(Installer installer, List<Request> requests) {
        if (installer == null || requests == null || requests.isEmpty()) {
            throw new IllegalArgumentException("hook-transaction-required");
        }
        List<HookHandle> handles = new ArrayList<>();
        try {
            for (Request request : requests) {
                HookHandle handle = installer.install(request.member, request.callback);
                if (handle == null || !handle.installed()) {
                    throw new IllegalStateException("launcher-hook-install-failed");
                }
                handles.add(handle);
            }
            return new LauncherAppsHookTransaction(handles);
        } catch (Throwable failure) {
            LauncherAppsHookTransaction partial = new LauncherAppsHookTransaction(handles);
            Throwable cleanupFailure = closeReverse(handles);
            rethrowFatalAfterCleanup(failure, cleanupFailure);
            if (cleanupFailure != null || !handles.isEmpty()) {
                throw new InstallCleanupPending(failure, cleanupFailure, partial);
            }
            if (failure instanceof RuntimeException) throw (RuntimeException) failure;
            throw new IllegalStateException("launcher-hook-install-failed", failure);
        }
    }

    public synchronized void close() {
        if (closed) return;
        Throwable failure = closeReverse(installed);
        AgentContractFailures.rethrowIfFatal(failure);
        if (failure != null || !installed.isEmpty()) {
            throw new IllegalStateException("launcher-hook-cleanup-pending", failure);
        }
        closed = true;
    }

    public List<HookHandle> handles() {
        return Collections.unmodifiableList(new ArrayList<>(installed));
    }

    /** Number of hooks this transaction actually installed. */
    public int installedCount() {
        return installed.size();
    }

    private static Throwable closeReverse(List<HookHandle> handles) {
        Throwable failure = null;
        for (int index = handles.size() - 1; index >= 0; index--) {
            HookHandle handle = handles.get(index);
            try {
                if (handle.installed()) handle.unhook();
                if (handle.installed()) {
                    throw new IllegalStateException("hook-remains-installed");
                }
                handles.remove(index);
            } catch (Throwable current) {
                failure = appendFailure(failure, current);
            }
        }
        return failure;
    }

    private static Throwable appendFailure(Throwable primary, Throwable current) {
        if (primary == null) return current;
        if (isFatal(current) && !isFatal(primary)) {
            if (current != primary) current.addSuppressed(primary);
            return current;
        }
        if (primary != current) primary.addSuppressed(current);
        return primary;
    }

    private static void rethrowFatalAfterCleanup(Throwable failure, Throwable cleanupFailure) {
        if (isFatal(failure)) {
            if (cleanupFailure != null && cleanupFailure != failure) {
                failure.addSuppressed(cleanupFailure);
            }
            AgentContractFailures.rethrowIfFatal(failure);
        }
        if (isFatal(cleanupFailure)) {
            if (failure != cleanupFailure) cleanupFailure.addSuppressed(failure);
            AgentContractFailures.rethrowIfFatal(cleanupFailure);
        }
    }

    private static boolean isFatal(Throwable failure) {
        return failure instanceof VirtualMachineError || failure instanceof ThreadDeath;
    }
}
