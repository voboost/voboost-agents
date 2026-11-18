package ru.voboost.agents.vehicle.drive.forcedev;

import static org.junit.Assert.*;

import com.qinggan.bus.QGBus;
import com.qinggan.bus.QGBusEvent;
import com.qinggan.canbus.CanBusManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ru.voboost.agents.*;

/** Pending input is not durability or ECU readback; the Java callback never polls for either. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "en-rUS")
public final class VehicleDriveForcedEvDeferredReadbackAndroidTest {
    @Test
    public void acceptedOnIsHandedOffWithoutJavaReadbackOrApplicationClaim() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
            fixture.start(observer, "vehicle-drive-forced-ev", "com.qinggan.app.vehiclesetting", 9);
            QGBusEvent event = new QGBusEvent();
            event.mEventType = "notify_force_ev_open";
            QGBus bus = new QGBus();
            fixture.invoke(QGBus.class.getMethod("publish", QGBusEvent.class), bus, event);
            assertEquals(0, bus.originalCalls);
            assertEquals(1, fixture.captured.size());
            assertEquals(0, fixture.ackPolls);
            assertEquals(0, fixture.applications);
            QGBusEvent unrelated = new QGBusEvent();
            unrelated.mEventType = "ordinary_oem_event";
            fixture.invoke(QGBus.class.getMethod("publish", QGBusEvent.class), bus, unrelated);
            assertEquals(1, bus.originalCalls);
            assertEquals(1, fixture.captured.size());
            assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
            observer.stop();
            assertEquals(1, fixture.captured.size());
        }
    }

    @Test
    public void unavailableOwnedLaneReportsTheFeatureWithoutAnOemFallback() throws Throwable {
        try (AgentVehicleInputFixture fixture = new AgentVehicleInputFixture()) {
            fixture.accepting = false;
            VehicleDriveForcedEvAgent observer = new VehicleDriveForcedEvAgent();
            fixture.start(observer, "vehicle-drive-forced-ev", "com.qinggan.app.vehiclesetting", 9);
            QGBusEvent event = new QGBusEvent();
            event.mEventType = "notify_force_ev_open";
            QGBus bus = new QGBus();
            fixture.invoke(QGBus.class.getMethod("publish", QGBusEvent.class), bus, event);
            assertEquals(0, bus.originalCalls);
            assertTrue(fixture.captured.isEmpty());
            assertEquals(1, fixture.notices.size());
            assertTrue(fixture.notices.get(0).contains("Forced EV"));
            assertEquals(0, CanBusManager.setVehicleStateInvocationCount());
            observer.stop();
        }
    }
}
