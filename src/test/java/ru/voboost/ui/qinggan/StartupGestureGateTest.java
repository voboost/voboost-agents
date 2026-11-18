package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * JVM tails for {@link StartupGestureGate}: taps count only while the Voboost
 * tab is absent and no escalation is in flight; the terminal re-arms the
 * gesture.
 */
class StartupGestureGateTest {

    @Test
    void tapsCountOnlyWhileTheTabIsAbsent() {
        StartupGestureGate gate = new StartupGestureGate();
        assertTrue(gate.tapCounts(false), "hidden mode: the tab is absent, the gesture arms");
        assertFalse(gate.tapCounts(true), "interface mode: the panel radio is the UI");
    }

    @Test
    void oneEscalationInFlightAtATime() {
        StartupGestureGate gate = new StartupGestureGate();
        assertTrue(gate.tapCounts(false));
        gate.markInFlight();
        assertTrue(gate.inFlight(), "in-flight flag set");
        assertFalse(gate.tapCounts(false), "further taps stay inert until the terminal");
        gate.onTerminal();
        assertTrue(gate.tapCounts(false), "the terminal re-arms the gesture");
    }

    @Test
    void aMountedTabWinsOverTheInFlightState() {
        StartupGestureGate gate = new StartupGestureGate();
        gate.markInFlight();
        gate.onTerminal();
        assertFalse(gate.tapCounts(true));
    }
}
