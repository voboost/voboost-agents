package ru.voboost.ui.qinggan;

/**
 * Pure multi-tap counter for the T-Box startup gesture.
 *
 * Mirrors the stock {@code SystemFragment} version-row counters (five quick
 * taps with at most {@code windowMs} between neighbours): the burst resets
 * lazily when a tap arrives after the window elapsed, so no Handler reset
 * message is needed and the stock MPU/MCU counters stay untouched.
 */
final class StartupTapCounter {

    /** Monotonic elapsed clock seam (millis); injected for JVM tests. */
    interface Clock {
        long now();
    }

    private final int requiredTaps;
    private final long windowMs;
    private final Clock clock;

    private int count;
    private long lastTapAt;

    StartupTapCounter(int requiredTaps, long windowMs, Clock clock) {
        if (requiredTaps < 1) {
            throw new IllegalArgumentException("requiredTaps must be positive");
        }
        if (windowMs <= 0) {
            throw new IllegalArgumentException("windowMs must be positive");
        }
        if (clock == null) {
            throw new IllegalArgumentException("clock is required");
        }
        this.requiredTaps = requiredTaps;
        this.windowMs = windowMs;
        this.clock = clock;
    }

    /**
     * Records one tap. Exactly the tap that completes the burst returns true
     * (and resets the counter for the next gesture).
     */
    synchronized boolean tap() {
        long now = clock.now();
        if (count > 0 && now - lastTapAt > windowMs) {
            count = 0;
        }
        lastTapAt = now;
        count++;
        if (count >= requiredTaps) {
            count = 0;
            return true;
        }
        return false;
    }

    /** Taps accumulated in the current burst. */
    synchronized int pendingCount() {
        return count;
    }
}
