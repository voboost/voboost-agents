package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookCallback;

/** Original bodies mirror the retained A9 EN/ZH/unknown branch contract.
 * These are hook/control-flow tests, not an OEM APK/device acceptance claim. */
@RunWith(RobolectricTestRunner.class)
public class OemLanguageFallbackTest {
    public static class Owner {
        static int radio, qg, sp, signal, updates;
        static boolean rejectUpdate, rejectPlatform;
        static android.content.res.Configuration actual = new android.content.res.Configuration();
        public static Owner service() { return new Owner(); }
        public android.content.res.Configuration configuration() { return new android.content.res.Configuration(actual); }
        public static void update(Locale locale) {
            updates++;
            if (!rejectPlatform) actual.setLocales(new android.os.LocaleList(locale));
            if (rejectUpdate) return;
            if ("zh".equals(locale.getLanguage())) Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
            else if ("en".equals(locale.getLanguage())) Locale.setDefault(Locale.ENGLISH);
        }
        public void presenter() {
            radio = "en".equals(Locale.getDefault().getLanguage()) ? 1 : 0;
            qg = radio; sp = radio;
        }
        public void signal(String language) {
            signal = "zh".equals(language) ? 0 : "en".equals(language) ? 1 : -1;
        }
    }
    @Test public void unknownUsesExistingEnglishBranchAndKeepsRadioConfigAndSignalsCoherent() throws Throwable {
        Locale previous = Locale.getDefault();
        Map<Method, HookCallback> callbacks = new LinkedHashMap<>();
        int[] removed = {0};
        Method update = Owner.class.getMethod("update", Locale.class);
        Method presenter = Owner.class.getMethod("presenter");
        Method signal = Owner.class.getMethod("signal", String.class);
        AgentContext context = context(callbacks, removed, -1);
        OemLanguageFallback fallback = new OemLanguageFallback(context.hooker(), update, presenter, signal, Owner.class.getMethod("service"), Owner.class.getMethod("configuration"));
        Owner owner = new Owner(); Owner.rejectUpdate = false; Owner.rejectPlatform = false;
        try {
            assertTrue(fallback.start());
            assertTrue(fallback.start());
            assertEquals(3, callbacks.size());
            for (Locale unknown : new Locale[] {Locale.GERMAN, new Locale("ru", "RU"), new Locale("es")}) {
                Locale.setDefault(unknown);
                callbacks.get(presenter).invoke(new Object[] {owner});
                assertEquals(Locale.ENGLISH, Locale.getDefault());
                assertEquals(1, Owner.radio); assertEquals(1, Owner.qg); assertEquals(1, Owner.sp);
                callbacks.get(signal).invoke(new Object[] {owner, unknown.getLanguage()});
                assertEquals(1, Owner.signal);
                Locale.setDefault(unknown);
                callbacks.get(update).invoke(new Object[] {null, unknown});
                assertEquals(Locale.ENGLISH, Locale.getDefault());
            }
            for (Locale manual : new Locale[] {Locale.SIMPLIFIED_CHINESE, Locale.ENGLISH}) {
                Locale.setDefault(manual);
                int before = Owner.updates;
                callbacks.get(presenter).invoke(new Object[] {owner});
                assertEquals("manual selection invokes no locale setter", before, Owner.updates);
                assertEquals(manual, Locale.getDefault());
                int expected = manual.equals(Locale.ENGLISH) ? 1 : 0;
                assertEquals(expected, Owner.radio); assertEquals(expected, Owner.qg); assertEquals(expected, Owner.sp);
                callbacks.get(signal).invoke(new Object[] {owner, manual.getLanguage()});
                assertEquals(expected, Owner.signal);
            }
            Locale.setDefault(Locale.GERMAN); Owner.rejectUpdate = true; Owner.rejectPlatform = true;
            Owner.actual.setLocales(new android.os.LocaleList(Locale.GERMAN));
            Owner.radio = Owner.qg = Owner.sp = 7;
            callbacks.get(presenter).invoke(new Object[] {owner});
            assertEquals("failed EN delivery never reaches contradictory Chinese fallback", 7, Owner.radio);
            assertEquals(7, Owner.qg); assertEquals(7, Owner.sp);
            fallback.close(); assertEquals(3, removed[0]);
            Owner.rejectUpdate = false;
            callbacks.get(presenter).invoke(new Object[] {owner});
            assertEquals("retained callbacks are inert after stop", 0, Owner.radio);
        } finally { fallback.close(); Owner.rejectUpdate = false; Locale.setDefault(previous); }
    }
    @Test public void partialHookAdmissionRollsBackBeforeAnyCallbackBecomesActive() throws Throwable {
        Map<Method, HookCallback> callbacks = new LinkedHashMap<>(); int[] removed = {0};
        AgentContext context = context(callbacks, removed, 1);
        OemLanguageFallback fallback = new OemLanguageFallback(context.hooker(),
                Owner.class.getMethod("update", Locale.class), Owner.class.getMethod("presenter"),
                Owner.class.getMethod("signal", String.class), Owner.class.getMethod("service"), Owner.class.getMethod("configuration"));
        assertFalse(fallback.start()); assertEquals(2, removed[0]);
        assertNotNull("exact fixture methods admit independently of APK identity", OemLanguageFallback.open(context));
    }
    @Test public void jvmEnglishWithoutPlatformDeliveryDoesNotPermitChinesePresenterWrites() throws Throwable {
        Locale previous = Locale.getDefault();
        Map<Method, HookCallback> callbacks = new LinkedHashMap<>();
        Method presenter = Owner.class.getMethod("presenter");
        AgentContext context = context(callbacks, new int[1], -1);
        OemLanguageFallback fallback = new OemLanguageFallback(context.hooker(), Owner.class.getMethod("update", Locale.class), presenter, Owner.class.getMethod("signal", String.class), Owner.class.getMethod("service"), Owner.class.getMethod("configuration"));
        try {
            Owner.rejectUpdate = false; Owner.rejectPlatform = true;
            Owner.actual.setLocales(new android.os.LocaleList(Locale.GERMAN));
            Owner.radio = Owner.qg = Owner.sp = 7;
            Locale.setDefault(Locale.GERMAN);
            assertTrue(fallback.start());
            callbacks.get(presenter).invoke(new Object[] {new Owner()});
            assertEquals(Locale.ENGLISH, Locale.getDefault());
            assertEquals("de", Owner.actual.getLocales().get(0).getLanguage());
            assertEquals(7, Owner.radio); assertEquals(7, Owner.qg); assertEquals(7, Owner.sp);
            // A platform English readback cannot authorize the presenter's Chinese JVM branch.
            Owner.rejectUpdate = true; Owner.rejectPlatform = false;
            Locale.setDefault(Locale.GERMAN);
            callbacks.get(presenter).invoke(new Object[] {new Owner()});
            assertEquals("en", Owner.actual.getLocales().get(0).getLanguage());
            assertEquals(Locale.GERMAN, Locale.getDefault());
            assertEquals(7, Owner.radio); assertEquals(7, Owner.qg); assertEquals(7, Owner.sp);
        } finally { fallback.close(); Owner.rejectUpdate = false; Owner.rejectPlatform = false; Locale.setDefault(previous); }
    }

