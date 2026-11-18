package ru.voboost.agents.vehicle.drive.forcedev;

import static org.junit.Assert.*;

import java.lang.reflect.Method;

import com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceFragment;
import com.qinggan.bus.QGBus;
import com.qinggan.bus.QGBusEvent;
import com.qinggan.canbus.CanBusManager;
import com.qinggan.canbus.DFVehicleState;
import com.qinggan.canbus.VehicleState;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ru.voboost.agents.*;

/** Input ordering belongs to the owned lane; Java teardown cannot revoke an accepted choice. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "en-rUS")
public final class VehicleDriveForcedEvStickyIntentAndroidTest {
    @Test
    public void onThenOffRemainOrderedAndOrdinarySettersDoNotBecomeInput() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
            fixture.start(observer, "vehicle-drive-forced-ev", "com.qinggan.app.vehiclesetting", 9);
            CanBusManager.markConnected();
            Method setter =
                    CanBusManager.class.getMethod("setVehicleState", VehicleState.class, int.class);
            fixture.invoke(setter, CanBusManager.getInstance(), DFVehicleState.IVI_SOC_MODESET, 2);
            assertTrue(fixture.captured.isEmpty());
            QGBusEvent event = new QGBusEvent();
            event.mEventType = "notify_force_ev_open";
            fixture.invoke(QGBus.class.getMethod("publish", QGBusEvent.class), new QGBus(), event);
            DrivePreferenceFragment fragment = new DrivePreferenceFragment();
            fragment.originalAction =
                    () -> {
                        try {
                            fixture.invoke(
                                    setter,
                                    CanBusManager.getInstance(),
                                    DFVehicleState.IVI_SOC_MODESET,
                                    2);
                        } catch (Throwable failure) {
                            throw new AssertionError(failure);
                        }
                    };
            fixture.invoke(
                    DrivePreferenceFragment.class.getMethod(
                            "onHintSwitchClick", VehicleState.class, int.class),
                    fragment,
                    DFVehicleState.IVI_SOC_MODESET,
                    2);
            assertEquals(2, fixture.captured.size());
            assertTrue(fixture.captured.get(0).endsWith("/intent:on"));
            assertTrue(fixture.captured.get(1).endsWith("/intent:off"));
            assertEquals(1, CanBusManager.setVehicleStateInvocationCount());
            observer.stop();
            assertEquals(2, fixture.captured.size());
            assertTrue(fixture.hooks.isEmpty());
        }
    }

    @Test
    public void ordinaryDriveModeClickDoesNotEraseAcceptedIntent() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
            fixture.start(observer, "vehicle-drive-forced-ev", "com.qinggan.app.vehiclesetting", 9);
            DrivePreferenceFragment fragment = new DrivePreferenceFragment();
            fixture.invoke(
                    DrivePreferenceFragment.class.getMethod(
                            "onHintSwitchClick", VehicleState.class, int.class),
                    fragment,
                    DFVehicleState.DRIVING_MODE_SET,
                    3);
            assertTrue(fixture.captured.isEmpty());
            assertEquals(1, fragment.originalCalls);
            observer.stop();
        }
    }

    @Test
    public void enteredOffCallbackKeepsFailedSetterCleanupOwnedForRepeatedStop() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            CanBusManager.markConnected();
            VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
            fixture.start(observer, "vehicle-drive-forced-ev", "com.qinggan.app.vehiclesetting", 9);
            Method setter =
                    CanBusManager.class.getMethod("setVehicleState", VehicleState.class, int.class);
            DrivePreferenceFragment fragment = new DrivePreferenceFragment();
            fragment.originalAction =
                    () -> {
                        assertThrows(IllegalStateException.class, observer::stop);
                        assertTrue(fixture.hooks.containsKey(setter));
                        fixture.failUnhookOnce.add(setter);
                        try {
                            fixture.invoke(
                                    setter,
                                    CanBusManager.getInstance(),
                                    DFVehicleState.IVI_SOC_MODESET,
                                    2);
                        } catch (Throwable failure) {
                            throw new AssertionError(failure);
                        }
                    };
            fixture.invoke(
                    DrivePreferenceFragment.class.getMethod(
                            "onHintSwitchClick", VehicleState.class, int.class),
                    fragment,
                    DFVehicleState.IVI_SOC_MODESET,
                    2);
            assertTrue(fixture.hooks.containsKey(setter));
            assertEquals(1, fixture.captured.size());
            assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
            observer.stop();
            assertTrue(fixture.hooks.isEmpty());
        }
    }
}
