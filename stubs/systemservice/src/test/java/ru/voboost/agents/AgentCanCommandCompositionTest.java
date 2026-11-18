package ru.voboost.agents;

import static org.junit.Assert.*;

import com.qinggan.canbus.service.protocol.dongfeng.DongfengCanBusComponentImpl;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ru.voboost.agents.vehicle.drive.forcedev.VehicleDriveForcedEvAgent;
import ru.voboost.agents.vehicle.drive.pedestrianwarning.VehicleDrivePedestrianWarningAgent;

/** Canonical composition selects transport without inventing an OEM component or applied state. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "en-rUS")
public final class AgentCanCommandCompositionTest {
    @Test
    public void missingServiceInstanceIsTransportOnlyForBothSourcesAndPlatformFacts()
            throws Throwable {
        for (int platform : new int[] {9, 11})
            for (boolean fev : new boolean[] {false, true}) {
                try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
                    AgentAsync agent =
                            fev
                                    ? new VehicleDriveForcedEvAgent()
                                    : new VehicleDrivePedestrianWarningAgent();
                    DongfengCanBusComponentImpl.writes = 0;
                    org.robolectric.shadows.ShadowProcess.setPid(12345);
                    fixture.start(
                            agent,
                            fev ? "vehicle-drive-forced-ev" : "vehicle-drive-pedestrian-warning",
                            "com.qinggan.canbus.service",
                            platform);
                    assertEquals(String.valueOf(fixture.details), 1, fixture.ready);
                    assertEquals(0, fixture.failed);
                    assertEquals("command-transport", fixture.details.getString("role"));
                    assertEquals(0, fixture.applications);
                    assertTrue(fixture.hooks.isEmpty());
                    assertTrue(fixture.captured.isEmpty());
                    agent.stop();
                    assertEquals(0, DongfengCanBusComponentImpl.writes);
                }
            }
    }

    @Test
    public void unsupportedNativeProfilesLeaveTheOriginalUiHandlerUntouched() throws Throwable {
        for (String chip : new String[] {"8155", "nxp"}) {
            for (String vehicle : new String[] {"free", "dreamer"}) {
                if (chip.equals("8155") && vehicle.equals("free")) continue;
                for (boolean fev : new boolean[] {false, true}) {
                    try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
                        fixture.facts =
                                AgentRuntimeFacts.known(chip, vehicle, 9, "hybrid", "china");
                        AgentAsync agent =
                                fev
                                        ? new VehicleDriveForcedEvAgent()
                                        : new VehicleDrivePedestrianWarningAgent();
                        fixture.start(
                                agent,
                                fev
                                        ? "vehicle-drive-forced-ev"
                                        : "vehicle-drive-pedestrian-warning",
                                "com.qinggan.app.vehiclesetting",
                                9);
                        assertEquals(0, fixture.ready);
                        assertEquals(1, fixture.failed);
                        assertEquals(
                                "native-controller-unavailable",
                                fixture.details.getString("reason"));
                        assertTrue(fixture.hooks.isEmpty());
                        assertTrue(fixture.captured.isEmpty());
                        assertEquals(0, fixture.applications);
                        com.qinggan.app.vehiclesetting.fragments.safetymaintenance
                                        .SafetyMaintenanceFragment
                                fragment =
                                        new com.qinggan.app.vehiclesetting.fragments
                                                .safetymaintenance.SafetyMaintenanceFragment();
                        fragment.onHintSwitchClick(
                                com.qinggan.canbus.DFVehicleState.HUM_VSP_FUNCTION_SW, 1);
                        assertEquals(1, fragment.originalCalls);
                        agent.stop();
                    }
                }
            }
        }
    }
}