    @Test @org.robolectric.annotation.Config(sdk = 30)
    public void exactCapabilitiesAdmitDifferentSdkAndFixtureApk() {
        assertNotNull(OemLanguageFallback.open(context(new LinkedHashMap<Method, HookCallback>(), new int[1], -1)));
    }

    public static class A11Locales {
        private static final android.os.LocaleList RULocales = new android.os.LocaleList(new Locale("ru"));
        private static final android.os.LocaleList ARLocales = new android.os.LocaleList(new Locale("ar"));
        public static void updateLanguageFor8155(Locale locale) { Owner.update(locale); }
    }
    public static class PartialLocales {
        private static final android.os.LocaleList RULocales = new android.os.LocaleList(new Locale("ru"));
        public static void updateLanguageFor8155(Locale locale) { }
    }
    public static class WrongLocales {
        private static final android.os.LocaleList RULocales = new android.os.LocaleList(Locale.ENGLISH);
        private static final android.os.LocaleList ARLocales = new android.os.LocaleList(new Locale("ar"));
        public static void updateLanguageFor8155(Locale locale) { }
    }
    public static class A11App {
        private final java.util.Map<Integer, Object> languageSignalMap = new java.util.HashMap<>();
        private boolean supportAPALanguageSignal() { return true; }
        private void sendLanguageSignal(String locale) { new Owner().signal(locale); }
    }
    public static class PartialApp {
        private final java.util.Map<Integer, Object> languageSignalMap = new java.util.HashMap<>();
        private void sendLanguageSignal(String locale) { }
    }
    public static class BadSetter {
        public void updateLanguageFor8155(Locale locale) { }
    }
    @Test public void a11NativeRussianArabicRemainUnchangedAndPartialContractsReject() throws Throwable {
        Map<Method, HookCallback> callbacks = new LinkedHashMap<>();
        AgentContext context = context(callbacks, new int[1], -1);
        Class<?> presenter = com.qinggan.app.setting.module.display.presenter.DisplayPresenter.class;
        assertNull(OemLanguageFallback.probe(context, A11Locales.class, presenter, PartialApp.class));
        assertNull(OemLanguageFallback.probe(context, BadSetter.class, presenter, A11App.class));
        assertNull(OemLanguageFallback.probe(context, PartialLocales.class, presenter, A11App.class));
        assertNull(OemLanguageFallback.probe(context, WrongLocales.class, presenter, A11App.class));
        assertNull(OemLanguageFallback.probe(context, A11Locales.class, String.class, A11App.class));
        OemLanguageFallback fallback = OemLanguageFallback.probe(context, A11Locales.class, presenter, A11App.class);
        assertNotNull(fallback);
        Locale previous = Locale.getDefault();
        try {
            assertTrue(fallback.start());
            Method update = A11Locales.class.getMethod("updateLanguageFor8155", Locale.class);
            Owner.rejectUpdate = false; Owner.rejectPlatform = false;
            for (Locale locale : new Locale[] {new Locale("ru"), new Locale("ar")}) {
                Locale.setDefault(locale);
                int before = Owner.updates;
                callbacks.get(presenter.getDeclaredMethod("initLangaugeValues")).invoke(new Object[] {presenter.newInstance()});
                assertEquals(before, Owner.updates);
                callbacks.get(update).invoke(new Object[] {null, locale});
                assertEquals(locale, Owner.actual.getLocales().get(0));
            }
        } finally { fallback.close(); Locale.setDefault(previous); }
    }

