package ru.voboost.agents.vehicle.drive.forcedev;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.*;

public class VehicleDriveForcedEvIntentSessionTestUnit {
    private static final String SOURCE = "vehicle-drive-forced-ev";
    public static final Object STATE = new Object();
    public static final int OFF = 2;
    private final List<String> captured = new ArrayList<>();
    private boolean accepted = true;

    public static final class Event {
        final String type;

        Event(String type) {
            this.type = type;
        }

        public String getEventType() {
            return type;
        }
    }

    public static final class Ui {
        int publishes;
        int writes;
        Runnable clickBody;

        public void click(Object state, int value) {
            if (clickBody != null) clickBody.run();
        }

        public int write(Object state, int value) {
            writes++;
            return 0;
        }

        public void publish(Event event) {
            publishes++;
        }
    }

    public static final int FORCE = 5;

    public static boolean family() {
        return true;
    }

    public static final class Drawer {
        public int mState = 4;
        int sent;

        public void hold(boolean show) {}

        public boolean write(Object state, int value) {
            sent = value;
            return true;
        }
    }

    @Test
    void cycleRewritesBeforeOriginalAndExplicitOffWins() throws Throwable {
        bridge();
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        Method write = Drawer.class.getMethod("write", Object.class, int.class);
        AgentContractBinding binding = drawerBinding();
        VehicleDriveForcedEvIntentSession session =
                new VehicleDriveForcedEvIntentSession(fixture.context(SOURCE), binding);
        session.install();
        Drawer drawer = new Drawer();
        session.confirmed(new AgentConfig(new org.json.JSONObject().put("intent", "on"), true));
        fixture.invoke(write, drawer, STATE, 2);
        assertEquals(5, drawer.sent);
        fixture.invoke(write, drawer, new Object(), 2);
        assertEquals(2, drawer.sent);
        fixture.invoke(write, drawer, STATE, 3);
        assertEquals(3, drawer.sent);
        drawer.mState = 5;
        fixture.invoke(Drawer.class.getMethod("hold", boolean.class), drawer, false);
        fixture.invoke(write, drawer, STATE, 2);
        assertEquals(5, drawer.sent, "ordinary cycling must preserve saved ON");
        fixture.invoke(Drawer.class.getMethod("hold", boolean.class), drawer, true);
        fixture.invoke(write, drawer, STATE, 2);
        assertEquals(2, drawer.sent, "pending explicit OFF must win before acknowledgement");
        for (String intent : new String[] {"off", "observe"}) {
            session.confirmed(
                    new AgentConfig(new org.json.JSONObject().put("intent", intent), true));
            fixture.invoke(write, drawer, STATE, 2);
            assertEquals(2, drawer.sent);
        }
        session.close();
        assertTrue(fixture.hooks.isEmpty());
        binding.close();
    }

    @Test
    void rejectedDrawerOffBlocksCycleUntilNewSavedOnOrRebind() throws Throwable {
        bridge();
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        Drawer drawer = new Drawer();
        drawer.mState = 5;
        Method write = Drawer.class.getMethod("write", Object.class, int.class);
        Method hold = Drawer.class.getMethod("hold", boolean.class);
        AgentConfig savedOn = config("on");
        AgentContractBinding binding = drawerBinding();
        try (VehicleDriveForcedEvIntentSession session =
                new VehicleDriveForcedEvIntentSession(fixture.context(SOURCE), binding)) {
            session.install();
            session.confirmed(savedOn);
            fixture.invoke(write, drawer, STATE, 2);
            assertEquals(5, drawer.sent);

            accepted = false;
            fixture.invoke(hold, drawer, true);
            assertTrue(captured.isEmpty());
            fixture.invoke(write, drawer, STATE, 2);
            assertEquals(2, drawer.sent, "rejected explicit OFF must prevent restoration");

            session.confirmed(config("on"));
            fixture.invoke(write, drawer, STATE, 2);
            assertEquals(2, drawer.sent, "a repeated saved ON can come from an unrelated update");

            session.confirmed(config("off"));
            fixture.invoke(write, drawer, STATE, 2);
            assertEquals(2, drawer.sent);
            session.confirmed(config("on"));
            fixture.invoke(write, drawer, STATE, 2);
            assertEquals(5, drawer.sent, "a transition to a new saved ON permits restoration");

            fixture.invoke(hold, drawer, true);
            fixture.invoke(write, drawer, STATE, 2);
            assertEquals(2, drawer.sent);
        } finally {
            binding.close();
        }
        AgentContractBinding rebound = drawerBinding();
        try (VehicleDriveForcedEvIntentSession replacement =
                new VehicleDriveForcedEvIntentSession(fixture.context(SOURCE), rebound)) {
            replacement.install();
            replacement.confirmed(savedOn);
            fixture.invoke(write, drawer, STATE, 2);
            assertEquals(5, drawer.sent, "a fresh binding uses its own saved configuration");
        } finally {
            rebound.close();
        }
    }

