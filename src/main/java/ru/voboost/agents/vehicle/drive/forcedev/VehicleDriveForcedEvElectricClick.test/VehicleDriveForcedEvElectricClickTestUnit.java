package ru.voboost.agents.vehicle.drive.forcedev;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class VehicleDriveForcedEvElectricClickTestUnit {
    private final List<String> calls = new ArrayList<>();
    private final VehicleDriveForcedEvElectricClick session =
            new VehicleDriveForcedEvElectricClick(
                    new VehicleDriveForcedEvElectricClick.Owner() {
                        public long request() {
                            calls.add("request");
                            return 12;
                        }

                        public void poll(long id) {
                            calls.add("poll:" + id);
                        }

                        public void cancel(long id) {
                            calls.add("cancel:" + id);
                        }
                    },
                    new VehicleDriveForcedEvElectricClick.Effects() {
                        public void replayElectric() {
                            calls.add("electric");
                        }

                        public void projectPending() {
                            calls.add("project");
                        }

                        public void readback() {
                            calls.add("readback");
                        }

                        public void replayNewer() {
                            calls.add("newer");
                        }
                    });

    @Test
    void notSubmittedReplaysOnce() {
        session.start();
        session.poll();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.NOT_SUBMITTED);
        session.result(12, VehicleDriveForcedEvElectricClick.Result.NOT_SUBMITTED);
        assertEquals(Arrays.asList("request", "poll:12", "electric"), calls);
    }

    @Test
    void acceptedProjectsUntilReadbackTimeout() {
        session.start();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.ACCEPTED);
        session.timeout(12);
        session.timeout(12);
        assertEquals(Arrays.asList("request", "project", "readback"), calls);
    }

    @Test
    void unknownNeverReplaysElectric() {
        session.start();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.UNKNOWN);
        session.timeout(12);
        assertEquals(Arrays.asList("request", "readback", "readback"), calls);
    }

    @Test
    void newerCancelsAndFencesLateResults() {
        session.start();
        session.newer();
        session.newer();
        session.result(99, VehicleDriveForcedEvElectricClick.Result.ACCEPTED);
        session.result(12, VehicleDriveForcedEvElectricClick.Result.ACCEPTED);
        session.result(12, VehicleDriveForcedEvElectricClick.Result.NOT_SUBMITTED);
        assertEquals(Arrays.asList("request", "cancel:12", "newer"), calls);
    }

    @Test
    void unknownAfterNewerDoesNotProjectOrReplayUntilTerminal() {
        session.start();
        session.newer();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.UNKNOWN);
        session.timeout(12);
        assertEquals(Arrays.asList("request", "cancel:12"), calls);
        session.result(12, VehicleDriveForcedEvElectricClick.Result.NOT_SUBMITTED);
        assertEquals(Arrays.asList("request", "cancel:12", "newer"), calls);
    }

    @Test
    void drainedUncertainResultReleasesNewerWithoutReplayingElectric() {
        session.start();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.UNKNOWN);
        session.newer();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.DRAINING);
        session.result(12, VehicleDriveForcedEvElectricClick.Result.DRAINED);
        session.result(12, VehicleDriveForcedEvElectricClick.Result.ACCEPTED);
        assertEquals(Arrays.asList("request", "readback", "cancel:12", "newer"), calls);
    }

    @Test
    void drainedUncertainGestureEndsWithReadbackAndAllowsNextGesture() {
        session.start();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.DRAINED);
        session.poll();
        session.start();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.NOT_SUBMITTED);
        assertEquals(Arrays.asList("request", "readback", "request", "electric"), calls);
    }

    @Test
    void nextCycleDoesNotReplayPreviousNewerChoice() {
        session.start();
        session.newer();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.ACCEPTED);
        session.start();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.ACCEPTED);
        assertEquals(Arrays.asList("request", "cancel:12", "newer", "request", "project"), calls);
    }

    @Test
    void unrelatedTimeoutCannotRollBackPendingProjection() {
        session.start();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.ACCEPTED);
        session.timeout(99);
        assertEquals(Arrays.asList("request", "project"), calls);
    }

    @Test
    void closeCancelsAndIgnoresLateResults() {
        session.start();
        session.close();
        session.close();
        session.result(12, VehicleDriveForcedEvElectricClick.Result.ACCEPTED);
        session.poll();
        assertEquals(Arrays.asList("request", "cancel:12"), calls);
    }
}
