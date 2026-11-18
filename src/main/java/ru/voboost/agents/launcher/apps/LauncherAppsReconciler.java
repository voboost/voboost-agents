package ru.voboost.agents.launcher.apps;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentDiagnostics;

/** Dedicated serialized last-request-wins package scan and main-thread apply queue. */
public final class LauncherAppsReconciler implements AutoCloseable {
    private static final String AGENT_ID = "launcher-apps";

    public interface Scanner {
        LauncherAppsInstalledAppCatalog scan(long generation) throws Throwable;
    }

    public interface MainDispatcher {
        boolean post(Runnable runnable);
    }

    public interface Applier {
        void apply(long generation, LauncherAppsInstalledAppCatalog catalog, boolean initial)
                throws Throwable;

        void failed(long generation, Throwable failure, boolean initial);
    }

    public static final long PACKAGE_DEBOUNCE_MS = 250;

    private final Object lock = new Object();
    private final Scanner scanner;
    private final MainDispatcher dispatcher;
    private final Applier applier;
    private final long debounceMs;
    private final Thread worker;

    private long requestedGeneration;
    private long dueNanos;
    private boolean initialPending = true;
    private boolean scanRequested;
    private boolean applyPending;
    private boolean closed;

    public LauncherAppsReconciler(Scanner scanner, MainDispatcher dispatcher, Applier applier) {
        this(scanner, dispatcher, applier, PACKAGE_DEBOUNCE_MS);
    }

    LauncherAppsReconciler(
            Scanner scanner, MainDispatcher dispatcher, Applier applier, long debounceMs) {
        if (scanner == null || dispatcher == null || applier == null || debounceMs < 0) {
            throw new IllegalArgumentException("launcher-reconciler-input-required");
        }
        this.scanner = scanner;
        this.dispatcher = dispatcher;
        this.applier = applier;
        this.debounceMs = debounceMs;
        worker = new Thread(new Worker(), "voboost-launcher-scan");
        worker.setDaemon(true);
        worker.start();
        AgentDiagnostics.debug(AGENT_ID, "reconcile.worker", "started", "debounce_ms", debounceMs);
    }

    public long requestInitial() {
        return request(true);
    }

    public long requestPackageReconcile() {
        return request(false);
    }

    public long requestImmediateReconcile() {
        return request(true);
    }

    public long requestedGeneration() {
        synchronized (lock) {
            return requestedGeneration;
        }
    }

    public boolean isCurrent(long generation) {
        synchronized (lock) {
            return !closed && generation == requestedGeneration;
        }
    }

    /** Runs a readiness publication while generation requests are fenced by this queue's lock. */
    public boolean claimCurrent(long generation, Runnable publication) {
        if (publication == null) throw new IllegalArgumentException("publication-required");
        synchronized (lock) {
            if (closed || generation != requestedGeneration) return false;
            publication.run();
            return true;
        }
    }

    @Override
    public void close() {
        synchronized (lock) {
            if (closed) {
                AgentDiagnostics.debug(AGENT_ID, "reconcile.worker", "already-closed");
                return;
            }
            closed = true;
            requestedGeneration++;
            scanRequested = false;
            lock.notifyAll();
        }
        worker.interrupt();
        AgentDiagnostics.info(AGENT_ID, "reconcile.worker", "closed");
    }

