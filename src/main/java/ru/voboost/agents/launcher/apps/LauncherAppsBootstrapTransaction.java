package ru.voboost.agents.launcher.apps;

import ru.voboost.agents.AgentContractFailures;

/** Contained main-thread bootstrap transaction; construction and cleanup failures never escape. */
final class LauncherAppsBootstrapTransaction<T> implements Runnable {
    interface Factory<T> {
        T create() throws Throwable;
    }

    interface Starter<T> {
        void start(T runtime) throws Throwable;
    }

    interface Cleanup<T> {
        void cleanup(T runtime) throws Throwable;

        void cleanupWithoutRuntime() throws Throwable;
    }

    interface Listener<T> {
        void published(T runtime);

        void detached(T runtime);

        void cleanupFailed(T runtime, Throwable failure);

        void startupFailed(Throwable failure);
    }

    private final LauncherAppsBootstrapHandshake<T> handshake;
    private final Factory<T> factory;
    private final Starter<T> starter;
    private final Cleanup<T> cleanup;
    private final Listener<T> listener;

    LauncherAppsBootstrapTransaction(
            LauncherAppsBootstrapHandshake<T> handshake,
            Factory<T> factory,
            Starter<T> starter,
            Cleanup<T> cleanup,
            Listener<T> listener) {
        this.handshake = handshake;
        this.factory = factory;
        this.starter = starter;
        this.cleanup = cleanup;
        this.listener = listener;
    }

    @Override
    public void run() {
        if (!handshake.begin()) return;
        T created = null;
        Throwable startupFailure = null;
        try {
            created = factory.create();
            safePublished(created);
            if (!handshake.publish(created)) {
                cleanup(created, null);
                return;
            }
            starter.start(created);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            startupFailure = failure;
            cleanup(created, failure);
        } finally {
            handshake.finish();
        }
        if (startupFailure != null) safeStartupFailed(startupFailure);
    }

    private void cleanup(T created, Throwable startupFailure) {
        try {
            if (created == null) cleanup.cleanupWithoutRuntime();
            else cleanup.cleanup(created);
            handshake.cleanupSucceeded(created);
            safeDetached(created);
        } catch (Throwable cleanupFailure) {
            AgentContractFailures.rethrowIfFatal(cleanupFailure);
            if (startupFailure != null && startupFailure != cleanupFailure) {
                startupFailure.addSuppressed(cleanupFailure);
            }
            handshake.cleanupFailed(created, cleanupFailure);
            safeCleanupFailed(created, cleanupFailure);
        }
    }

    private void safePublished(T runtime) {
        try {
            listener.published(runtime);
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
            // Listener bookkeeping is contained by this main-thread transaction.
        }
    }

    private void safeDetached(T runtime) {
        try {
            listener.detached(runtime);
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
            // Listener bookkeeping is contained by this main-thread transaction.
        }
    }

    private void safeCleanupFailed(T runtime, Throwable failure) {
        try {
            listener.cleanupFailed(runtime, failure);
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
            // Diagnostics must not let a bootstrap failure escape the Runnable.
        }
    }

    private void safeStartupFailed(Throwable failure) {
        try {
            listener.startupFailed(failure);
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
            // Readiness callback failures must not escape the Runnable.
        }
    }
}
