package ru.voboost.agents.vehicle.display.autolift;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Paths;

import android.view.View;

import com.qinggan.canbus.DFVehicleState;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentStopMode;

final class VehicleDisplayAutoLiftContractTestUnit {
    @Test
    void capitalizesOnlyAnInitialLowercaseLatinA() {
        assertEquals(
                "Automatic rising-lowering",
                VehicleDisplayAutoLiftAgent.capitalizeTitle("automatic rising-lowering"));
        for (String unchanged :
                new String[] {"Automatic rising-lowering", "screen", "自动升降", "", " automatic"}) {
            assertSame(unchanged, VehicleDisplayAutoLiftAgent.capitalizeTitle(unchanged));
        }
        assertNull(VehicleDisplayAutoLiftAgent.capitalizeTitle(null));
    }

    private static final String FIXTURE = "voboost.test.autoLiftProbeFixture";
    private static final String MISSING = "voboost.test.autoLiftMissingReadFixture";
    private static final String MANAGER = "com.qinggan.canbus.CanBusManager";

    private URL fixture(String key) throws Exception {
        return Paths.get(System.getProperty(key)).toUri().toURL();
    }

    private URLClassLoader loader(URL... fixtures) {
        return new URLClassLoader(fixtures, getClass().getClassLoader()) {

            protected synchronized Class<?> loadClass(String name, boolean resolve)
                    throws ClassNotFoundException {
                if (!name.startsWith("com.qinggan.app.vehiclesetting.")
                        && !name.startsWith("com.qinggan.app.basevehiclesetting.")
                        && !name.startsWith("com.pateo.material.dialog.")
                        && !MANAGER.equals(name)) {
                    return super.loadClass(name, resolve);
                }
                Class<?> type = findLoadedClass(name);
                if (type == null) type = findClass(name);
                if (resolve) resolveClass(type);
                return type;
            }
        };
    }

    @Test
    void optsIntoInPlaceRemovalInsteadOfTheAgentDefault() {
        Agent defaultAgent = context -> {};
        assertEquals(AgentStopMode.RESTART_PROCESS, defaultAgent.stopMode());
        assertEquals(AgentStopMode.IN_PLACE, new VehicleDisplayAutoLiftAgent().stopMode());
    }

    @Test
    void acceptsOnlyTheAttachedRootOfTheCurrentVisibleCachedFragment() throws Exception {
        try (URLClassLoader loader = loader(fixture(FIXTURE))) {
            VehicleDisplayAutoLiftContract contract = VehicleDisplayAutoLiftContract.probe(loader);
            Class<?> cache = loader.loadClass("com.qinggan.app.basevehiclesetting.CacheBinding");
            Field entry = cache.getField("binding");
            assertNull(contract.findCurrentCachedBinding());
            Class<?> bindingType = contract.bind.getDeclaringClass();
            Object binding = bindingType.getConstructor().newInstance();
            Object fragment = contract.fragmentType.getConstructor().newInstance();
            entry.set(null, bindingType.getSuperclass().getConstructor().newInstance());
            assertNull(contract.findCurrentCachedBinding());

            entry.set(null, binding);
            Field rootField = bindingType.getField("root");
            Field fragmentView = contract.fragmentType.getField("view");
            bindingType.getField("fragment").set(binding, fragment);
            TestView root = testView(true);
            rootField.set(binding, root);
            fragmentView.set(fragment, root);
            assertNull(contract.findCurrentCachedBinding());

            contract.currentBinding.set(fragment, binding);
            assertSame(binding, contract.findCurrentCachedBinding());

            Field hidden = contract.fragmentType.getField("hidden");
            hidden.setBoolean(fragment, true);
            assertNull(contract.findCurrentCachedBinding());
            hidden.setBoolean(fragment, false);
            Field resumed = contract.fragmentType.getField("resumed");
            resumed.setBoolean(fragment, false);
            assertNull(contract.findCurrentCachedBinding());
            resumed.setBoolean(fragment, true);
            fragmentView.set(fragment, testView(true));
            assertNull(contract.findCurrentCachedBinding());
            fragmentView.set(fragment, root);
            root.attached = false;
            assertNull(contract.findCurrentCachedBinding());
        }
    }

