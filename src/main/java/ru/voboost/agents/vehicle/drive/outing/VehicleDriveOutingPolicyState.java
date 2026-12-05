package ru.voboost.agents.vehicle.drive.outing;

import ru.voboost.agents.*;

/** Same-process, same-ACC-generation feedback state for the delayed Outing fallback. */
public final class VehicleDriveOutingPolicyState {
    public static final int MODE_UNKNOWN = -1;
    public static final int MODE_ECO = 1;
    public static final int MODE_COMFORT = 2;
    public static final int MODE_PERF = 3;
    public static final int MODE_OUTING = 4;
    public static final int MODE_INDIVIDUAL = 5;
    public static final int MODE_SNOW = 6;

    public enum Action {
        OEM,
        RESTORE_PREVIOUS,
        KEEP_OUTING
    }

    public static final class Decision {
        public final Action action;
        public final int targetMode;

        private Decision(Action action, int targetMode) {
            this.action = action;
            this.targetMode = targetMode;
        }

        static Decision oem() {
            return new Decision(Action.OEM, MODE_COMFORT);
        }
    }

    private long lifecycleGeneration = -1;
    private long accGeneration;
    private long previousAccGeneration = -1;
    private long observationGeneration;
    private int currentMode = MODE_UNKNOWN;
    private int previousMode = MODE_UNKNOWN;
    private boolean running;
    private boolean suspended;
    private boolean accOn;
    private boolean outingConfirmed;

    public synchronized void start(long generation, boolean initialAccOn) {
        lifecycleGeneration = generation;
        running = true;
        suspended = false;
        accGeneration++;
        accOn = initialAccOn;
        invalidateModes();
    }

    public synchronized void stop() {
        running = false;
        suspended = false;
        lifecycleGeneration = -1;
        accGeneration++;
        accOn = false;
        invalidateModes();
    }

    /** Revoke mode authority without discarding history or stopping ACC observation. */
    synchronized void suspend() {
        suspended = true;
        onModeReadUnavailable();
    }

    synchronized long accGeneration() {
        return accGeneration;
    }

    /** Apply fresh readback only if an ACC event did not supersede it. */
    synchronized void resume(long sampledGeneration, boolean liveAccOn, Integer liveMode) {
        if (!running || !suspended) return;
        suspended = false;
        if (sampledGeneration != accGeneration) return;
        onAccState(liveAccOn ? 1 : 0);
        if (liveAccOn && liveMode != null) onConfirmedMode(liveMode.intValue());
    }

    public synchronized long onAccState(int state) {
        if (!running) return -1;
        boolean nextOn = state > 0;
        if (nextOn == accOn) return -1;
        accOn = nextOn;
        accGeneration++;
        invalidateModes();
        return nextOn && !suspended ? observationGeneration : -1;
    }

    /** Accept an ACC-on snapshot only if no newer feedback or ACC transition won. */
    public synchronized void onAccSnapshot(long generation, int mode) {
        if (!running
                || suspended
                || !accOn
                || generation != observationGeneration
                || currentMode != MODE_UNKNOWN) {
            return;
        }
        onConfirmedMode(mode);
    }

    /** Reserve ownership before reading CAN; later observations supersede this read. */
    public synchronized long beginModeRead() {
        if (!running || suspended || !accOn) return -1;
        return ++observationGeneration;
    }

    public synchronized boolean completeModeRead(long token, int mode) {
        if (!running || suspended || !accOn || token < 0 || token != observationGeneration)
            return false;
        onConfirmedMode(mode);
        return true;
    }

    public synchronized boolean failModeRead(long token) {
        if (!running || suspended || !accOn || token < 0 || token != observationGeneration)
            return false;
        onModeReadUnavailable();
        return true;
    }

    public synchronized void onConfirmedMode(int mode) {
        if (!running || suspended || !accOn) return;
        observationGeneration++;
        if (!isSupported(mode)) {
            invalidateModes();
            return;
        }
        currentMode = mode;
        if (mode == MODE_OUTING) {
            outingConfirmed = true;
            return;
        }
        previousMode = mode;
        previousAccGeneration = accGeneration;
        outingConfirmed = false;
    }

    /** A failed read revokes current control authority without erasing same-ACC history. */
    public synchronized void onModeReadUnavailable() {
        observationGeneration++;
        currentMode = MODE_UNKNOWN;
        outingConfirmed = false;
    }

    public synchronized Decision decide(VehicleDriveOutingPolicyConfig config, int liveMode) {
        if (!running || suspended || !accOn || config == null) return Decision.oem();
        if (liveMode != MODE_OUTING || currentMode != MODE_OUTING || !outingConfirmed) {
            return Decision.oem();
        }
        if (config.keepsOuting()) {
            return new Decision(Action.KEEP_OUTING, MODE_OUTING);
        }
        if (config.restoresPrevious()
                && isSupportedNonOuting(previousMode)
                && previousAccGeneration == accGeneration) {
            return new Decision(Action.RESTORE_PREVIOUS, previousMode);
        }
        return Decision.oem();
    }

    public synchronized long lifecycleGeneration() {
        return lifecycleGeneration;
    }

    public synchronized int previousMode() {
        return previousMode;
    }

    public static boolean isSupported(int mode) {
        return mode >= MODE_ECO && mode <= MODE_SNOW;
    }

    public static boolean isSupportedNonOuting(int mode) {
        return isSupported(mode) && mode != MODE_OUTING;
    }

    private void invalidateModes() {
        observationGeneration++;
        currentMode = MODE_UNKNOWN;
        previousMode = MODE_UNKNOWN;
        previousAccGeneration = -1;
        outingConfirmed = false;
    }
}
