package ru.voboost.agents.vehicle.drive.pedestrianwarning;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.*;

public class VehicleDrivePedestrianWarningIntentSessionTestUnit {
    private static final String SOURCE = "vehicle-drive-pedestrian-warning";
    public static final Object STATE = new Object();
    private final List<String> captured = new ArrayList<>();
    private boolean accepted = true;

    public static final class Ui {
        int mutations;
        Runnable body;

        public void click(Object state, int value) {
            mutations++;
        }

        public void launcherClick() {
            if (body != null) body.run();
        }

        public void set(Object state, int value) {
            mutations++;
        }

        public void setBack(Object state, int value, boolean back) {
            mutations++;
        }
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
                        fail("UI input must use the owned lane, not fire-and-forget");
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

    private AgentContractBinding binding(boolean launcher) throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put("intent-state", getClass().getField("STATE"));
        handles.put(
                "intent-click",
                Ui.class.getMethod(
                        launcher ? "launcherClick" : "click",
                        launcher ? new Class<?>[0] : new Class<?>[] {Object.class, int.class}));
        if (launcher) {
            handles.put("intent-write", Ui.class.getMethod("set", Object.class, int.class));
            handles.put(
                    "intent-write-back",
                    Ui.class.getMethod("setBack", Object.class, int.class, boolean.class));
        }
        return AgentContractBindingFixtures.binding(handles);
    }

    @Test
    void mapsSoundOffToRestorePermissionAndRejectsUnknownValues() {
        assertEquals("on", VehicleDrivePedestrianWarningIntentSession.choice(1));
        assertEquals("off", VehicleDrivePedestrianWarningIntentSession.choice(2));
        for (int value : new int[] {-1, 0, 3, 255, Integer.MAX_VALUE})
            assertNull(VehicleDrivePedestrianWarningIntentSession.choice(value));
    }

    @Test
    void onlyExactUiStateAndDomainCaptureWithoutBlockingOriginalMutation() throws Throwable {
        bridge();
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        AgentContractBinding binding = binding(false);
        VehicleDrivePedestrianWarningIntentSession session =
                new VehicleDrivePedestrianWarningIntentSession(fixture.context(SOURCE), binding);
        session.install();
        Ui ui = new Ui();
        Method click = Ui.class.getMethod("click", Object.class, int.class);
        fixture.invoke(click, ui, STATE, 1);
        fixture.invoke(click, ui, STATE, 2);
        assertEquals(2, ui.mutations);
        assertEquals(
                java.util.Arrays.asList(SOURCE + "/intent:on", SOURCE + "/intent:off"), captured);
        fixture.invoke(click, ui, new Object(), 1);
        fixture.invoke(click, ui, STATE, 3);
        assertEquals(4, ui.mutations);
        assertEquals(2, captured.size());
        session.close();
        assertTrue(fixture.hooks.isEmpty());
        assertEquals(2, captured.size(), "Java close cannot cancel already memory-owned input");
        binding.close();
    }

    @Test
    void rejectedEndpointDoesNotBlockOemCanWrite() throws Throwable {
        bridge();
        accepted = false;
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        AgentContractBinding binding = binding(false);
        VehicleDrivePedestrianWarningIntentSession session =
                new VehicleDrivePedestrianWarningIntentSession(fixture.context(SOURCE), binding);
        session.install();
        Ui ui = new Ui();
        fixture.invoke(Ui.class.getMethod("click", Object.class, int.class), ui, STATE, 2);
        assertEquals(1, ui.mutations);
        assertTrue(captured.isEmpty());
        session.close();
        binding.close();
    }

    @Test
    void launcherUsesActualSetterArgumentAndKeepsGuardDuringClose() throws Throwable {
        bridge();
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        AgentContractBinding binding = binding(true);
        VehicleDrivePedestrianWarningIntentSession session =
                new VehicleDrivePedestrianWarningIntentSession(fixture.context(SOURCE), binding);
        session.install();
        Ui ui = new Ui();
        Method setter = Ui.class.getMethod("set", Object.class, int.class);
        Method click = Ui.class.getMethod("launcherClick");
        fixture.invoke(setter, ui, STATE, 2);
        assertEquals(1, ui.mutations, "unrelated setters are OEM activity, not captured UI intent");
        assertTrue(captured.isEmpty());
        ui.body =
                () -> {
                    try {
                        fixture.invoke(setter, ui, STATE, 1);
                    } catch (Throwable failure) {
                        throw new AssertionError(failure);
                    }
                    assertThrows(IllegalStateException.class, session::close);
                    assertTrue(fixture.hooks.containsKey(setter));
                    try {
                        fixture.invoke(setter, ui, STATE, 2);
                    } catch (Throwable failure) {
                        throw new AssertionError(failure);
                    }
                };
        fixture.invoke(click, ui);
        assertEquals(3, ui.mutations, "an entered click keeps OEM control through teardown");
        assertEquals(java.util.Collections.singletonList(SOURCE + "/intent:on"), captured);
        assertTrue(fixture.hooks.isEmpty());
        session.close();
        binding.close();
    }

    @Test
    void closedCallbackCannotBlockOemWhileUnhookNeedsRetry() throws Throwable {
        bridge();
        AgentInputHookFixture fixture = new AgentInputHookFixture();
        AgentContractBinding binding = binding(false);
        VehicleDrivePedestrianWarningIntentSession session =
                new VehicleDrivePedestrianWarningIntentSession(fixture.context(SOURCE), binding);
        session.install();
        Ui ui = new Ui();
        Method method = Ui.class.getMethod("click", Object.class, int.class);
        fixture.failUnhookOnce.add(method);
        assertThrows(RuntimeException.class, session::close);
        fixture.invoke(method, ui, STATE, 1);
        assertEquals(1, ui.mutations);
        assertTrue(captured.isEmpty());
        session.close();
        assertTrue(fixture.hooks.isEmpty());
        binding.close();
    }

    @Test
    void deliveryMessageNamesTheFeature() {
        assertTrue(
                VehicleDrivePedestrianWarningIntentSession.deliveryFailure("ru")
                        .contains("пешеходов"));
        assertTrue(
                VehicleDrivePedestrianWarningIntentSession.deliveryFailure("en")
                        .contains("Pedestrian warning"));
        assertFalse(
                VehicleDrivePedestrianWarningIntentSession.deliveryFailure("zh")
                        .contains("unavailable"));
    }
}
