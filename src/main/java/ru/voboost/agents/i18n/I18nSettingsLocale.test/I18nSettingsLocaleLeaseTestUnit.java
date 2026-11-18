package ru.voboost.agents.i18n;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.i18n.en.I18nEnAgent;

class I18nSettingsLocaleLeaseTestUnit {
    public static final class NativeEntry {
        static int originalUpdates;
        static int originalPresenters;
        static String observedSignal;

        public static void update(Locale selected) {
            originalUpdates++;
        }

        public void initialize() {
            originalPresenters++;
        }

        public void signal(String selected) {
            observedSignal = selected;
        }
    }

    private static final class Platform implements I18nSettingsLocale.Platform {
        final Method controller = NativeEntry.class.getMethod("update", Locale.class);
        final Method presenter = NativeEntry.class.getMethod("initialize");
        final Method signal = NativeEntry.class.getMethod("signal", String.class);
        Locale actual = Locale.SIMPLIFIED_CHINESE;
        Locale[] last;
        int updates;
        String projection;
        boolean reject;
        boolean nativeLanguages;

        Platform() throws Exception {}

        public Method controller() {
            return controller;
        }

        public Method presenter() {
            return presenter;
        }

        public Method signal() {
            return signal;
        }

        public boolean nativeRussianArabic() {
            return nativeLanguages;
        }

        public Locale actual() {
            return actual;
        }

        public void update(Locale[] locales) {
            updates++;
            if (reject) throw new IllegalStateException("platform-delivery-rejected");
            last = locales.clone();
            actual = locales[0];
        }

        public void project(Object presenter, String language) {
            projection = language;
        }
    }

    private static final class Hooks implements AgentHookTestFixtures.Recorder {
        final Map<Method, HookCallback> callbacks = new LinkedHashMap<>();
        int installed;
        int removed;
        int rejectAt = -1;
        boolean rejectCleanup;

        public void installed(Method target, HookCallback callback) {
            if (callbacks.containsKey(target))
                throw new AssertionError("competing hook: " + target);
            if (installed++ == rejectAt) throw new IllegalStateException("fixture-hook-rejected");
            callbacks.put(target, callback);
        }

        public void uninstalled(Member target) {
            if (rejectCleanup && ((Method) target).getName().equals("update"))
                throw new IllegalStateException("fixture-unhook-rejected");
            callbacks.remove(target);
            removed++;
        }
    }

    public static final class OwnerContext extends android.content.ContextWrapper {
        int callbacks;

        public OwnerContext() {
            super(null);
        }

        public String getPackageName() {
            return "com.qinggan.app.setting";
        }

        public void registerComponentCallbacks(android.content.ComponentCallbacks callback) {
            callbacks++;
        }

        public void unregisterComponentCallbacks(android.content.ComponentCallbacks callback) {
            callbacks--;
        }
    }

    private static final class Queued extends AgentScheduler {
        final java.util.Queue<Runnable> queued = new java.util.ArrayDeque<>();

        public Task submit(Runnable action) {
            queued.add(action);
            return new Task() {
                public void cancel() {}
            };
        }

        public void runOnMainThreadAndWait(Runnable action) {
            action.run();
        }

        public Task retry(
                RetryPolicy policy,
                RetryStep step,
                TaskRegistration registration,
                RetryCompletion completion) {
            Task task =
                    new Task() {
                        public void cancel() {}
                    };
            if (registration != null) registration.registered(task);
            return task;
        }

        void drain() {
            while (!queued.isEmpty()) queued.remove().run();
        }
    }

