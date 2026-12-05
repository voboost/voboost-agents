package ru.voboost.agents.vehicle.drive.forcedev;

import static org.junit.Assert.*;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import android.os.Bundle;

import com.qinggan.app.vehiclesetting.accountdata.VehicleMemoryManager;
import com.qinggan.app.vehiclesetting.accountdata.VehicleSettingBean;
import com.qinggan.canbus.CanBusManager;
import com.qinggan.canbus.VehicleState;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractBindingFixtures;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentInputHookFixture;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class VehicleDriveForcedEvMemoryTest {
    private static final String SOURCE = "vehicle-drive-forced-ev";
    private static final String KEY = "IVI_SOC_MODESET";
    public static final VehicleState STATE = VehicleState.IVI_SOC_MODESET;
    public static final int OFF = 2;

    private String lastAttempt;
    private boolean accept;

    public static final class Ui {
        int clicks;
        int publishes;

        public void click(VehicleState state, int value) {
            clicks++;
        }

        public void publish(OpenEvent event) {
            publishes++;
        }
    }

    public static final class OpenEvent {
        public String type() {
            return "notify_force_ev_open";
        }
    }

    @After
    public void resetBridge() {
        AgentEvents.installNativeBridge(null);
    }

    @Test
    public void rejectedSettingsOffBlocksLateProfileRewriteUntilLocalOnIsConfirmed()
            throws Throwable {
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    public void emit(long id, String source, String type, String payload) {
                        fail("intent must use the owned lane");
                    }

                    public String takeMutationAck(long id) {
                        return null;
                    }

                    public boolean submitOwnedIntent(
                            long id, String source, String type, String payload) {
                        assertEquals(SOURCE, source);
                        assertEquals("option", type);
                        lastAttempt = payload;
                        return accept;
                    }
                });
        AgentInputHookFixture hooks = new AgentInputHookFixture();
        CanBusManager bus = new CanBusManager();
        Method write =
                CanBusManager.class.getMethod(
                        "setVehicleAndAirConditionBundleState", Bundle.class, Bundle.class);
        Method sync =
                VehicleMemoryManager.class.getDeclaredMethod(
                        "syncCacheToCan", VehicleSettingBean.class, boolean.class);
        VehicleMemoryManager memory =
                new VehicleMemoryManager(
                        bus,
                        (climate, vehicle) -> {
                            try {
                                return (Integer) hooks.invoke(write, bus, climate, vehicle);
                            } catch (Throwable failure) {
                                throw new AssertionError(failure);
                            }
                        });
        VehicleSettingBean profile = new VehicleSettingBean();
        profile.socMode = 2;
        Ui ui = new Ui();
        Method click = Ui.class.getMethod("click", VehicleState.class, int.class);
        Method publish = Ui.class.getMethod("publish", OpenEvent.class);
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put("intent-state", getClass().getField("STATE"));
        handles.put("intent-off-value", getClass().getField("OFF"));
        handles.put("intent-click", click);
        handles.put("event-publish", publish);
        handles.put("event-type-get", OpenEvent.class.getMethod("type"));

        AgentContractBinding binding =
                AgentContractBindingFixtures.binding("free-ui-intent-v1", handles);
        try (VehicleDriveForcedEvIntentSession session =
                new VehicleDriveForcedEvIntentSession(hooks.context(SOURCE), binding)) {
            session.confirmed(savedOn());
            session.install();
            hooks.invoke(sync, memory, profile, true);
            assertEquals(5, bus.lastVehicleCommand.getInt(KEY));
            assertEquals(2, memory.encoded.getInt(KEY));
            assertEquals(41, bus.lastVehicleCommand.getInt("neighbor"));
            hooks.invoke(write, bus, null, memory.encoded);
            assertEquals(2, bus.lastVehicleCommand.getInt(KEY));

            accept = true;
            hooks.invoke(publish, ui, new OpenEvent());
            accept = false;
            hooks.invoke(click, ui, STATE, OFF);
            assertEquals(1, ui.clicks);
            assertEquals(SOURCE + "/intent:off", lastAttempt);
            hooks.invoke(sync, memory, profile, true);
            assertEquals(
                    "a rejected OFF must preserve Electric in the profile bundle",
                    2,
                    bus.lastVehicleCommand.getInt(KEY));
            assertSame(memory.encoded, bus.lastVehicleCommand);

            session.confirmed(savedOn());
            hooks.invoke(sync, memory, profile, true);
            assertEquals(2, bus.lastVehicleCommand.getInt(KEY));

            hooks.invoke(publish, ui, new OpenEvent());
            assertEquals(2, ui.publishes);
            assertEquals(SOURCE + "/intent:on", lastAttempt);
            session.confirmed(savedOn());
            hooks.invoke(sync, memory, profile, true);
            assertEquals(2, bus.lastVehicleCommand.getInt(KEY));

            accept = true;
            hooks.invoke(publish, ui, new OpenEvent());
            hooks.invoke(sync, memory, profile, true);
            assertEquals(2, bus.lastVehicleCommand.getInt(KEY));
            session.confirmed(savedOn());
            hooks.invoke(sync, memory, profile, true);
            assertEquals(5, bus.lastVehicleCommand.getInt(KEY));
        } finally {
            binding.close();
        }
        assertTrue(hooks.hooks.isEmpty());
    }

    private static AgentConfig savedOn() throws JSONException {
        return new AgentConfig(new JSONObject().put("intent", "on"), true);
    }
}
