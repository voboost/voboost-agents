package ru.voboost.agents.vehicle.restore.drive;

/** A newer user gesture supersedes a request still waiting for feedback. */
final class VehicleRestoreDriveSelection {
    private static final long CONFIRMATION_MS = 1500;
    private Request pending;

    static final class Request {
        final int mode;
        final int baseline;
        final long requestedAt;

        Request(int mode, int baseline, long requestedAt) {
            this.mode = mode;
            this.baseline = baseline;
            this.requestedAt = requestedAt;
        }
    }

    synchronized Request begin(int mode, int baseline, long now) {
        pending = new Request(mode, baseline, now);
        return pending;
    }

    synchronized boolean current(Request request, long now) {
        return request != null
                && request == pending
                && now >= request.requestedAt
                && now - request.requestedAt <= CONFIRMATION_MS;
    }

    synchronized boolean confirm(Request request, int feedback, long now) {
        if (!current(request, now) || feedback != request.mode || feedback == request.baseline) {
            return false;
        }
        pending = null;
        return true;
    }

    synchronized void invalidate() {
        pending = null;
    }
}
