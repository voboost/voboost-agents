package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SettingsUninstallRequestGateTest {
    @Test
    void repeatedClickCannotReserveAnotherRequestAfterDurableAcceptance() {
        SettingsUninstallRequestGate gate = new SettingsUninstallRequestGate();

        assertTrue(gate.reserve());
        assertFalse(gate.reserve());
        assertTrue(gate.requested());
    }

    @Test
    void rejectedOrUnacknowledgedDeliveryAllowsOneExplicitRetry() {
        SettingsUninstallRequestGate gate = new SettingsUninstallRequestGate();

        assertTrue(gate.reserve());
        gate.deliveryFailed();
        assertTrue(gate.reserve());
        assertFalse(gate.reserve());
    }

    @Test
    void duplicateFailureSignalDoesNotCreateMoreThanOneRetryReservation() {
        SettingsUninstallRequestGate gate = new SettingsUninstallRequestGate();

        assertTrue(gate.reserve());
        gate.deliveryFailed();
        gate.deliveryFailed();
        assertTrue(gate.reserve());
        assertFalse(gate.reserve());
    }
}