    @Test
    void realEnglishHandlerOnlyLifecycleHasSeparateReadinessAndNeverSelectsALanguage()
            throws Exception {
        Hooks hooks = new Hooks();
        Platform platform = new Platform();
        AutoCloseable baseline =
                I18nSettingsLocale.register(
                        "native",
                        null,
                        getClass().getClassLoader(),
                        AgentHookTestFixtures.hookEngine(hooks),
                        platform);
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field singleton = unsafe.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        OwnerContext android =
                (OwnerContext)
                        unsafe.getMethod("allocateInstance", Class.class)
                                .invoke(singleton.get(null), OwnerContext.class);
        Queued scheduler = new Queued();
        AgentContext context =
                AgentFixtureContexts.createDeterministic(
                        "i18n-en",
                        new JSONObject().put("handlerOnly", true),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        android,
                        getClass().getClassLoader(),
                        android.getPackageName(),
                        scheduler);
        final int[] ready = {0};
        final String[] mode = {null};
        final ru.voboost.agents.AgentConfig handlerOnly =
                new ru.voboost.agents.AgentConfig(new JSONObject().put("handlerOnly", true), true);
        I18nEnAgent english = new I18nEnAgent();
        try {
            english.startAsync(
                    context,
                    1,
                    new AgentReadinessCallback() {
                        public void ready(JSONObject details) {
                            ready[0]++;
                            mode[0] = details.optString("mode");
                            // Runtime config delivery holds its controller monitor before entering
                            // onConfigChanged. Readiness must not keep the inverse EN fence.
                            java.util.concurrent.CountDownLatch delivered =
                                    new java.util.concurrent.CountDownLatch(1);
                            Thread delivery =
                                    new Thread(
                                            () -> {
                                                try {
                                                    english.onConfigChanged(handlerOnly);
                                                } finally {
                                                    delivered.countDown();
                                                }
                                            },
                                            "i18n-en-config-delivery-fixture");
                            delivery.setDaemon(true);
                            delivery.start();
                            try {
                                assertTrue(
                                        delivered.await(2, java.util.concurrent.TimeUnit.SECONDS),
                                        "config delivery must progress during readiness"
                                                + " publication");
                            } catch (InterruptedException interrupted) {
                                Thread.currentThread().interrupt();
                                fail(interrupted);
                            }
                        }

                        public void failed(String reason, JSONObject details) {
                            fail(reason);
                        }
                    });
            scheduler.drain();
            assertEquals(1, ready[0]);
            assertEquals("handler-only", mode[0]);
            assertEquals(3, hooks.installed);
            assertEquals(1, android.callbacks);
            assertEquals(0, platform.updates);
            english.stop();
            assertEquals(0, android.callbacks);
            assertEquals(3, hooks.callbacks.size());
            assertEquals(0, platform.updates, "stop must preserve actual selected locale");
        } finally {
            english.stop();
            baseline.close();
        }
    }

    @Test
    void cancelledEnglishHandlerCannotPublishDeferredReadiness() throws Exception {
        Hooks hooks = new Hooks();
        Platform platform = new Platform();
        AutoCloseable baseline =
                I18nSettingsLocale.register(
                        "native",
                        null,
                        getClass().getClassLoader(),
                        AgentHookTestFixtures.hookEngine(hooks),
                        platform);
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field singleton = unsafe.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        OwnerContext android =
                (OwnerContext)
                        unsafe.getMethod("allocateInstance", Class.class)
                                .invoke(singleton.get(null), OwnerContext.class);
        Queued scheduler = new Queued();
        final int[] ready = {0};
        AgentContext context =
                AgentFixtureContexts.createDeterministic(
                        "i18n-en",
                        new JSONObject().put("handlerOnly", true),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        android,
                        getClass().getClassLoader(),
                        android.getPackageName(),
                        scheduler);
        I18nEnAgent english = new I18nEnAgent();
        try {
            english.startAsync(
                    context,
                    1,
                    new AgentReadinessCallback() {
                        public void ready(JSONObject details) {
                            ready[0]++;
                        }

                        public void failed(String reason, JSONObject details) {
                            fail(reason);
                        }
                    });
            scheduler.queued.remove().run(); // Install handler, leaving observer/readiness queued.
            english.stop();
            scheduler.drain();
            assertEquals(0, ready[0]);
            assertEquals(0, android.callbacks);
            assertEquals(3, hooks.callbacks.size());
            assertEquals(0, platform.updates);
        } finally {
            english.stop();
            baseline.close();
        }
    }

