package ru.voboost.ui.qinggan;

/**
 * Pure arming gate for the T-Box startup gesture.
 *
 * A tap counts only while the Voboost tab is not mounted (in interface mode
 * the panel radio is the UI, the gesture stays inert) and no escalation is
 * still awaiting its terminal (ack or deadline) — one gesture in flight at
 * a time.
 */
final class StartupGestureGate {

    private final java.util.concurrent.atomic.AtomicBoolean escalationInFlight =
            new java.util.concurrent.atomic.AtomicBoolean();

    /** True when this tap should count toward the gesture. */
    boolean tapCounts(boolean tabMounted) {
        return !tabMounted && !escalationInFlight.get();
    }

    /** Marks the escalation submitted; further taps stay inert until the
     * terminal clears it. */
    boolean markInFlight() {
        return escalationInFlight.compareAndSet(false, true);
    }

    /** Terminal of the submitted escalation (ack applied or deadline hit). */
    void onTerminal() {
        escalationInFlight.set(false);
    }

    boolean inFlight() {
        return escalationInFlight.get();
    }
}