    private long request(boolean immediate) {
        synchronized (lock) {
            if (closed) {
                AgentDiagnostics.debug(AGENT_ID, "reconcile.request", "rejected-closed");
                return -1;
            }
            requestedGeneration++;
            scanRequested = true;
            dueNanos = System.nanoTime() + (immediate ? 0 : debounceMs * 1_000_000L);
            lock.notifyAll();
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "reconcile.request",
                    immediate ? "queued-immediate" : "queued-debounced",
                    "generation",
                    requestedGeneration);
            return requestedGeneration;
        }
    }

    private Work awaitWork() throws InterruptedException {
        synchronized (lock) {
            while (!closed) {
                if (!scanRequested || applyPending) {
                    lock.wait();
                    continue;
                }
                long remaining = dueNanos - System.nanoTime();
                if (remaining > 0) {
                    long millis = remaining / 1_000_000L;
                    int nanos = (int) (remaining % 1_000_000L);
                    lock.wait(millis, nanos);
                    continue;
                }
                scanRequested = false;
                return new Work(requestedGeneration, initialPending);
            }
            return null;
        }
    }

    private void publish(final Work work, final LauncherAppsInstalledAppCatalog catalog) {
        synchronized (lock) {
            if (closed || requestedGeneration != work.generation) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "reconcile.publish",
                        "discarded-stale",
                        "generation",
                        work.generation);
                return;
            }
            applyPending = true;
        }
        boolean accepted =
                dispatcher.post(
                        new Runnable() {
                            @Override
                            public void run() {
                                apply(work, catalog);
                            }
                        });
        if (!accepted) dispatchRejected(work);
        else {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "reconcile.publish",
                    "apply-dispatched",
                    "generation",
                    work.generation);
        }
    }

    private void publishFailure(final Work work, final Throwable failure) {
        synchronized (lock) {
            if (closed || requestedGeneration != work.generation) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "reconcile.publish",
                        "failure-discarded-stale",
                        "generation",
                        work.generation);
                return;
            }
            applyPending = true;
        }
        boolean accepted =
                dispatcher.post(
                        new Runnable() {
                            @Override
                            public void run() {
                                fail(work, failure);
                            }
                        });
        if (!accepted) dispatchRejected(work);
        else {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "reconcile.publish",
                    "failure-dispatched",
                    "generation",
                    work.generation);
        }
    }

    private void dispatchRejected(Work work) {
        // A rejected main dispatch means the queue can never apply anything
        // again: the outcome is terminal for the live generation, not only
        // for the stale one that lost the race. Returning early on a stale
        // generation would strand applyPending with nobody left to clear it.
        long liveGeneration;
        synchronized (lock) {
            if (closed) return;
            applyPending = false;
            liveGeneration = requestedGeneration;
            closed = true;
            requestedGeneration++;
            lock.notifyAll();
        }
        applier.failed(
                liveGeneration,
                new IllegalStateException("launcher-main-dispatch-failed"),
                work.initial);
        AgentDiagnostics.error(
                AGENT_ID,
                "reconcile.dispatch",
                "rejected",
                "generation",
                work.generation,
                "error_type",
                IllegalStateException.class.getName(),
                "error_message",
                "launcher-main-dispatch-failed",
                "stack",
                "no-frames");
    }

    private void apply(Work work, LauncherAppsInstalledAppCatalog catalog) {
        if (!beginCurrent(work)) return;
        try {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "reconcile.apply",
                    "started",
                    "generation",
                    work.generation,
                    "initial",
                    work.initial);
            applier.apply(work.generation, catalog, work.initial);
            synchronized (lock) {
                if (!closed && requestedGeneration == work.generation && work.initial) {
                    initialPending = false;
                }
            }
            AgentDiagnostics.debug(
                    AGENT_ID, "reconcile.apply", "complete", "generation", work.generation);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            failCurrent(work, failure);
        } finally {
            finishApply();
        }
    }

    private void fail(Work work, Throwable failure) {
        if (!beginCurrent(work)) return;
        try {
            failCurrent(work, failure);
        } finally {
            finishApply();
        }
    }

    private boolean beginCurrent(Work work) {
        synchronized (lock) {
            if (closed || requestedGeneration != work.generation) {
                applyPending = false;
                lock.notifyAll();
                return false;
            }
            return true;
        }
    }

    private void failCurrent(Work work, Throwable failure) {
        synchronized (lock) {
            if (closed || requestedGeneration != work.generation) return;
        }
        applier.failed(work.generation, failure, work.initial);
        AgentDiagnostics.error(
                AGENT_ID,
                "reconcile.apply",
                "failed",
                "generation",
                work.generation,
                "error_type",
                AgentDiagnostics.failureClass(failure),
                "error_message",
                AgentDiagnostics.failureMessage(failure),
                "stack",
                AgentDiagnostics.failureStack(failure));
    }

    private void finishApply() {
        synchronized (lock) {
            applyPending = false;
            lock.notifyAll();
        }
    }

    private final class Worker implements Runnable {
        @Override
        public void run() {
            while (true) {
                final Work work;
                try {
                    work = awaitWork();
                } catch (InterruptedException interrupted) {
                    synchronized (lock) {
                        if (closed) return;
                    }
                    continue;
                }
                if (work == null) return;
                try {
                    AgentDiagnostics.debug(
                            AGENT_ID,
                            "catalog.scan",
                            "requested",
                            "generation",
                            work.generation,
                            "initial",
                            work.initial);
                    publish(work, scanner.scan(work.generation));
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                    publishFailure(work, failure);
                }
            }
        }
    }

    private static final class Work {
        final long generation;
        final boolean initial;

        Work(long generation, boolean initial) {
            this.generation = generation;
            this.initial = initial;
        }
    }
}