    @Test
    void baselineRussianAndEnglishShareOneHookSetAndReleaseOnlyTheirOwnLease() throws Throwable {
        Locale previous = Locale.getDefault();
        Hooks hooks = new Hooks();
        Platform platform = new Platform();
        HookEngine engine = AgentHookTestFixtures.hookEngine(hooks);
        AutoCloseable baseline = null, russian = null, english = null;
        final int[] russianPresenter = {0};
        try {
            Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
            baseline =
                    I18nSettingsLocale.register(
                            "native", null, getClass().getClassLoader(), engine, platform);
            english =
                    I18nSettingsLocale.register(
                            "en", null, getClass().getClassLoader(), engine, platform);
            russian =
                    I18nSettingsLocale.register(
                            "ru",
                            new I18nSettingsLocale.RussianPresenter() {
                                public void before(Object presenter) {
                                    russianPresenter[0]++;
                                }

                                public void after(Object presenter) {}
                            },
                            getClass().getClassLoader(),
                            engine,
                            platform);
            assertEquals(3, hooks.installed);
            assertEquals(3, hooks.callbacks.size());
            assertEquals(0, platform.updates, "registration must never choose a locale");
            hooks.callbacks
                    .get(platform.controller)
                    .invoke(new Object[] {null, new Locale("ru", "RU")});
            assertArrayEquals(new Locale[] {new Locale("ru", "RU"), Locale.ENGLISH}, platform.last);
            hooks.callbacks.get(platform.presenter).invoke(new Object[] {new NativeEntry()});
            assertEquals(1, russianPresenter[0]);
            assertEquals(1, platform.updates, "presenter must not replace selected Russian");
            english.close();
            english = null;
            assertEquals(3, hooks.callbacks.size());
            russian.close();
            russian = null;
            assertEquals(3, hooks.callbacks.size(), "the native baseline remains registered");
            hooks.callbacks.get(platform.controller).invoke(new Object[] {null, Locale.GERMAN});
            assertArrayEquals(new Locale[] {Locale.ENGLISH}, platform.last);
            assertEquals(2, platform.updates);
            baseline.close();
            baseline = null;
            assertEquals(0, hooks.callbacks.size());
            assertEquals(3, hooks.removed);
        } finally {
            if (russian != null) russian.close();
            if (english != null) english.close();
            if (baseline != null) baseline.close();
            Locale.setDefault(previous);
        }
    }

    @Test
    void actualSystemLanguageWinsOverAStaleProcessDefaultWithoutASetter() throws Throwable {
        Locale previous = Locale.getDefault();
        Hooks hooks = new Hooks();
        Platform platform = new Platform();
        AutoCloseable lease =
                I18nSettingsLocale.register(
                        "en",
                        null,
                        getClass().getClassLoader(),
                        AgentHookTestFixtures.hookEngine(hooks),
                        platform);
        try {
            Locale.setDefault(Locale.GERMAN);
            for (Locale actual : new Locale[] {Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE}) {
                platform.actual = actual;
                hooks.callbacks.get(platform.presenter).invoke(new Object[] {new NativeEntry()});
                assertEquals(actual.getLanguage(), platform.projection);
                assertEquals(actual, platform.actual);
                assertEquals(0, platform.updates);
            }
        } finally {
            lease.close();
            Locale.setDefault(previous);
        }
    }

    @Test
    void failedDeliveryAndStaleLeaseCannotAffectAReplacementHookOwner() throws Throwable {
        Hooks hooks = new Hooks();
        Platform platform = new Platform();
        HookEngine engine = AgentHookTestFixtures.hookEngine(hooks);
        AutoCloseable first =
                I18nSettingsLocale.register(
                        "en", null, getClass().getClassLoader(), engine, platform);
        platform.reject = true;
        assertThrows(
                IllegalStateException.class,
                () ->
                        hooks.callbacks
                                .get(platform.controller)
                                .invoke(new Object[] {null, Locale.GERMAN}));
        assertEquals(Locale.SIMPLIFIED_CHINESE, platform.actual);
        first.close();
        AutoCloseable replacement =
                I18nSettingsLocale.register(
                        "en", null, getClass().getClassLoader(), engine, platform);
        try {
            first.close();
            assertEquals(3, hooks.callbacks.size());
            platform.reject = false;
            hooks.callbacks.get(platform.controller).invoke(new Object[] {null, Locale.GERMAN});
            assertEquals(Locale.ENGLISH, platform.actual);
            assertEquals(2, platform.updates);
        } finally {
            replacement.close();
        }
    }

    @Test
    void nativeA11LanguageSelectionsAndSignalsSurviveEnglishActivation() throws Throwable {
        Locale previous = Locale.getDefault();
        Hooks hooks = new Hooks();
        Platform platform = new Platform();
        platform.nativeLanguages = true;
        AutoCloseable lease =
                I18nSettingsLocale.register(
                        "en",
                        null,
                        getClass().getClassLoader(),
                        AgentHookTestFixtures.hookEngine(hooks),
                        platform);
        try {
            for (Locale selected :
                    new Locale[] {
                        Locale.ENGLISH,
                        Locale.SIMPLIFIED_CHINESE,
                        new Locale("ru"),
                        new Locale("ar")
                    }) {
                Locale.setDefault(selected);
                platform.actual = selected;
                int before = NativeEntry.originalUpdates;
                hooks.callbacks.get(platform.controller).invoke(new Object[] {null, selected});
                assertEquals(before + 1, NativeEntry.originalUpdates);
                assertEquals(0, platform.updates);
                hooks.callbacks
                        .get(platform.signal)
                        .invoke(new Object[] {new NativeEntry(), selected.getLanguage()});
                assertEquals(selected.getLanguage(), NativeEntry.observedSignal);
                int beforePresenter = NativeEntry.originalPresenters;
                hooks.callbacks.get(platform.presenter).invoke(new Object[] {new NativeEntry()});
                assertEquals(beforePresenter + 1, NativeEntry.originalPresenters);
                assertNull(platform.projection);
                assertEquals(selected, platform.actual);
                assertEquals(0, platform.updates);
            }
            hooks.callbacks.get(platform.signal).invoke(new Object[] {new NativeEntry(), "de"});
            assertEquals("en", NativeEntry.observedSignal);
        } finally {
            lease.close();
            Locale.setDefault(previous);
        }
    }

