package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

final class VehicleDriveOutingMutationTrackerTest {
    @Test
    void firstAxisConfirmationKeepsSecondAxisPendingUntilItsAcknowledgement() {
        Host host = new Host();
        VehicleDriveOutingMutationTracker tracker = new VehicleDriveOutingMutationTracker(host);
        tracker.accept("exit-target", "previous");
        tracker.accept("above-speed", "keep");
        host.acks.put(1L, "confirmed");
        host.tick();
        assertEquals(java.util.Arrays.asList(true), host.results);
        assertNotNull(host.scheduled);
        host.acks.put(2L, "confirmed");
        host.tick();
        assertEquals(java.util.Arrays.asList(true, true), host.results);
        assertNull(host.scheduled);
    }

    @Test
    void asynchronousRejectionCompletesAndStopsPolling() {
        Host host = new Host();
        VehicleDriveOutingMutationTracker tracker = new VehicleDriveOutingMutationTracker(host);
        tracker.accept("exit-target", "previous");
        host.acks.put(1L, "rejected");
        host.tick();
        assertEquals(java.util.Arrays.asList(false), host.results);
        assertNull(host.scheduled);
    }

    @Test
    void lostAcknowledgementExpiresWithoutAnIdleTimer() {
        Host host = new Host();
        VehicleDriveOutingMutationTracker tracker = new VehicleDriveOutingMutationTracker(host);
        tracker.accept("above-speed", "keep");
        host.now = 9_999L;
        host.tick();
        assertTrue(host.results.isEmpty());
        assertNotNull(host.scheduled);
        host.now = 10_000L;
        host.tick();
        assertEquals(java.util.Arrays.asList(false), host.results);
        assertNull(host.scheduled);
    }

    @Test
    void supersededRequestCannotRollBackTheNewerEdit() {
        Host host = new Host();
        VehicleDriveOutingMutationTracker tracker = new VehicleDriveOutingMutationTracker(host);
        tracker.accept("exit-target", "previous");
        tracker.accept("exit-target", "comfort");
        host.acks.put(1L, "rejected");
        host.tick();
        assertTrue(host.results.isEmpty());
        host.acks.put(2L, "confirmed");
        host.tick();
        assertEquals(java.util.Arrays.asList(true), host.results);
        assertNull(host.scheduled);
    }

    @Test
    void stopCancelsPendingAndCapturedTickCannotNotify() {
        Host host = new Host();
        VehicleDriveOutingMutationTracker tracker = new VehicleDriveOutingMutationTracker(host);
        tracker.accept("exit-target", "previous");
        Runnable captured = host.scheduled;
        tracker.close();
        host.acks.put(1L, "rejected");
        captured.run();
        assertTrue(host.results.isEmpty());
        assertNull(host.scheduled);
    }

    @Test
    void confirmationDoesNotHoldTrackerLockAndMayStopTheOwner() {
        Host host = new Host();
        final VehicleDriveOutingMutationTracker tracker =
                new VehicleDriveOutingMutationTracker(host);
        host.onConfirm =
                new Runnable() {
                    @Override
                    public void run() {
                        assertFalse(Thread.holdsLock(tracker));
                        tracker.close();
                    }
                };
        tracker.accept("exit-target", "previous");
        host.acks.put(1L, "confirmed");
        host.tick();
        assertTrue(host.results.isEmpty());
        assertNull(host.scheduled);
    }

    private static final class Host implements VehicleDriveOutingMutationTracker.Host {
        long now;
        long request;
        Runnable scheduled;
        Runnable onConfirm;
        final Map<Long, String> acks = new HashMap<>();
        final List<Boolean> results = new ArrayList<>();

        @Override
        public long now() {
            return now;
        }

        @Override
        public long emit(String key, String value) {
            return ++request;
        }

        @Override
        public String poll(long id) {
            return acks.get(id);
        }

        @Override
        public boolean confirm(String ack) {
            if (onConfirm != null) onConfirm.run();
            return "confirmed".equals(ack);
        }

        @Override
        public void schedule(Runnable action) {
            scheduled = action;
        }

        @Override
        public void cancel(Runnable action) {
            if (scheduled == action) scheduled = null;
        }

        @Override
        public void finished(boolean confirmed) {
            results.add(confirmed);
        }

        void tick() {
            Runnable action = scheduled;
            scheduled = null;
            action.run();
        }
    }
}
