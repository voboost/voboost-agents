package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class VehicleDriveOutingNotificationsTest {
    @Test
    void unrelatedAndManualToastsAreNotSuppressed() {
        VehicleDriveOutingNotifications notifications = new VehicleDriveOutingNotifications();
        Object dialog = new Object();
        assertFalse(notifications.suppress(dialog));
        VehicleDriveOutingNotifications.Scope scope = notifications.enter();
        notifications.capture(dialog);
        assertFalse(notifications.suppress(new Object()));
        assertTrue(notifications.suppress(dialog));
        assertFalse(notifications.suppress(dialog));
        notifications.leave(scope);
        assertFalse(notifications.active());
    }

    @Test
    void nestedCallbacksRestoreScopeAndCannotStealEachOthersDialog() {
        VehicleDriveOutingNotifications notifications = new VehicleDriveOutingNotifications();
        VehicleDriveOutingNotifications.Scope outer = notifications.enter();
        Object first = new Object();
        notifications.capture(first);
        VehicleDriveOutingNotifications.Scope inner = notifications.enter();
        assertFalse(notifications.suppress(first));
        notifications.leave(inner);
        assertTrue(notifications.suppress(first));
        notifications.leave(outer);
    }

    @Test
    void requestedModeIsNotAnnouncedUntilItsReadbackAndOnlyOnce() {
        VehicleDriveOutingNotifications notifications = new VehicleDriveOutingNotifications();
        notifications.requested(VehicleDriveOutingPolicyState.MODE_ECO);
        assertFalse(notifications.confirmed(VehicleDriveOutingPolicyState.MODE_OUTING));

        assertTrue(notifications.confirmed(VehicleDriveOutingPolicyState.MODE_ECO));
        assertFalse(notifications.confirmed(VehicleDriveOutingPolicyState.MODE_ECO));
    }

    @Test
    void differentOrUnknownModeCancelsPendingMessage() {
        VehicleDriveOutingNotifications notifications = new VehicleDriveOutingNotifications();
        notifications.requested(VehicleDriveOutingPolicyState.MODE_ECO);
        assertFalse(notifications.confirmed(VehicleDriveOutingPolicyState.MODE_COMFORT));
        assertFalse(notifications.confirmed(VehicleDriveOutingPolicyState.MODE_ECO));
        notifications.requested(VehicleDriveOutingPolicyState.MODE_ECO);
        assertFalse(notifications.confirmed(VehicleDriveOutingPolicyState.MODE_UNKNOWN));
        assertFalse(notifications.confirmed(VehicleDriveOutingPolicyState.MODE_ECO));
    }

    @Test
    void stopOrAccOffCancelsPendingMessage() {
        VehicleDriveOutingNotifications notifications = new VehicleDriveOutingNotifications();
        notifications.requested(VehicleDriveOutingPolicyState.MODE_ECO);
        notifications.clear();
        assertFalse(notifications.confirmed(VehicleDriveOutingPolicyState.MODE_ECO));
    }

    @Test
    void expiredRequestCannotLabelAnUnrelatedLaterTransition() throws Exception {
        VehicleDriveOutingNotifications notifications = new VehicleDriveOutingNotifications();
        notifications.requested(VehicleDriveOutingPolicyState.MODE_ECO);
        java.lang.reflect.Field deadline =
                VehicleDriveOutingNotifications.class.getDeclaredField("pendingDeadline");
        deadline.setAccessible(true);
        deadline.setLong(notifications, System.nanoTime() - 1);
        assertFalse(notifications.confirmed(VehicleDriveOutingPolicyState.MODE_ECO));
    }

    @Test
    void queuedTokenSurvivesConfirmationButNotCancellationOrReplacement() {
        VehicleDriveOutingNotifications value = new VehicleDriveOutingNotifications();
        value.requested(1);
        long first = value.enqueue(1);
        assertTrue(first >= 0);
        assertEquals(-1, value.enqueue(1), "duplicate feedback must not enqueue twice");
        assertTrue(value.consume(first, 1));
        assertFalse(value.consume(first, 1));
        value.requested(1);
        long canceled = value.enqueue(1);
        value.clear();
        assertFalse(value.consume(canceled, 1));
        value.requested(1);
        long replaced = value.enqueue(1);
        value.requested(1);
        assertFalse(value.consume(replaced, 1), "same target is still a different request");
    }

    @Test
    void everySupportedModeUsesItsOwnOemLocalizedLabel() {
        assertEquals("drive_mode_eco", VehicleDriveOutingNotifications.modeResource(1));
        assertEquals("drive_mode_comfort", VehicleDriveOutingNotifications.modeResource(2));
        assertEquals("drive_mode_sport", VehicleDriveOutingNotifications.modeResource(3));
        assertEquals("drive_mode_cross_country", VehicleDriveOutingNotifications.modeResource(4));
        assertEquals("drive_mode_individuation", VehicleDriveOutingNotifications.modeResource(5));
        assertEquals("drive_mode_snow", VehicleDriveOutingNotifications.modeResource(6));
        assertNull(VehicleDriveOutingNotifications.modeResource(-1));
    }
}
