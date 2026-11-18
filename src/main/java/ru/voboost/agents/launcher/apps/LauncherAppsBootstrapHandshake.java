package ru.voboost.agents.launcher.apps;

/** Coordinates an asynchronously constructed launcher runtime with synchronous lifecycle stop. */
final class LauncherAppsBootstrapHandshake<T> {
    private enum Phase {
        IDLE,
        SCHEDULED,
        RUNNING,
        COMPLETE
    }

    static final class StopTicket {
        final long cleanupFailureSequence;

        StopTicket(long cleanupFailureSequence) {
            this.cleanupFailureSequence = cleanupFailureSequence;
        }
    }

    static final class StopState<T> {
        final T authority;
        final Throwable cleanupFailure;
        final boolean cleanupFailedWhileWaiting;
        final boolean inFlight;

        StopState(
                T authority,
                Throwable cleanupFailure,
                boolean cleanupFailedWhileWaiting,
                boolean inFlight) {
            this.authority = authority;
            this.cleanupFailure = cleanupFailure;
            this.cleanupFailedWhileWaiting = cleanupFailedWhileWaiting;
            this.inFlight = inFlight;
        }
    }

    private Phase phase = Phase.IDLE;
    private boolean stopRequested;
    private T authority;
    private Throwable cleanupFailure;
    private long cleanupFailureSequence;

    synchronized void schedule() {
        if (phase != Phase.IDLE)
            throw new IllegalStateException("launcher-bootstrap-already-scheduled");
        phase = Phase.SCHEDULED;
    }

    synchronized void dispatchFailed() {
        if (phase == Phase.SCHEDULED) {
            phase = Phase.COMPLETE;
            notifyAll();
        }
    }

    synchronized boolean begin() {
        if (phase != Phase.SCHEDULED) return false;
        if (stopRequested) {
            phase = Phase.COMPLETE;
            notifyAll();
            return false;
        }
        phase = Phase.RUNNING;
        return true;
    }

    synchronized boolean publish(T created) {
        if (phase != Phase.RUNNING || created == null) {
            throw new IllegalStateException("launcher-bootstrap-publication-invalid");
        }
        authority = created;
        return !stopRequested;
    }

    synchronized void cleanupSucceeded(T cleaned) {
        if (authority == cleaned) authority = null;
        cleanupFailure = null;
    }

    synchronized void cleanupFailed(T retained, Throwable failure) {
        authority = retained;
        cleanupFailure = failure;
        cleanupFailureSequence++;
    }

    synchronized void finish() {
        if (phase == Phase.RUNNING) {
            phase = Phase.COMPLETE;
            notifyAll();
        }
    }

    synchronized StopTicket requestStop() {
        stopRequested = true;
        if (phase == Phase.SCHEDULED) {
            phase = Phase.COMPLETE;
            notifyAll();
        }
        return new StopTicket(cleanupFailureSequence);
    }

    synchronized StopState<T> awaitStop(StopTicket ticket, boolean mayWait)
            throws InterruptedException {
        if (phase == Phase.RUNNING && !mayWait) {
            return new StopState<>(authority, cleanupFailure, false, true);
        }
        while (phase == Phase.RUNNING) wait();
        return new StopState<>(
                authority,
                cleanupFailure,
                cleanupFailureSequence > ticket.cleanupFailureSequence,
                false);
    }
}
