package ru.voboost.agents.vehicle.drive.pedestrianwarning;

import static org.junit.Assert.*;

import java.lang.reflect.Method;

import com.qinggan.app.vehiclesetting.fragments.safetymaintenance.SafetyMaintenanceFragment;
import com.qinggan.canbus.CanBusManager;
import com.qinggan.canbus.DFVehicleState;
import com.qinggan.canbus.VehicleState;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ru.voboost.agents.*;

/** Original A9/A11 switch ABI with actual Android context; native control stays outside Java. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "en-rUS")
public final class VehicleDrivePedestrianWarningAndroidIntegrationTest {
    @Test
    public void soundOffAndOnBecomeOppositeRestorationPermissions() throws Throwable {
        for (int platform : new int[] {9, 11}) {
            try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
                VehicleDrivePedestrianWarningAgent observer =
                        new VehicleDrivePedestrianWarningAgent();
                fixture.start(
                        observer,
                        "vehicle-drive-pedestrian-warning",
                        "com.qinggan.app.vehiclesetting",
                        platform);
                assertEquals(1, fixture.ready);
                assertEquals(0, fixture.failed);
                assertEquals(1, fixture.hooks.size());
                SafetyMaintenanceFragment fragment = new SafetyMaintenanceFragment();
                Method click =
                        SafetyMaintenanceFragment.class.getMethod(
                                "onHintSwitchClick", VehicleState.class, int.class);
                fixture.invoke(click, fragment, DFVehicleState.HUM_VSP_FUNCTION_SW, 1);
                fixture.invoke(click, fragment, DFVehicleState.HUM_VSP_FUNCTION_SW, 2);
                assertEquals(0, fragment.originalCalls);
                assertEquals(2, fixture.captured.size());
                assertTrue(fixture.captured.get(0).endsWith("/intent:on"));
                assertTrue(fixture.captured.get(1).endsWith("/intent:off"));
                assertEquals(0, fixture.applications);
                assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
                observer.stop();
                assertTrue(fixture.hooks.isEmpty());
            }
        }
    }

    @Test
    public void unrelatedStateAndUnknownScalarKeepTheirOriginalHandler() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            VehicleDrivePedestrianWarningAgent observer = new VehicleDrivePedestrianWarningAgent();
            fixture.start(
                    observer,
                    "vehicle-drive-pedestrian-warning",
                    "com.qinggan.app.vehiclesetting",
                    9);
            SafetyMaintenanceFragment fragment = new SafetyMaintenanceFragment();
            Method click =
                    SafetyMaintenanceFragment.class.getMethod(
                            "onHintSwitchClick", VehicleState.class, int.class);
            fixture.invoke(click, fragment, DFVehicleState.DRIVING_MODE_SET, 1);
            fixture.invoke(click, fragment, DFVehicleState.HUM_VSP_FUNCTION_SW, 0);
            assertTrue(fixture.captured.isEmpty());
            assertEquals(2, fragment.originalCalls);
            observer.stop();
        }
    }
}
