package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class VehicleDriveOutingPolicyStateTest {
    @Test
    void unavailableReadPreservesHistoryButDoesNotSurviveAccOrConfirmedUnsupportedMode() {
        VehicleDriveOutingPolicyState state = readyState(VehicleDriveOutingPolicyState.MODE_ECO);
        state.onModeReadUnavailable();
        assertEquals(VehicleDriveOutingPolicyState.MODE_ECO, state.previousMode());
        assertOem(state.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING));
        assertOem(state.decide(keep(), VehicleDriveOutingPolicyState.MODE_OUTING));
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        assertEquals(
                VehicleDriveOutingPolicyState.MODE_ECO,
                state.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING).targetMode);
        state.onModeReadUnavailable();
        state.onAccState(0);
        state.onAccState(1);
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        assertOem(state.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING));
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_ECO);
        state.onModeReadUnavailable();
        state.onConfirmedMode(99);
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        assertOem(state.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING));
    }

    @Test
    void staleAccSnapshotCannotReplaceNewFeedbackOrCrossAccSessions() {
        VehicleDriveOutingPolicyState state = new VehicleDriveOutingPolicyState();
        state.start(1, false);
        long first = state.onAccState(1);
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_PERF);
        state.onAccSnapshot(first, VehicleDriveOutingPolicyState.MODE_ECO);
        assertEquals(VehicleDriveOutingPolicyState.MODE_PERF, state.previousMode());
        state.onAccState(0);
        long second = state.onAccState(1);
        state.onAccSnapshot(first, VehicleDriveOutingPolicyState.MODE_ECO);
        assertEquals(VehicleDriveOutingPolicyState.MODE_UNKNOWN, state.previousMode());
        state.onModeReadUnavailable();
        state.onAccSnapshot(second, VehicleDriveOutingPolicyState.MODE_ECO);
        assertEquals(VehicleDriveOutingPolicyState.MODE_UNKNOWN, state.previousMode());
    }

    @Test
    void staleReadAndFailureCannotChangeNewAccSession() {
        VehicleDriveOutingPolicyState state = new VehicleDriveOutingPolicyState();
        state.start(1, true);
        long oldRead = state.beginModeRead();
        state.onAccState(0);
        long snapshot = state.onAccState(1);
        state.onAccSnapshot(snapshot, VehicleDriveOutingPolicyState.MODE_PERF);
        state.completeModeRead(oldRead, VehicleDriveOutingPolicyState.MODE_ECO);
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        state.failModeRead(oldRead);
        assertEquals(
                VehicleDriveOutingPolicyState.MODE_PERF,
                state.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING).targetMode);
    }

    @Test
    void newerReadOwnsObservationRegardlessOfCompletionOrder() {
        VehicleDriveOutingPolicyState state = new VehicleDriveOutingPolicyState();
        state.start(1, true);
        long oldRead = state.beginModeRead();
        long newRead = state.beginModeRead();
        state.completeModeRead(newRead, VehicleDriveOutingPolicyState.MODE_PERF);
        state.completeModeRead(oldRead, VehicleDriveOutingPolicyState.MODE_ECO);
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        state.failModeRead(oldRead);
        assertEquals(
                VehicleDriveOutingPolicyState.MODE_PERF,
                state.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING).targetMode);
    }

    @Test
    void restoresConfirmedPreviousModeInSameAccGeneration() {
        VehicleDriveOutingPolicyState state = readyState(VehicleDriveOutingPolicyState.MODE_PERF);
        VehicleDriveOutingPolicyState.Decision decision =
                state.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING);
        assertEquals(VehicleDriveOutingPolicyState.Action.RESTORE_PREVIOUS, decision.action);
        assertEquals(VehicleDriveOutingPolicyState.MODE_PERF, decision.targetMode);
    }

    @Test
    void keepWinsIndependentlyOfExitTarget() {
        VehicleDriveOutingPolicyState state = readyState(VehicleDriveOutingPolicyState.MODE_ECO);
        VehicleDriveOutingPolicyState.Decision decision =
                state.decide(
                        VehicleDriveOutingPolicyConfig.parse(
                                "{\"exit-target\":\"previous\",\"above-speed\":\"keep\"}"),
                        VehicleDriveOutingPolicyState.MODE_OUTING);
        assertEquals(VehicleDriveOutingPolicyState.Action.KEEP_OUTING, decision.action);
        assertEquals(VehicleDriveOutingPolicyState.MODE_OUTING, decision.targetMode);
    }

    @Test
    void absentInvalidAndStalePreviousModePassThroughToComfort() {
        VehicleDriveOutingPolicyState absent = new VehicleDriveOutingPolicyState();
        absent.start(4, true);
        absent.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        assertOem(absent.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING));

        VehicleDriveOutingPolicyState invalid = readyState(VehicleDriveOutingPolicyState.MODE_SNOW);
        invalid.onConfirmedMode(99);
        invalid.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        assertOem(invalid.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING));

        VehicleDriveOutingPolicyState stale =
                readyState(VehicleDriveOutingPolicyState.MODE_INDIVIDUAL);
        stale.onAccState(0);
        stale.onAccState(1);
        stale.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        assertOem(stale.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING));
    }

    @Test
    void lifecycleRestartInvalidatesPreviousMode() {
        VehicleDriveOutingPolicyState state = readyState(VehicleDriveOutingPolicyState.MODE_ECO);
        state.stop();
        state.start(8, true);
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        assertOem(state.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_OUTING));
        assertEquals(8, state.lifecycleGeneration());
    }

    @Test
    void manualExitOrUnconfirmedLiveStatePassesThrough() {
        VehicleDriveOutingPolicyState state = readyState(VehicleDriveOutingPolicyState.MODE_PERF);
        assertOem(state.decide(previousExit(), VehicleDriveOutingPolicyState.MODE_COMFORT));
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_ECO);
        assertOem(state.decide(keep(), VehicleDriveOutingPolicyState.MODE_OUTING));
    }

    private static VehicleDriveOutingPolicyState readyState(int previousMode) {
        VehicleDriveOutingPolicyState state = new VehicleDriveOutingPolicyState();
        state.start(7, true);
        state.onConfirmedMode(previousMode);
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        return state;
    }

    private static VehicleDriveOutingPolicyConfig previousExit() {
        return VehicleDriveOutingPolicyConfig.parse(
                "{\"exit-target\":\"previous\",\"above-speed\":\"exit\"}");
    }

    private static VehicleDriveOutingPolicyConfig keep() {
        return VehicleDriveOutingPolicyConfig.parse(
                "{\"exit-target\":\"comfort\",\"above-speed\":\"keep\"}");
    }

    private static void assertOem(VehicleDriveOutingPolicyState.Decision decision) {
        assertEquals(VehicleDriveOutingPolicyState.Action.OEM, decision.action);
        assertEquals(VehicleDriveOutingPolicyState.MODE_COMFORT, decision.targetMode);
    }
}