    private static AgentConfig config(String intent) {
        return new AgentConfig(new org.json.JSONObject().put("intent", intent), true);
    }

    private AgentContractBinding drawerBinding() throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put("intent-click", Drawer.class.getMethod("hold", boolean.class));
        handles.put("intent-drawer-state", Drawer.class.getField("mState"));
        handles.put("intent-drawer-family", getClass().getMethod("family"));
        handles.put("intent-force-value", getClass().getField("FORCE"));
        handles.put("intent-state", getClass().getField("STATE"));
        handles.put("intent-cycle-write", Drawer.class.getMethod("write", Object.class, int.class));
        return AgentContractBindingFixtures.binding(handles);
    }

    @Test
    void profileSavePreservesActualForcedModeOnlyWhileEnabled() {
        assertEquals(5, VehicleDriveForcedEvMemory.savedMode(2, 5, true));
        assertEquals(2, VehicleDriveForcedEvMemory.savedMode(2, 5, false));
        assertEquals(2, VehicleDriveForcedEvMemory.savedMode(2, 2, true));
        assertEquals(4, VehicleDriveForcedEvMemory.savedMode(4, 5, true));
    }

    @Test
    void firstProfilePacketProjectsElectricOnlyForSavedOn() {
        assertEquals(5, VehicleDriveForcedEvMemory.outgoingMode(2, true));
        assertEquals(2, VehicleDriveForcedEvMemory.outgoingMode(2, false));
        assertEquals(4, VehicleDriveForcedEvMemory.outgoingMode(4, true));
    }

    @AfterEach
    void resetBridge() {
        AgentEvents.installNativeBridge(null);
    }

    private void bridge() {
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long request, String source, String type, String payload) {
                        fail("intent must use the owned lane");
                    }

                    @Override
                    public String takeMutationAck(long request) {
                        return null;
                    }

                    @Override
                    public boolean submitOwnedIntent(
                            long request, String source, String type, String payload) {
                        assertEquals(SOURCE, source);
                        assertEquals("option", type);
                        if (accepted) captured.add(payload);
                        return accepted;
                    }
                });
    }

    private AgentContractBinding binding() throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put("intent-state", getClass().getField("STATE"));
        handles.put("intent-off-value", getClass().getField("OFF"));
        handles.put("intent-click", Ui.class.getMethod("click", Object.class, int.class));
        handles.put("intent-write", Ui.class.getMethod("write", Object.class, int.class));
        handles.put("event-publish", Ui.class.getMethod("publish", Event.class));
        handles.put("event-type-get", Event.class.getMethod("getEventType"));
        return AgentContractBindingFixtures.binding(handles);
    }

    @Test
    void exactConfirmedOnEventIsCapturedAndReachesOemController() throws Throwable {
        bridge();
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        AgentContractBinding binding = binding();
        VehicleDriveForcedEvIntentSession session =
                new VehicleDriveForcedEvIntentSession(fixture.context(SOURCE), binding);
        session.install();
        Ui ui = new Ui();
        Method publish = Ui.class.getMethod("publish", Event.class);
        fixture.invoke(publish, ui, new Event("notify_force_ev_open"));
        assertEquals(1, ui.publishes);
        assertEquals(java.util.Collections.singletonList(SOURCE + "/intent:on"), captured);
        fixture.invoke(publish, ui, new Event("unrelated"));
        assertEquals(2, ui.publishes);
        assertEquals(1, captured.size());
        session.close();
        assertTrue(fixture.hooks.isEmpty());
        assertEquals(
                1, captured.size(), "logical Java stop never cancels native-owned pending input");
        binding.close();
    }

    @Test
    void endpointFailureDoesNotBlockOemOn() throws Throwable {
        bridge();
        accepted = false;
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        AgentContractBinding binding = binding();
        VehicleDriveForcedEvIntentSession session =
                new VehicleDriveForcedEvIntentSession(fixture.context(SOURCE), binding);
        session.install();
        Ui ui = new Ui();
        fixture.invoke(
                Ui.class.getMethod("publish", Event.class), ui, new Event("notify_force_ev_open"));
        assertEquals(1, ui.publishes);
        assertTrue(captured.isEmpty());
        session.close();
        binding.close();
    }

    @Test
    void explicitOffPreservesItsOemSetterAndSurvivesClose() throws Throwable {
        bridge();
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        AgentContractBinding binding = binding();
        VehicleDriveForcedEvIntentSession session =
                new VehicleDriveForcedEvIntentSession(fixture.context(SOURCE), binding);
        session.install();
        Ui ui = new Ui();
        Method write = Ui.class.getMethod("write", Object.class, int.class);
        ui.write(STATE, OFF);
        assertEquals(1, ui.writes);
        assertTrue(captured.isEmpty(), "ordinary feedback/backend setters are not user intent");
        ui.clickBody =
                () -> {
                    session.close();
                    assertTrue(fixture.hooks.isEmpty());
                    try {
                        ui.write(STATE, OFF);
                    } catch (Throwable failure) {
                        throw new AssertionError(failure);
                    }
                };
        fixture.invoke(Ui.class.getMethod("click", Object.class, int.class), ui, STATE, OFF);
        assertEquals(2, ui.writes);
        assertEquals(java.util.Collections.singletonList(SOURCE + "/intent:off"), captured);
        assertTrue(fixture.hooks.isEmpty());
        session.close();
        assertTrue(fixture.hooks.isEmpty());
        binding.close();
    }

    @Test
    void closedCallbackCannotBlockOemWhileUnhookNeedsRetry() throws Throwable {
        bridge();
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        AgentContractBinding binding = binding();
        VehicleDriveForcedEvIntentSession session =
                new VehicleDriveForcedEvIntentSession(fixture.context(SOURCE), binding);
        session.install();
        Ui ui = new Ui();
        Method method = Ui.class.getMethod("publish", Event.class);
        fixture.failUnhookOnce.add(method);
        assertThrows(RuntimeException.class, session::close);
        fixture.invoke(method, ui, new Event("notify_force_ev_open"));
        assertEquals(1, ui.publishes);
        assertTrue(captured.isEmpty());
        session.close();
        assertTrue(fixture.hooks.isEmpty());
        binding.close();
    }

    @Test
    void userMessageNamesTheFeatureAndExplainsDeliveryFailure() {
        assertTrue(
                VehicleDriveForcedEvIntentSession.deliveryFailure("ru")
                        .contains("не удалось сохранить"));
        assertTrue(VehicleDriveForcedEvIntentSession.deliveryFailure("en").contains("Forced EV"));
        assertFalse(
                VehicleDriveForcedEvIntentSession.deliveryFailure("zh").contains("unavailable"));
    }
}
