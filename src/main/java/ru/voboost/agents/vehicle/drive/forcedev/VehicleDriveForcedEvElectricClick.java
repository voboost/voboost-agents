package ru.voboost.agents.vehicle.drive.forcedev;

/** Serial state for one OEM Electric gesture. Calls and effects run on its owner thread. */
final class VehicleDriveForcedEvElectricClick {
    interface Owner {
        long request();

        void poll(long id);

        void cancel(long id);
    }

    interface Effects {
        void replayElectric();

        void projectPending();

        void readback();

        void replayNewer();
    }

    enum Result {
        NOT_SUBMITTED,
        PENDING,
        DRAINING,
        ACCEPTED,
        DRAINED,
        UNKNOWN,
        BUSY
    }

    private final Owner owner;
    private final Effects effects;
    private long id;
    private boolean active;
    private boolean newer;
    private boolean projected;
    private boolean closed;

    VehicleDriveForcedEvElectricClick(Owner owner, Effects effects) {
        this.owner = owner;
        this.effects = effects;
    }

    void start() {
        if (closed || active) return;
        newer = false;
        projected = false;
        id = owner.request();
        if (id <= 0) {
            effects.readback();
            return;
        }
        active = true;
    }

    void poll() {
        if (active && !closed) owner.poll(id);
    }

    void result(long request, Result result) {
        if (closed || !active || request != id) return;
        switch (result) {
            case PENDING:
            case DRAINING:
                return;
            case DRAINED:
                active = false;
                if (newer) effects.replayNewer();
                else effects.readback();
                return;
            case NOT_SUBMITTED:
                active = false;
                if (newer) effects.replayNewer();
                else effects.replayElectric();
                return;
            case ACCEPTED:
                active = false;
                if (newer) effects.replayNewer();
                else {
                    projected = true;
                    effects.projectPending();
                }
                return;
            case UNKNOWN:
            case BUSY:
                if (!newer) effects.readback();
                return;
            default:
                throw new AssertionError(result);
        }
    }

    void newer() {
        if (closed) return;
        if (active) {
            if (!newer) {
                newer = true;
                owner.cancel(id);
            }
        } else {
            projected = false;
            effects.replayNewer();
        }
    }

    void timeout(long request) {
        if (closed || request != id) return;
        if ((active || projected) && !newer) {
            projected = false;
            effects.readback();
        }
    }

    void close() {
        if (closed) return;
        closed = true;
        if (active) owner.cancel(id);
        active = false;
        projected = false;
    }
}
