package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;

import android.content.res.Configuration;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class I18nRuVehicleSettingTest {
    static JSONObject request(String profile) throws Exception {
        return I18nRuAdmissionTest.preflight(profile)
                .put("targetPackage", "com.qinggan.app.vehiclesetting")
                .put(
                        "overlayPackage",
                        "vehiclesetting-a9".equals(profile)
                                ? "ru.voboost.translation.vehiclesetting"
                                : "ru.voboost.translation.vehiclesetting.a11");
    }

    @Test
    void exactVehiclePairsRemainResourceOnlyAndProcessBound() throws Exception {
        I18nRuAdmission[] batch =
                I18nRuAdmission.parseBatch(
                        new JSONArray()
                                .put(request("vehiclesetting-a9"))
                                .put(request("vehiclesetting-a11")));
        assertEquals(2, batch.length);
        for (final I18nRuAdmission admission : batch) {
            assertFalse(admission.isSettingOwner());
            assertFalse(admission.mayPublishRussian());
            admission.verifyTargetProcess("com.qinggan.app.vehiclesetting");
            assertThrows(
                    IllegalArgumentException.class,
                    new org.junit.jupiter.api.function.Executable() {
                        public void execute() {
                            admission.verifyTargetProcess("com.qinggan.app.setting");
                        }
                    });
        }
    }

    @Test
    void mixedVehicleBatchAndForgedTupleCannotReachProbe() throws Exception {
        final JSONArray mixed =
                new JSONArray()
                        .put(request("vehiclesetting-a9"))
                        .put(I18nRuAdmissionTest.preflight("setting-a9"));
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAdmission.parseBatch(mixed);
                    }
                });
        final JSONObject wrong =
                request("vehiclesetting-a11")
                        .put("overlayPackage", "ru.voboost.translation.vehiclesetting");
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() {
                        I18nRuAdmission.parseProbe(wrong);
                    }
                });
    }

    public static class Fragment {}

    public static class Callback extends Fragment {
        public void onLanguageChange() {}
    }

    public static class MissingCallback extends Fragment {}

    public static class Manager {
        public List<Fragment> getFragments() {
            throw new AssertionError("probe must not invoke");
        }
    }

    public static class Nav extends Fragment {
        public Manager getChildFragmentManager() {
            throw new AssertionError("probe must not invoke");
        }
    }

    public static class Binding {}

    public static class IntegerActivity extends android.app.Activity {
        int preCheckedId;
        Nav navHostFragment;
        Binding carSettingBinding;

        @Override
        public void onConfigurationChanged(Configuration value) {}
    }

    public static class FloatingActivity extends android.app.Activity {
        float preCheckedId;
        Nav navHostFragment;
        Binding carSettingBinding;

        @Override
        public void onConfigurationChanged(Configuration value) {}
    }

    public static class InvalidRoutingActivity extends android.app.Activity {
        long preCheckedId;
        Nav navHostFragment;
        Binding carSettingBinding;

        @Override
        public void onConfigurationChanged(Configuration value) {}
    }

    public static class StaticNavigationActivity extends android.app.Activity {
        int preCheckedId;
        static Nav navHostFragment;
        Binding carSettingBinding;

        @Override
        public void onConfigurationChanged(Configuration value) {}
    }

    public static class Dialog implements android.content.ComponentCallbacks {
        public void onConfigurationChanged(Configuration value) {}

        public void onLowMemory() {}
    }

    public static class Duration extends android.view.View {
        public Duration() {
            super(null);
        }

        public void updateUI() {}
    }

    public static class StaticDuration extends android.view.View {
        public StaticDuration() {
            super(null);
        }

        public static void updateUI() {}
    }

    static final class Classes implements I18nRuAgent.OwnerClasses {
        final Map<String, Class<?>> overrides = new HashMap<String, Class<?>>();
        final List<String> names = new ArrayList<String>();
        Class<?> activity = IntegerActivity.class;
        boolean energy;

        public Class<?> type(String name) throws ClassNotFoundException {
            names.add(name);
            if (overrides.containsKey(name)) return overrides.get(name);
            if (name.endsWith(".CarSettingActivity")) return activity;
            if (name.equals("androidx.fragment.app.Fragment")) return Fragment.class;
            if (name.equals("androidx.fragment.app.FragmentManager")) return Manager.class;
            if (name.endsWith(".NoNavHostFragment")) return Nav.class;
            if (name.endsWith(".ActivityCarSettingBinding")) return Binding.class;
            if (name.endsWith(".EnergyFragment") && !energy) throw new ClassNotFoundException(name);
            if (name.contains(".fragments.")) return Callback.class;
            if (name.endsWith(".PowerHoldDialog")) return Dialog.class;
            if (name.endsWith(".DurationPickView")) return Duration.class;
            throw new ClassNotFoundException(name);
        }
    }

    @Test
    void retainedIntegerAndFloatingRoutingShapesUseActualCallbacks() throws Exception {
        Classes integer = new Classes();
        I18nRuAgent.verifyVehicleSettingCapabilities(integer);
        assertFalse(integer.names.toString().contains("EnergyFragment"));
        Classes floating = new Classes();
        floating.activity = FloatingActivity.class;
        floating.energy = true;
        I18nRuAgent.verifyVehicleSettingCapabilities(floating);
        assertTrue(floating.names.toString().contains("EnergyFragment"));
        assertFalse(floating.names.toString().contains("app.setting."));
    }

    @Test
    void floatingRoutingWithoutEnergyAndWrongRoutingTypeAreUnsupported() {
        final Classes missing = new Classes();
        missing.activity = FloatingActivity.class;
        assertThrows(
                ClassNotFoundException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAgent.verifyVehicleSettingCapabilities(missing);
                    }
                });
        final Classes invalid = new Classes();
        invalid.activity = InvalidRoutingActivity.class;
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAgent.verifyVehicleSettingCapabilities(invalid);
                    }
                });
    }

    @Test
    void missingFragmentCallbackOrStaticDurationCannotPassCapabilities() {
        final Classes fragment = new Classes();
        fragment.overrides.put(
                "com.qinggan.app.vehiclesetting.fragments.light.LightFragment",
                MissingCallback.class);
        assertThrows(
                NoSuchMethodException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAgent.verifyVehicleSettingCapabilities(fragment);
                    }
                });
        final Classes duration = new Classes();
        duration.overrides.put(
                "com.qinggan.scene.powerhold.widget.DurationPickView", StaticDuration.class);
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAgent.verifyVehicleSettingCapabilities(duration);
                    }
                });
    }

    static final class Samples implements I18nRuResourceProbe.ResourceAccess {
        final Map<String, Integer> ids = new HashMap<String, Integer>();
        final Map<Integer, String> text = new HashMap<Integer, String>();

        Samples(String drive) {
            ids.put("main_menu_item_quick_setting", 1);
            ids.put("power_hold_cancel", 2);
            ids.put("main_menu_item_drive_preference", 3);
            text.put(1, "Quick app");
            text.put(2, "Cancel");
            text.put(3, drive);
        }

        public int id(String name, String type, String owner) {
            assertEquals("com.qinggan.app.vehiclesetting", owner);
            assertEquals("string", type);
            return ids.containsKey(name) ? ids.get(name) : 0;
        }

        public String type(int id) {
            return "string";
        }

        public String string(int id) {
            return text.get(id);
        }

        public String[] array(int id) {
            throw new AssertionError("no array sample");
        }

        public String plural(int id, int count) {
            throw new AssertionError("no plural sample");
        }
    }

    @Test
    void unknownLocaleFallbackRequiresObservedEnglishSamples() throws Exception {
        for (String drive : new String[] {"Drv pref", "Drv Pref"})
            I18nRuResourceProbe.verifyEnglishSamples(new Samples(drive), new Samples(drive));
        final Samples chinese = new Samples("Drv Pref");
        chinese.text.put(1, "快捷应用");
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyEnglishSamples(new Samples("Drv Pref"), chinese);
                    }
                });
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyEnglishSamples(chinese, chinese);
                    }
                });
    }

    @Test
    void fallbackSampleMissingResourceNeverBecomesRussianAdmission() throws Exception {
        final Samples missing = new Samples("Drv pref");
        missing.ids.remove("power_hold_cancel");
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyEnglishSamples(new Samples("Drv pref"), missing);
                    }
                });
        assertFalse(I18nRuAdmission.parseProbe(request("vehiclesetting-a9")).mayPublishRussian());
    }

    @Test
    void activeFragmentRoutingMustUseInstanceFields() {
        final Classes value = new Classes();
        value.activity = StaticNavigationActivity.class;
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAgent.verifyVehicleSettingCapabilities(value);
                    }
                });
    }

    public static class ObservedResources extends android.content.res.Resources {
        String quick;

        public ObservedResources() {
            super(null, null, null);
        }

        @Override
        public Configuration getConfiguration() {
            throw new AssertionError("raw resource adapter must not replace locale");
        }

        @Override
        public int getIdentifier(String name, String type, String owner) {
            return "main_menu_item_quick_setting".equals(name)
                    ? 1
                    : "power_hold_cancel".equals(name)
                            ? 2
                            : "main_menu_item_drive_preference".equals(name) ? 3 : 0;
        }

        @Override
        public String getResourceTypeName(int id) {
            return "string";
        }

        @Override
        public String getString(int id) {
            return id == 1 ? quick : id == 2 ? "Cancel" : "Drv pref";
        }
    }

    static ObservedResources observedResources(String quick) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        ObservedResources value =
                (ObservedResources)
                        unsafe.getMethod("allocateInstance", Class.class)
                                .invoke(field.get(null), ObservedResources.class);
        value.quick = quick;
        return value;
    }

    @Test
    void fallbackAdapterRetainsTheProvidedUnknownLocaleResources() throws Exception {
        final ObservedResources english = observedResources("Quick app");
        I18nRuResourceProbe.verifyEnglishSamples(
                I18nRuResourceProbe.resourceAccess(english),
                I18nRuResourceProbe.resourceAccess(observedResources("Quick app")));
        final ObservedResources chinese = observedResources("快捷应用");
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyEnglishSamples(
                                I18nRuResourceProbe.resourceAccess(english),
                                I18nRuResourceProbe.resourceAccess(chinese));
                    }
                });
    }
}
