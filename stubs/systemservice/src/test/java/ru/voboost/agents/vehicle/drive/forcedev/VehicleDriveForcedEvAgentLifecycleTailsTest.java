package ru.voboost.agents.vehicle.drive.forcedev;

import static org.junit.Assert.*;

import com.qinggan.canbus.CanBusManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ru.voboost.agents.*;

/** Android-context lifecycle of the input observer, independent of state/CAN readiness. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "en-rUS")
public final class VehicleDriveForcedEvAgentLifecycleTailsTest {
    private static final String SOURCE = "vehicle-drive-forced-ev";
    private static final String UI = "com.qinggan.app.vehiclesetting";

    @Test
    public void wrongHostFailsWithoutCanAndCanBeRestartedOnTheUiHost() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
            fixture.start(observer, SOURCE, "unsupported.process", 9);
            assertEquals(1, fixture.failed);
            assertEquals(0, fixture.ready);
            assertFalse(fixture.details.optString("message").isEmpty());
            observer.stop();
            fixture.start(observer, SOURCE, UI, 9);
            assertEquals(1, fixture.ready);
            assertEquals("input-observer", fixture.details.optString("role"));
            assertEquals(0, fixture.applications);
            assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
            observer.stop();
            assertTrue(fixture.hooks.isEmpty());
        }
    }

    @Test
    public void staleCancellationDoesNotCloseAReplacementObserver() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
            AgentStartHandle prior = fixture.start(observer, SOURCE, UI, 9);
            prior.cancel();
            fixture.start(observer, SOURCE, UI, 9);
            assertFalse(fixture.hooks.isEmpty());
            prior.cancel();
            assertFalse(fixture.hooks.isEmpty());
            observer.stop();
            observer.stop();
            assertTrue(fixture.hooks.isEmpty());
        }
    }

    @Test
    public void fatalPartialInstallCleanupIsNotConvertedIntoAnOrdinaryFailure() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            java.lang.reflect.Method write =
                    CanBusManager.class.getMethod(
                            "setVehicleState", com.qinggan.canbus.VehicleState.class, int.class);
            fixture.failHookOnce.add(
                    com.qinggan.bus.QGBus.class.getMethod(
                            "publish", com.qinggan.bus.QGBusEvent.class));
            fixture.fatalUnhookOnce.add(write);
            VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
            ThreadDeath fatal =
                    assertThrows(ThreadDeath.class, () -> fixture.start(observer, SOURCE, UI, 9));
            assertEquals(1, fatal.getSuppressed().length);
            assertTrue(fixture.hooks.containsKey(write));
            observer.stop();
            assertTrue(fixture.hooks.isEmpty());
        }
    }
}
