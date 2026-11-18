package ru.voboost.agents.vehicle.drive.forcedev;

import static org.junit.Assert.*;

import com.qinggan.canbus.CanBusManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ru.voboost.agents.*;

/** Structural A9/A11 facts over the shared original UI ABI; Android execution uses SDK28. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "en-rUS")
public final class VehicleDriveForcedEvAndroidIntegrationTest {
    @Test
    public void originalUiAbiDoesNotNeedAConnectedCanManagerOrStateEndpoint() throws Throwable {
        for (int platform : new int[] {9, 11}) {
            try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
                VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
                fixture.start(
                        observer,
                        "vehicle-drive-forced-ev",
                        "com.qinggan.app.vehiclesetting",
                        platform);
                assertEquals(1, fixture.ready);
                assertEquals(0, fixture.failed);
                assertEquals(3, fixture.hooks.size());
                assertFalse(CanBusManager.isConnected);
                assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
                assertEquals(0, fixture.applications);
                observer.stop();
            }
        }
    }

    @Test
    public void failedUnhookRemainsOwnedUntilARepeatedStopSucceeds() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
            fixture.start(observer, "vehicle-drive-forced-ev", "com.qinggan.app.vehiclesetting", 9);
            fixture.failUnhookOnce.add(fixture.hooks.keySet().iterator().next());
            assertThrows(IllegalStateException.class, observer::stop);
            assertFalse(fixture.hooks.isEmpty());
            observer.stop();
            assertTrue(fixture.hooks.isEmpty());
        }
    }
}