    @Test
    void partialHookInstallationRollsBackBeforeAReplacementCanRegister() throws Exception {
        Hooks hooks = new Hooks();
        Platform platform = new Platform();
        hooks.rejectAt = 1;
        HookEngine engine = AgentHookTestFixtures.hookEngine(hooks);
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nSettingsLocale.register(
                                "en", null, getClass().getClassLoader(), engine, platform));
        assertTrue(hooks.callbacks.isEmpty());
        hooks.rejectAt = -1;
        AutoCloseable replacement =
                I18nSettingsLocale.register(
                        "en", null, getClass().getClassLoader(), engine, platform);
        try {
            assertEquals(3, hooks.callbacks.size());
        } finally {
            replacement.close();
        }
    }

    @Test
    void incompleteUnhookCanBeRetriedByTheSameLeaseBeforeAReplacementRegisters() throws Exception {
        Hooks hooks = new Hooks();
        Platform platform = new Platform();
        HookEngine engine = AgentHookTestFixtures.hookEngine(hooks);
        AutoCloseable lease =
                I18nSettingsLocale.register(
                        "en", null, getClass().getClassLoader(), engine, platform);
        hooks.rejectCleanup = true;
        assertThrows(IllegalStateException.class, lease::close);
        assertEquals(1, hooks.callbacks.size());
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nSettingsLocale.register(
                                "en", null, getClass().getClassLoader(), engine, platform));
        assertEquals(3, hooks.installed);
        hooks.rejectCleanup = false;
        lease.close();
        assertTrue(
                hooks.callbacks.isEmpty(), "the same cleanup token must release its residual hook");
        AutoCloseable replacement =
                I18nSettingsLocale.register(
                        "en", null, getClass().getClassLoader(), engine, platform);
        try {
            lease.close();
            assertEquals(3, hooks.callbacks.size());
            assertEquals(6, hooks.installed);
        } finally {
            replacement.close();
        }
    }

    @Test
    void productionBaselineAdapterJoinsTheExistingOwnerAndRetainsItsLease() throws Exception {
        Hooks hooks = new Hooks();
        Platform platform = new Platform();
        HookEngine engine = AgentHookTestFixtures.hookEngine(hooks);
        AutoCloseable english =
                I18nSettingsLocale.register(
                        "en", null, getClass().getClassLoader(), engine, platform);
        Class<?> adapter = Class.forName("ru.voboost.ui.qinggan.OemLanguageFallback");
        java.lang.reflect.Constructor<?> constructor =
                adapter.getDeclaredConstructor(
                        HookEngine.class,
                        Method.class,
                        Method.class,
                        Method.class,
                        Method.class,
                        Method.class);
        constructor.setAccessible(true);
        Object baseline =
                constructor.newInstance(
                        engine,
                        platform.controller,
                        platform.presenter,
                        platform.signal,
                        platform.controller,
                        platform.controller);
        AgentContext context = AgentHookTestFixtures.context("ui-qinggan", engine);
        java.lang.reflect.Field loader =
                AgentContext.class.getDeclaredField("targetClassLoaderOverride");
        loader.setAccessible(true);
        loader.set(context, getClass().getClassLoader());
        java.lang.reflect.Field shared = adapter.getDeclaredField("sharedContext");
        shared.setAccessible(true);
        shared.set(baseline, context);
        Method start = adapter.getDeclaredMethod("start"),
                close = adapter.getDeclaredMethod("close");
        start.setAccessible(true);
        close.setAccessible(true);
        try {
            assertEquals(Boolean.TRUE, start.invoke(baseline));
            assertEquals(3, hooks.installed, "the production adapter must not add competing hooks");
            assertEquals(0, platform.updates);
            english.close();
            assertEquals(3, hooks.callbacks.size(), "the baseline retains its independent lease");
            close.invoke(baseline);
            assertTrue(hooks.callbacks.isEmpty());
        } finally {
            english.close();
            close.invoke(baseline);
        }
    }
}
