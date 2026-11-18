package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;

import android.app.Activity;
import android.app.Application;
import android.content.res.Configuration;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class I18nRuMultimediaOwnersTest {
    static final String[][] OWNERS = {
        {"com.qinggan.app.setting", "setting"},
        {"com.qinggan.app.launcher", "launcher"},
        {"com.qinggan.app.vehiclesetting", "vehiclesetting"},
        {"com.qinggan.app.settingnewwork", "settingnetwork"},
        {"com.qinggan.systemui", "systemui"},
        {"com.qinggan.bluetoothphone", "bluetoothphone"},
        {"com.qinggan.media", "media"}
    };

    static JSONObject request(String[] owner, String version) throws Exception {
        return I18nRuAdmissionTest.preflight(owner[1] + "-" + version)
                .put("targetPackage", owner[0])
                .put(
                        "overlayPackage",
                        "ru.voboost.translation."
                                + owner[1]
                                + ("a11".equals(version) ? ".a11" : ""));
    }

    @Test
    void fourteenExactTuplesRemainSevenProcessLocalTwoVariantBatches() throws Exception {
        for (String[] owner : OWNERS) {
            I18nRuAdmission[] values =
                    I18nRuAdmission.parseBatch(
                            new JSONArray().put(request(owner, "a9")).put(request(owner, "a11")));
            assertEquals(2, values.length);
            for (final I18nRuAdmission value : values) {
                value.verifyTargetProcess(owner[0]);
                assertEquals("com.qinggan.app.setting".equals(owner[0]), value.isSettingOwner());
                assertEquals(
                        "com.qinggan.systemui".equals(owner[0]),
                        I18nRuAgent.requiresSystemUiServices(owner[0]));
                assertThrows(
                        IllegalArgumentException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                value.verifyTargetProcess("foreign");
                            }
                        });
            }
        }
    }

    @Test
    void everyForeignTupleAndCrossOwnerBatchIsRejectedBeforeProbe() throws Exception {
        for (int i = 0; i < OWNERS.length; i++) {
            final JSONObject forged =
                    request(OWNERS[i], "a11")
                            .put("overlayPackage", "ru.voboost.translation." + OWNERS[i][1]);
            assertThrows(
                    IllegalArgumentException.class,
                    new Executable() {
                        @Override
                        public void execute() {
                            I18nRuAdmission.parseProbe(forged);
                        }
                    });
            final JSONArray mixed =
                    new JSONArray()
                            .put(request(OWNERS[i], "a9"))
                            .put(request(OWNERS[(i + 1) % OWNERS.length], "a11"));
            assertThrows(
                    IllegalArgumentException.class,
                    new Executable() {
                        @Override
                        public void execute() throws Exception {
                            I18nRuAdmission.parseBatch(mixed);
                        }
                    });
        }
    }

    static class ActivityCallbacks extends Activity {
        @Override
        public void onConfigurationChanged(Configuration value) {}
    }

    static class InheritedActivity extends Activity {}

    static class AppCallbacks extends Application {
        @Override
        public void onConfigurationChanged(Configuration value) {}
    }

    static class InputCallbacks extends View {
        InputCallbacks() {
            super(null);
        }

        @Override
        protected void onConfigurationChanged(Configuration value) {}
    }

    static class ViewCallbacks extends View {
        ViewCallbacks() {
            super(null);
        }

        public void onConfigurationChanged() {}
    }

    static class NoArgCallbacks {
        public void onConfigurationChanged() {}
    }

    static class StaticCallbacks {
        public static void onConfigurationChanged() {}
    }

    static class ProtectedCallbacks {
        protected void onConfigurationChanged(Configuration value) {}
    }

    static class Classes implements I18nRuAgent.OwnerClasses {
        final Map<String, Class<?>> values = new HashMap<>();
        int reads;

        @Override
        public Class<?> type(String name) throws ClassNotFoundException {
            reads++;
            assertFalse(
                    name.startsWith("com.qinggan.app.setting."),
                    "resource owner loaded Setting controls");
            Class<?> value = values.get(name);
            if (value == null) throw new ClassNotFoundException(name);
            return value;
        }
    }

    static Classes network() {
        Classes c = new Classes();
        c.values.put(
                "com.qinggan.app.settingnetwork.NetworkCompactBTActivity", ActivityCallbacks.class);
        c.values.put(
                "com.qinggan.app.settingnetwork.NetworkCompactWifiActivity",
                ActivityCallbacks.class);
        c.values.put("com.qinggan.setting.netlib.widget.InputView", InputCallbacks.class);
        c.values.put(
                "com.qinggan.setting.netlib.widget.WifiNetworkPasswordInputView",
                NoArgCallbacks.class);
        return c;
    }

    static Classes phone() {
        Classes c = new Classes();
        c.values.put("com.qinggan.bluetoothphone.activity.MainActivity", ActivityCallbacks.class);
        c.values.put("com.qinggan.bluetoothphone.activity.SearchActivity", ActivityCallbacks.class);
        c.values.put("com.qinggan.bluetoothphone.PhoneMainView", ViewCallbacks.class);
        c.values.put(
                "com.qinggan.bluetoothphone.view.PhoneSyncConfirmDialog", NoArgCallbacks.class);
        return c;
    }

    static Classes media(Class<?> activity) {
        Classes c = new Classes();
        c.values.put("com.qinggan.media.MediaApplication", AppCallbacks.class);
        c.values.put("com.qingang.asgard.media.general.src.SrcMediaActivity", activity);
        c.values.put("com.qinggan.app.mediaCentre.widget.MediaInfoHelper", NoArgCallbacks.class);
        return c;
    }

    static Classes system() {
        Classes c = new Classes();
        c.values.put("com.qinggan.systemui.SystemUIApplication", AppCallbacks.class);
        c.values.put("com.qinggan.systemui.statusbar.SystemBars", ProtectedCallbacks.class);
        c.values.put(
                "com.qinggan.systemui.statusbar.views.StatusBarTextColor",
                I18nRuSystemUiLocaleTest.Modern.class);
        c.values.put(
                "com.qinggan.systemui.statusbar.views.StatusBarView",
                I18nRuSystemUiPm25Test.Surface.class);
        return c;
    }

    @Test
    void exactOwnerCallbacksDoNotLoadSettingOrRequireUnprovenA9MediaOverride() throws Exception {
        I18nRuOwnerCapabilities.verify("com.qinggan.app.settingnewwork", network());
        I18nRuOwnerCapabilities.verify("com.qinggan.bluetoothphone", phone());
        I18nRuOwnerCapabilities.verify("com.qinggan.media", media(InheritedActivity.class));
        I18nRuOwnerCapabilities.verify("com.qinggan.media", media(ActivityCallbacks.class));
        I18nRuOwnerCapabilities.verify("com.qinggan.systemui", system());
        Classes legacy = system();
        legacy.values.put(
                "com.qinggan.systemui.statusbar.views.StatusBarTextColor",
                I18nRuSystemUiLocaleTest.Legacy.class);
        I18nRuOwnerCapabilities.verify("com.qinggan.systemui", legacy);
    }

    @Test
    void missingOrStaticCallbacksAndRemoteOwnersFailClosed() throws Exception {
        final Classes broken = phone();
        broken.values.put(
                "com.qinggan.bluetoothphone.view.PhoneSyncConfirmDialog", StaticCallbacks.class);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuOwnerCapabilities.verify("com.qinggan.bluetoothphone", broken);
                    }
                });
        final Classes missing = network();
        missing.values.remove("com.qinggan.app.settingnetwork.NetworkCompactWifiActivity");
        assertThrows(
                ClassNotFoundException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuOwnerCapabilities.verify("com.qinggan.app.settingnewwork", missing);
                    }
                });
        final Classes remote = media(ActivityCallbacks.class);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuOwnerCapabilities.verify("com.qinggan.media:remote", remote);
                    }
                });
        assertEquals(0, remote.reads);
    }

    static class Actual implements I18nRuResourceProbe.ResourceAccess {
        String value = "BT Music", kind = "string";
        int calls;
        boolean absent;

        @Override
        public int id(String name, String type, String owner) {
            calls++;
            assertEquals("com.qinggan.media", owner);
            return absent ? 0 : 1;
        }

        @Override
        public String type(int id) {
            return kind;
        }

        @Override
        public String string(int id) {
            return value;
        }

        @Override
        public String[] array(int id) {
            throw new AssertionError();
        }

        @Override
        public String plural(int id, int count) {
            throw new AssertionError();
        }
    }

    @Test
    void correlatingActualEnglishEventBindsWitnessToAdmissionOwner() throws Exception {
        I18nRuAdmission admitted = I18nRuAdmission.parse(I18nRuAdmissionTest.observation());
        JSONObject witness = new JSONObject().put("language", "Language");
        JSONObject event =
                I18nRuAgent.actualEnglishEvent(admitted, witness, admitted.generation, 7L);
        assertEquals(1, event.getInt("schema"));
        assertEquals("en", event.getString("locale"));
        assertEquals("com.qinggan.app.setting", event.getString("targetPackage"));
        assertEquals("setting-a9", event.getString("profile"));
        assertEquals("Language", event.getJSONObject("observedReadback").getString("language"));
        assertEquals(admitted.generation, event.getString("generation"));
        assertEquals(7L, event.getLong("documentGeneration"));
        for (final JSONObject bad : new JSONObject[] {new JSONObject(), null}) {
            try {
                I18nRuAgent.actualEnglishEvent(admitted, bad, admitted.generation, 7L);
                fail("an empty or missing witness must not claim actual owner English");
            } catch (IllegalArgumentException rejected) {
                // expected
            }
        }
        try {
            I18nRuAgent.actualEnglishEvent(
                    admitted,
                    witness,
                    "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff",
                    7L);
            fail("a stale generation must not correlate the witness");
        } catch (IllegalArgumentException rejected) {
            // expected
        }
        try {
            JSONObject staleProbe = I18nRuAdmissionTest.preflight("setting-a9");
            I18nRuAgent.actualEnglishEvent(
                    I18nRuAdmission.parseProbe(staleProbe),
                    witness,
                    staleProbe.getString("generation"),
                    7L);
            fail("a pending probe must not authorize an actual-English proof");
        } catch (IllegalStateException rejected) {
            assertEquals("i18n-english-witness-admission-incomplete", rejected.getMessage());
        }
    }

    @Test
    void actualEnglishWitnessRequiresActualOwnerEnglishNotManufacturedContext() throws Exception {
        Actual actual = new Actual();
        JSONObject expected = new JSONObject().put("hm_name_bt", "BT Music");
        assertEquals(
                "BT Music",
                I18nRuResourceProbe.englishWitness("com.qinggan.media", "en", actual, expected)
                        .getString("hm_name_bt"));
        final Actual unknown = new Actual();
        final JSONObject en = expected;
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.englishWitness("com.qinggan.media", "zz", unknown, en);
                    }
                });
        assertEquals(0, unknown.calls, "English values alone cannot hide an unknown actual locale");
    }

    @Test
    void englishWitnessRejectsUnreviewedMapBeforeReadingAndWrongActualValues() throws Exception {
        final Actual actual = new Actual();
        final JSONObject invalid =
                new JSONObject().put("hm_name_bt", "BT Music").put("other", new JSONArray());
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.englishWitness(
                                "com.qinggan.media", "en", actual, invalid);
                    }
                });
        assertEquals(0, actual.calls);
        final JSONObject expected = new JSONObject().put("hm_name_bt", "BT Music");
        actual.value = "蓝牙音乐";
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.englishWitness(
                                "com.qinggan.media", "en", actual, expected);
                    }
                });
        actual.value = "BT Music";
        actual.kind = "array";
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.englishWitness(
                                "com.qinggan.media", "en", actual, expected);
                    }
                });
        actual.kind = "string";
        actual.absent = true;
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.englishWitness(
                                "com.qinggan.media", "en", actual, expected);
                    }
                });
    }
}