    private static TestView testView(boolean attached) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafe.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        TestView view =
                (TestView)
                        unsafe.getMethod("allocateInstance", Class.class)
                                .invoke(singleton.get(null), TestView.class);
        view.attached = attached;
        return view;
    }

    private static final class TestView extends View {
        boolean attached;

        TestView() {
            super(null);
        }

        @Override
        public boolean isAttachedToWindow() {
            return attached;
        }
    }

    @Test
    void usesTheEnabledFlagFromTheAgentPlanInsteadOfParameters() {
        assertFalse(VehicleDisplayAutoLiftAgent.isEnabled(null));
        assertTrue(VehicleDisplayAutoLiftAgent.isEnabled(new AgentConfig(new JSONObject(), true)));
        assertFalse(
                VehicleDisplayAutoLiftAgent.isEnabled(
                        new AgentConfig(new JSONObject().put("enabled", true), false)));
        assertTrue(
                VehicleDisplayAutoLiftAgent.isEnabled(
                        new AgentConfig(new JSONObject().put("enabled", false), true)));
    }

    @Test
    void rejectsMissingDrivePreference() {
        assertThrows(
                ClassNotFoundException.class,
                () -> VehicleDisplayAutoLiftContract.probe(getClass().getClassLoader()));
    }

    @Test
    void rejectsMissingCanReadEvenWithAWriteMethod() throws Exception {
        try (URLClassLoader loader = loader(fixture(MISSING), fixture(FIXTURE))) {
            NoSuchMethodException failure =
                    assertThrows(
                            NoSuchMethodException.class,
                            () -> VehicleDisplayAutoLiftContract.probe(loader));
            assertTrue(failure.getMessage().contains("getVehicleState"));
        }
    }

    @Test
    void probesCleanupWithoutAnOemDestroyOverride() throws Exception {
        try (URLClassLoader loader = loader(fixture(FIXTURE))) {
            VehicleDisplayAutoLiftContract contract = VehicleDisplayAutoLiftContract.probe(loader);
            assertEquals("clearFragmentData", contract.retire.getName());
            assertThrows(
                    NoSuchMethodException.class,
                    () -> contract.fragmentType.getDeclaredMethod("onDestroyView"));
        }
    }

    @Test
    void readsA9FeedbackInsteadOfStockH97cState() throws Exception {
        try (URLClassLoader loader = loader(fixture(FIXTURE))) {
            VehicleDisplayAutoLiftContract contract = VehicleDisplayAutoLiftContract.probe(loader);
            Class<?> type = loader.loadClass(MANAGER);
            Object manager = type.getConstructor().newInstance();
            assertEquals(1, contract.readState(manager));
            type.getField("feedback").setInt(manager, 2);
            assertEquals(2, contract.readState(manager));
            assertEquals(0, type.getField("writes").getInt(manager));
        }
    }

    @Test
    void showsOneOemFailureToastWithTheCharSequenceLongOverload() throws Exception {
        try (URLClassLoader loader = loader(fixture(FIXTURE))) {
            VehicleDisplayAutoLiftContract contract = VehicleDisplayAutoLiftContract.probe(loader);
            Class<?> factory = loader.loadClass("com.pateo.material.dialog.QGToast");
            Class<?> dialog = loader.loadClass("com.pateo.material.dialog.DelayDialog");
            CharSequence text = new StringBuilder("The vehicle did not confirm the selection.");
            contract.showFailureToast(null, text);
            assertSame(text, factory.getField("text").get(null));
            assertEquals(3000L, factory.getField("duration").getLong(null));
            assertEquals(1, dialog.getField("shows").getInt(null));
        }
    }

    @Test
    void sendsOnToA9State() throws Exception {
        assertCommand(1);
    }

    @Test
    void sendsOffToA9State() throws Exception {
        assertCommand(2);
    }

    private void assertCommand(int value) throws Exception {
        try (URLClassLoader loader = loader(fixture(FIXTURE))) {
            VehicleDisplayAutoLiftContract contract = VehicleDisplayAutoLiftContract.probe(loader);
            Class<?> type = loader.loadClass(MANAGER);
            Object manager = type.getConstructor().newInstance();
            assertTrue(contract.sendState(manager, value));
            assertSame(DFVehicleState.SCREEN_AUTO_LIFT_CTRL, type.getField("state").get(manager));
            assertEquals(value, type.getField("value").getInt(manager));
            assertEquals(1, type.getField("writes").getInt(manager));
        }
    }

    @Test
    void doesNotTreatRejectedCommandAsAcknowledged() throws Exception {
        try (URLClassLoader loader = loader(fixture(FIXTURE))) {
            VehicleDisplayAutoLiftContract contract = VehicleDisplayAutoLiftContract.probe(loader);
            Class<?> type = loader.loadClass(MANAGER);
            Object manager = type.getConstructor().newInstance();
            type.getField("result").setInt(manager, -1);
            assertFalse(contract.sendState(manager, 2));
            assertEquals(1, contract.readState(manager));
        }
    }

    @Test
    void failsClosedForUnknownFeedbackOrCommand() {
        for (int unknown : new int[] {-1, 0, 3}) {
            assertFalse(VehicleDisplayAutoLiftAgent.validState(unknown));
            assertFalse(VehicleDisplayAutoLiftAgent.shouldWrite(unknown, 1));
            assertFalse(VehicleDisplayAutoLiftAgent.shouldWrite(2, unknown));
        }
    }

    @Test
    void preservesTheSelectionUntilVehicleAcknowledgesIt() {
        VehicleDisplayAutoLiftAgent.Choice choice = new VehicleDisplayAutoLiftAgent.Choice();
        choice.begin(2);
        assertTrue(choice.waiting);
        assertTrue(choice.blocksStockChecked(true));
        assertFalse(choice.blocksStockChecked(false));
        assertTrue(choice.complete(2));
        assertFalse(choice.waiting);
        assertFalse(choice.holdsSelection());
    }

    @Test
    void preservesTheSelectionAfterTheVehicleRejectsIt() {
        VehicleDisplayAutoLiftAgent.Choice choice = new VehicleDisplayAutoLiftAgent.Choice();
        choice.begin(2);
        assertFalse(choice.complete(1));
        assertFalse(choice.waiting);
        assertTrue(choice.blocksStockChecked(true));
        assertFalse(choice.blocksStockChecked(false));
    }

    @Test
    void suppressesRedundantWritesAndAdmitsTransitions() {
        assertFalse(VehicleDisplayAutoLiftAgent.shouldWrite(1, 1));
        assertFalse(VehicleDisplayAutoLiftAgent.shouldWrite(2, 2));
        assertTrue(VehicleDisplayAutoLiftAgent.shouldWrite(1, 2));
        assertTrue(VehicleDisplayAutoLiftAgent.shouldWrite(2, 1));
    }
}