    @Test public void admittedRussianTranslationIsNotProjectedToEnglish() throws Throwable {
        final Locale russian = new Locale("ru", "RU");
        Locale previous = Locale.getDefault();
        AutoCloseable provider = ru.voboost.ui.SystemLanguage.registerAvailability("0000000000000000000000000000000000000000000000000000000000000000", new ru.voboost.ui.SystemLanguage.Availability() {
            public boolean supports(String language) { return "ru".equals(language); }
        });
        Map<Method, HookCallback> callbacks = new LinkedHashMap<>();
        AgentContext context = context(callbacks, new int[1], -1);
        Method update = Owner.class.getMethod("update", Locale.class);
        Method presenter = Owner.class.getMethod("presenter");
        OemLanguageFallback fallback = new OemLanguageFallback(context.hooker(), update, presenter, Owner.class.getMethod("signal", String.class), Owner.class.getMethod("service"), Owner.class.getMethod("configuration"));
        try {
            Owner.rejectUpdate = false; Owner.rejectPlatform = false;
            Locale.setDefault(russian);
            assertTrue(fallback.start());
            int before = Owner.updates;
            callbacks.get(presenter).invoke(new Object[] {new Owner()});
            assertEquals(before, Owner.updates);
            callbacks.get(update).invoke(new Object[] {null, russian});
            assertEquals(russian, Owner.actual.getLocales().get(0));
        } finally { fallback.close(); provider.close(); Locale.setDefault(previous); }
    }

    private static AgentContext context(Map<Method, HookCallback> callbacks, int[] removed, int failAt) {
        return AgentFixtureContexts.createWithHooks("ui-qinggan", new JSONObject(),
            AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
            RuntimeEnvironment.getApplication(), RuntimeEnvironment.getApplication().getClassLoader(),
            "com.qinggan.app.setting", new AgentFixtureContexts.Hooks() {
                int index;
                @Override public Method hook(Member target, Object callback, Method invocation) {
                    callbacks.put((Method) target, (HookCallback) callback);
                    return index++ == failAt ? null : (Method) target;
                }
                @Override public boolean unhook(Member target) { removed[0]++; return true; }
            });
    }
}
