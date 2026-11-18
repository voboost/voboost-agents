package ru.voboost.agents.login.activationskip;

import java.lang.reflect.Member;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ru.voboost.agents.*;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;

/** Ordered three-hook ownership with reverse rollback and retryable close. */
final class LoginActivationSkipHookTransaction {
    interface Installer {
        HookHandle install(Member member, HookMethod callback);
    }

    static final class Request {
        final Member member;
        final HookMethod callback;

        Request(Member member, HookMethod callback) {
            if (member == null || callback == null) {
                throw new IllegalArgumentException("activation-hook-request-required");
            }
            this.member = member;
            this.callback = callback;
        }
    }

    static final class InstallFailure extends IllegalStateException {
        private final LoginActivationSkipHookTransaction pendingCleanup;
        private final int installedBeforeFailure;

        InstallFailure(
                Throwable cause,
                LoginActivationSkipHookTransaction pendingCleanup,
                int installedBeforeFailure) {
            super("activation-hook-install-failed", cause);
            this.pendingCleanup = pendingCleanup;
            this.installedBeforeFailure = installedBeforeFailure;
        }

        LoginActivationSkipHookTransaction pendingCleanup() {
            return pendingCleanup;
        }

        int installedBeforeFailure() {
            return installedBeforeFailure;
        }
    }

    private final List<HookHandle> handles;
    private boolean closed;

    private LoginActivationSkipHookTransaction(List<HookHandle> handles) {
        this.handles = handles;
    }

    static LoginActivationSkipHookTransaction install(Installer installer, List<Request> requests) {
        if (installer == null || requests == null || requests.isEmpty()) {
            throw new IllegalArgumentException("activation-hook-transaction-required");
        }
        List<HookHandle> installed = new ArrayList<>();
        try {
            for (Request request : requests) {
                HookHandle handle = installer.install(request.member, request.callback);
                if (handle == null || !handle.installed()) {
                    throw new IllegalStateException("activation-hook-not-installed");
                }
                installed.add(handle);
            }
            return new LoginActivationSkipHookTransaction(installed);
        } catch (Throwable failure) {
            int count = installed.size();
            LoginActivationSkipHookTransaction rollback =
                    new LoginActivationSkipHookTransaction(installed);
            try {
                rollback.close();
            } catch (Throwable cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw new InstallFailure(failure, rollback.closed ? null : rollback, count);
        }
    }

    synchronized void close() {
        if (closed) return;
        Throwable firstFailure = null;
        for (int index = handles.size() - 1; index >= 0; index--) {
            HookHandle handle = handles.get(index);
            if (handle == null || !handle.installed()) continue;
            try {
                handle.unhook();
                if (handle.installed()) {
                    throw new IllegalStateException("activation-hook-still-installed");
                }
            } catch (Throwable failure) {
                if (firstFailure == null) firstFailure = failure;
                else firstFailure.addSuppressed(failure);
            }
        }
        if (firstFailure != null) {
            throw new IllegalStateException("activation-hook-cleanup-failed", firstFailure);
        }
        closed = true;
    }

    synchronized boolean isClosed() {
        return closed;
    }

    int installedCount() {
        return handles.size();
    }

    List<HookHandle> handles() {
        return Collections.unmodifiableList(handles);
    }
}
