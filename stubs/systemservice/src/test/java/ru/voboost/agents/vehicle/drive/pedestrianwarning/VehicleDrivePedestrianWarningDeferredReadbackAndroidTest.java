package ru.voboost.agents.vehicle.drive.pedestrianwarning;

import static org.junit.Assert.*;

import com.qinggan.app.vehiclesetting.fragments.safetymaintenance.SafetyMaintenanceFragment;
import com.qinggan.canbus.CanBusManager;
import com.qinggan.canbus.DFVehicleState;
import com.qinggan.canbus.VehicleState;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ru.voboost.agents.*;

/** Missing durability/readback is not converted into Java fallback or a false applied report. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "en-rUS")
public final class VehicleDrivePedestrianWarningDeferredReadbackAndroidTest {
    @Test
    public void pendingChoiceSurvivesLogicalObserverCloseWithoutAckPolling() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            VehicleDrivePedestrianWarningAgent observer = new VehicleDrivePedestrianWarningAgent();
            fixture.start(
                    observer,
                    "vehicle-drive-pedestrian-warning",
                    "com.qinggan.app.vehiclesetting",
                    9);
            fixture.invoke(
                    SafetyMaintenanceFragment.class.getMethod(
                            "onHintSwitchClick", VehicleState.class, int.class),
                    new SafetyMaintenanceFragment(),
                    DFVehicleState.HUM_VSP_FUNCTION_SW,
                    1);
            observer.stop();
            assertEquals(1, fixture.captured.size());
            assertEquals(0, fixture.ackPolls);
            assertEquals(0, fixture.applications);
            assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
        }
    }

    @Test
    public void unavailableLaneReportsSoundFeatureAndNeverWritesCan() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            fixture.accepting = false;
            VehicleDrivePedestrianWarningAgent observer = new VehicleDrivePedestrianWarningAgent();
            fixture.start(
                    observer,
                    "vehicle-drive-pedestrian-warning",
                    "com.qinggan.app.vehiclesetting",
                    9);
            SafetyMaintenanceFragment fragment = new SafetyMaintenanceFragment();
            fixture.invoke(
                    SafetyMaintenanceFragment.class.getMethod(
                            "onHintSwitchClick", VehicleState.class, int.class),
                    fragment,
                    DFVehicleState.HUM_VSP_FUNCTION_SW,
                    2);
            assertTrue(fixture.captured.isEmpty());
            assertEquals(0, fragment.originalCalls);
            assertEquals(1, fixture.notices.size());
            assertFalse(fixture.notices.get(0).contains("unavailable"));
            assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
            observer.stop();
        }
    }
}
