package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import android.app.Application;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Looper;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPackageManager;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentFaultCapture;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentStartHandle;

/**
 * Post-ready terminal lifecycle of the real launcher agent through the REAL
 * public startAsync bootstrap: a genuine invalid replacement config published
 * through the public onConfigChanged entry fences the runtime, publishes
 * exactly one terminal fault through the wrapped fault channel, retains the
 * runtime when exactly one hook close fails, and clears every retained
 * reference after a successful stop retry.
 */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public final class LauncherAppsPostReadyTerminalLifecycleTest {

    @org.junit.After
    public void resetRenderingStockFixture() {
        com.qinggan.launcher.base.utils.AppUtils.renderingStockResources = null;
    }

    @org.robolectric.annotation.Implements(
            className = "android.app.ActivityThread",
            isInAndroidSdk = false)
    public static final class ApplicationBoundary
            extends org.robolectric.shadows.ShadowActivityThread {
        static volatile boolean available;

        @org.robolectric.annotation.Implementation
        protected static Application currentApplication() {
            return available ? RuntimeEnvironment.getApplication() : null;
        }
    }

    @Test
    @org.robolectric.annotation.Config(sdk = 28, shadows = ApplicationBoundary.class)
    @org.robolectric.annotation.LooperMode(org.robolectric.annotation.LooperMode.Mode.PAUSED)
    public void applicationBecomesAvailableBeforeMainBootstrap() throws Throwable {
        final Application application = RuntimeEnvironment.getApplication();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(
                application.getSharedPreferences("launcher-oem-bind", 0));
        seedStockScreen(0, "stock.delayed.main");
        seedStockScreen(1, "stock.delayed.second");
        final RecordingHooks hooks = new RecordingHooks();
        final ru.voboost.agents.AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher",
                        hooks);
        Field override =
                ru.voboost.agents.AgentContext.class.getDeclaredField("androidContextOverride");
        override.setAccessible(true);
        override.set(context, null);
        Field host = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        host.setAccessible(true);
        host.set(null, com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader());
        final LauncherAppsAgent agent = new LauncherAppsAgent();
        final AtomicReference<String> readiness = new AtomicReference<String>();
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        ApplicationBoundary.available = false;
        Thread worker =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    agent.startAsync(
                                            context,
                                            1L,
                                            new AgentReadinessCallback() {
                                                @Override
                                                public void ready(JSONObject details) {
                                                    readiness.set("ready");
                                                }

                                                @Override
                                                public void failed(
                                                        String reason, JSONObject details) {
                                                    readiness.set("failed:" + reason);
                                                }
                                            });
                                } catch (Throwable error) {
                                    failure.set(error);
                                }
                            }
                        });
        worker.start();
        worker.join(5000L);
        assertTrue("worker must finish before Application exists", !worker.isAlive());
        assertNull(failure.get());
        assertNull("context must be resolved in queued bootstrap", readiness.get());
        ApplicationBoundary.available = true;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!"ready".equals(readiness.get()) && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertEquals("ready", readiness.get());
        agent.stop();
        assertNull(runtimeOf(agent));
    }

    @Test
    @org.robolectric.annotation.Config(sdk = 28, shadows = ApplicationBoundary.class)
    @org.robolectric.annotation.LooperMode(org.robolectric.annotation.LooperMode.Mode.PAUSED)
    public void unavailableApplicationAtMainBootstrapReportsExactFailureAndStopsWithoutRuntime()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(
                application.getSharedPreferences("launcher-oem-context-missing", 0));
        RecordingHooks hooks = new RecordingHooks();
        ru.voboost.agents.AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher",
                        hooks);
        Field override =
                ru.voboost.agents.AgentContext.class.getDeclaredField("androidContextOverride");
        override.setAccessible(true);
        override.set(context, null);
        Field host = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        host.setAccessible(true);
        Object previous = host.get(null);
        host.set(null, com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader());
        LauncherAppsAgent agent = new LauncherAppsAgent();
        AtomicReference<String> outcome = new AtomicReference<>();
        try {
            ApplicationBoundary.available = false;
            agent.startAsync(
                    context,
                    1L,
                    new AgentReadinessCallback() {
                        @Override
                        public void ready(JSONObject details) {
                            outcome.set("ready");
                        }

                        @Override
                        public void failed(String reason, JSONObject details) {
                            outcome.set("failed:" + reason);
                        }
                    });
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (outcome.get() == null && System.nanoTime() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                Thread.sleep(20L);
            }
            assertEquals("failed:android-context-unavailable", outcome.get());
            assertNull("no runtime was ever admitted without Application", runtimeOf(agent));
            agent.stop();
            assertNull(runtimeOf(agent));
        } finally {
            agent.stop();
            host.set(null, previous);
            ApplicationBoundary.available = true;
        }
    }

    private static final class RecordingHooks implements AgentFixtureContexts.Hooks {
        final List<String> events = new CopyOnWriteArrayList<String>();
        final AtomicInteger unhookFailuresRemaining = new AtomicInteger();
        final java.util.Map<java.lang.reflect.Method, Object> callbacks =
                new java.util.LinkedHashMap<>();

        @Override
        public java.lang.reflect.Method hook(
                java.lang.reflect.Member target,
                Object callback,
                java.lang.reflect.Method callbackMethod) {
            events.add("hook");
            callbacks.put((java.lang.reflect.Method) target, callback);
            return (java.lang.reflect.Method) target;
        }

        @Override
        public boolean unhook(java.lang.reflect.Member target) {
            if (unhookFailuresRemaining.getAndDecrement() > 0) {
                events.add("unhook-failed");
                return false;
            }
            events.add("unhook");
            return true;
        }
    }

    @Test
    public void invalidReplacementConfigAfterReadyFencesPublishesOnceRetainsAndRetries()
            throws Throwable {
        final Application application = RuntimeEnvironment.getApplication();
        installManagedPackage(
                Shadows.shadowOf(application.getPackageManager()), "terminal.app", "Terminal");
        final SharedPreferences oem = application.getSharedPreferences("launcher-oem-bind", 0);
        oem.edit().clear().commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(oem);
        seedStockScreen(0, "stock.terminal.main");
        seedStockScreen(1, "stock.terminal.second");

        final RecordingHooks hooks = new RecordingHooks();
        final AgentFaultCapture faults = AgentFaultCapture.create();
        final AtomicReference<String> readiness = new AtomicReference<String>();

        LauncherAppsAgent agent = new LauncherAppsAgent();
        ru.voboost.agents.AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher",
                        hooks);
        faults.bindTo(context);
        AgentStartHandle handle =
                agent.startAsync(
                        context,
                        12L,
                        new AgentReadinessCallback() {
                            @Override
                            public void ready(JSONObject details) {
                                readiness.set("ready");
                            }

                            @Override
                            public void failed(String reason, JSONObject details) {
                                readiness.set("failed:" + reason);
                            }
                        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!"ready".equals(readiness.get()) && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertEquals("ready", readiness.get());
        assertTrue(hooks.events.size() > 0);

        // The terminal producer: an invalid replacement config through the
        // public onConfigChanged entry, with exactly one failing hook close.
        hooks.unhookFailuresRemaining.set(1);
        agent.onConfigChanged(
                new AgentConfig(new JSONObject().put("unexpected-field", Boolean.TRUE), true));

        // Exactly one terminal fault is published through the fault channel.
        deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (faults.terminalReports() < 1 && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertEquals(1, faults.terminalReports());
        assertEquals("launcher-runtime", faults.lastTerminalKey());
        assertEquals("invalid-launcher-config-fields", faults.lastTerminalReason());
        // Readiness terminal is never invoked twice.
        assertEquals("ready", readiness.get());

        // The quiesce fenced mutations and retained the runtime for retry
        // because the hook close failed exactly once.
        LauncherAppsRuntime retainedRuntime = runtimeOf(agent);
        assertNotNull(
                "a failed terminal cleanup must retain the runtime for retry", retainedRuntime);
        assertTrue(mutationsFenced(retainedRuntime));
        assertEquals(1, count(hooks.events, "unhook-failed"));

        // A second identical fault must not publish again (one-shot fence).
        agent.onConfigChanged(
                new AgentConfig(new JSONObject().put("unexpected-field", Boolean.TRUE), true));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, faults.terminalReports());

        // Stop retry: cleanup completes and releases every retained reference.
        hooks.unhookFailuresRemaining.set(0);
        agent.stop();
        assertNull(runtimeOf(agent));
        assertNull(agentField(agent, "agentContext"));
        assertNull(agentField(agent, "readiness"));
        assertEquals(count(hooks.events, "hook"), count(hooks.events, "unhook"));
        assertTrue(
                application.getSharedPreferences("voboost_launcher_state", 0).getAll().isEmpty());
    }

    @Test
    public void cleanStopAfterReadyReleasesOwnershipWithoutTerminalFault() throws Throwable {
        final Application application = RuntimeEnvironment.getApplication();
        installManagedPackage(
                Shadows.shadowOf(application.getPackageManager()), "clean.app", "Clean");
        final SharedPreferences oem = application.getSharedPreferences("launcher-oem-bind", 0);
        oem.edit().clear().commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(oem);
        seedStockScreen(0, "stock.clean.main");
        seedStockScreen(1, "stock.clean.second");

        final RecordingHooks hooks = new RecordingHooks();
        final AgentFaultCapture faults = AgentFaultCapture.create();
        final AtomicReference<String> readiness = new AtomicReference<String>();

        LauncherAppsAgent agent = new LauncherAppsAgent();
        ru.voboost.agents.AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher",
                        hooks);
        faults.bindTo(context);
        AgentStartHandle handle =
                agent.startAsync(
                        context,
                        12L,
                        new AgentReadinessCallback() {
                            @Override
                            public void ready(JSONObject details) {
                                readiness.set("ready");
                            }

                            @Override
                            public void failed(String reason, JSONObject details) {
                                readiness.set("failed:" + reason);
                            }
                        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!"ready".equals(readiness.get()) && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertEquals("ready", readiness.get());

        agent.stop();
        assertNull(runtimeOf(agent));
        assertNull(agentField(agent, "agentContext"));
        assertEquals(count(hooks.events, "hook"), count(hooks.events, "unhook"));
        assertEquals(0, faults.terminalReports());
        assertTrue(
                application.getSharedPreferences("voboost_launcher_state", 0).getAll().isEmpty());
    }

    @Test
    public void allFourInstalledBinderCallbacksShieldOnlyKnownOwnedIdentity() throws Throwable {
        final Application application = RuntimeEnvironment.getApplication();
        installManagedPackage(
                Shadows.shadowOf(application.getPackageManager()), "shield.app", "Shield");
        final SharedPreferences oem = application.getSharedPreferences("launcher-oem-bind", 0);
        oem.edit().clear().commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(oem);
        seedStockScreen(0, "stock.shield.main");
        seedStockScreen(1, "stock.shield.second");

        final RecordingHooks hooks = new RecordingHooks();
        final AgentFaultCapture faults = AgentFaultCapture.create();
        final AtomicReference<String> readiness = new AtomicReference<String>();

        LauncherAppsAgent agent = new LauncherAppsAgent();
        ru.voboost.agents.AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher",
                        hooks);
        faults.bindTo(context);
        AgentStartHandle handle =
                agent.startAsync(
                        context,
                        12L,
                        new AgentReadinessCallback() {
                            @Override
                            public void ready(JSONObject details) {
                                readiness.set("ready");
                            }

                            @Override
                            public void failed(String reason, JSONObject details) {
                                readiness.set("failed:" + reason);
                            }
                        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!"ready".equals(readiness.get()) && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertEquals("ready", readiness.get());

        LauncherAppsRuntime runtime = runtimeOf(agent);
        Field registryField = LauncherAppsRuntime.class.getDeclaredField("registry");
        registryField.setAccessible(true);
        LauncherAppsItemRegistry registry = (LauncherAppsItemRegistry) registryField.get(runtime);
        com.qinggan.launcher.base.bean.AppBean owned =
                new com.qinggan.launcher.base.bean.AppBean(0, 0, "shield.app");
        registry.register(
                owned,
                new LauncherAppsInstalledAppDescriptor(
                        "shield.app", "shield.app/.Main", "Shield", 1),
                1);
        java.util.List<com.qinggan.launcher.base.bean.AppBean> beans = new java.util.ArrayList<>();
        beans.add(owned);
        com.qinggan.launcher.base.adapter.AllAppAdapter adapter =
                new com.qinggan.launcher.base.adapter.AllAppAdapter(beans);
        Class<?> holderClass =
                Class.forName("com.qinggan.launcher.base.adapter.AllAppAdapter$AppViewHolder");
        java.lang.reflect.Constructor<?> holderConstructor =
                holderClass.getDeclaredConstructor(
                        android.view.View.class,
                        android.view.View.class,
                        android.widget.TextView.class);
        holderConstructor.setAccessible(true);
        android.view.View item = new android.view.View(application);
        Object holder =
                holderConstructor.newInstance(
                        item,
                        new android.view.View(application),
                        new android.widget.TextView(application));
        runtime.fenceMutations("test-terminal-failure");
        int tested = 0;
        for (java.util.Map.Entry<java.lang.reflect.Method, Object> entry :
                hooks.callbacks.entrySet()) {
            java.lang.reflect.Method target = entry.getKey();
            if (target.getDeclaringClass() != adapter.getClass()
                    || !target.getName().equals("onBindViewHolder")) continue;
            Object[] args =
                    target.getParameterTypes().length == 2
                            ? new Object[] {adapter, holder, 0}
                            : new Object[] {adapter, holder, 0, java.util.Collections.emptyList()};
            item.setVisibility(android.view.View.VISIBLE);
            assertNull(((ru.voboost.agents.HookCallback) entry.getValue()).invoke(args));
            assertEquals(android.view.View.INVISIBLE, item.getVisibility());
            assertNull("synthetic owned bean must never enter OEM binder", item.getTag());
            tested++;
        }
        assertEquals(
                "all typed/erased two/three-argument requests must keep shield outside fence",
                4,
                tested);
        // An unregistered zero-resource bean is NOT adopted or silently hidden.
        beans.set(0, new com.qinggan.launcher.base.bean.AppBean(0, 0, "shield.app"));
        for (java.util.Map.Entry<java.lang.reflect.Method, Object> entry :
                hooks.callbacks.entrySet()) {
            java.lang.reflect.Method target = entry.getKey();
            if (target.getDeclaringClass() != adapter.getClass()
                    || !target.getName().equals("onBindViewHolder")) continue;
            Object[] args =
                    target.getParameterTypes().length == 2
                            ? new Object[] {adapter, holder, 0}
                            : new Object[] {adapter, holder, 0, java.util.Collections.emptyList()};
            boolean originalFailed = false;
            try {
                ((ru.voboost.agents.HookCallback) entry.getValue()).invoke(args);
            } catch (android.content.res.Resources.NotFoundException expected) {
                originalFailed = true;
            }
            assertTrue("unknown OEM identity retains its original outcome", originalFailed);
        }
        agent.stop();
    }

    @Test
    public void rollbackFailureRetainsHooksRegistryAndCapabilitiesUntilRetry() throws Throwable {
        final Application application = RuntimeEnvironment.getApplication();
        installManagedPackage(
                Shadows.shadowOf(application.getPackageManager()), "retry.app", "Retry");
        final SharedPreferences oem = application.getSharedPreferences("launcher-oem-bind", 0);
        oem.edit().clear().commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(oem);
        seedStockScreen(0, "stock.retry.main");
        seedStockScreen(1, "stock.retry.second");

        final RecordingHooks hooks = new RecordingHooks();
        final AgentFaultCapture faults = AgentFaultCapture.create();
        final AtomicReference<String> readiness = new AtomicReference<String>();

        LauncherAppsAgent agent = new LauncherAppsAgent();
        ru.voboost.agents.AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher",
                        hooks);
        faults.bindTo(context);
        AgentStartHandle handle =
                agent.startAsync(
                        context,
                        12L,
                        new AgentReadinessCallback() {
                            @Override
                            public void ready(JSONObject details) {
                                readiness.set("ready");
                            }

                            @Override
                            public void failed(String reason, JSONObject details) {
                                readiness.set("failed:" + reason);
                            }
                        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!"ready".equals(readiness.get()) && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertEquals("ready", readiness.get());

        LauncherAppsRuntime runtime = runtimeOf(agent);
        Field accountField = LauncherAppsRuntime.class.getDeclaredField("currentAccount");
        accountField.setAccessible(true);
        Object originalAccount = accountField.get(runtime);
        accountField.set(runtime, new LauncherAppsAccountScope("guest", new Object()));
        Field registryField = LauncherAppsRuntime.class.getDeclaredField("registry");
        registryField.setAccessible(true);
        LauncherAppsItemRegistry registry = (LauncherAppsItemRegistry) registryField.get(runtime);
        Object owned = new Object();
        registry.register(
                owned,
                new LauncherAppsInstalledAppDescriptor("retry.app", "retry.app/.Main", "Retry", 1),
                1);
        boolean failed = false;
        try {
            agent.stop();
        } catch (RuntimeException expected) {
            failed = true;
        }
        assertTrue("rollback failure must surface", failed);
        assertTrue("hooks remain while rollback failed", count(hooks.events, "unhook") == 0);
        assertNotNull("owned identity authority survives", registry.find(owned));
        assertNotNull("runtime retained for retry", runtimeOf(agent));
        Field capabilitiesField = LauncherAppsRuntime.class.getDeclaredField("capabilities");
        capabilitiesField.setAccessible(true);
        assertNotNull(capabilitiesField.get(runtime));
        accountField.set(runtime, originalAccount);
        agent.stop();
        assertNull(runtimeOf(agent));
        assertNull(registry.find(owned));
        assertEquals(count(hooks.events, "hook"), count(hooks.events, "unhook"));
    }

    // ------------------------------------------------------------------
    // fixtures
    // ------------------------------------------------------------------

    private static LauncherAppsRuntime runtimeOf(LauncherAppsAgent agent) throws Exception {
        return (LauncherAppsRuntime) agentField(agent, "runtime");
    }

    private static boolean mutationsFenced(LauncherAppsRuntime runtime) throws Exception {
        Field f = LauncherAppsRuntime.class.getDeclaredField("mutationFenced");
        f.setAccessible(true);
        return f.getBoolean(runtime);
    }

    private static Object agentField(LauncherAppsAgent agent, String name) throws Exception {
        Field f = LauncherAppsAgent.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(agent);
    }

    private static int count(List<String> events, String tag) {
        int found = 0;
        for (String entry : events) if (entry.equals(tag)) found++;
        return found;
    }

    private static void seedStockScreen(int screenId, String packageName) throws Throwable {
        List<com.qinggan.launcher.base.bean.AppBean> apps =
                com.qinggan.launcher.base.allapp.AllAppDataManager.getAllApps(screenId);
        apps.clear();
        Application app = RuntimeEnvironment.getApplication();
        int frame =
                app.getResources()
                        .getIdentifier("folder_hotseat", "drawable", app.getPackageName());
        int body =
                app.getResources()
                        .getIdentifier("ic_app_cloudapp_main", "drawable", app.getPackageName());
        assertTrue("stock render fixture resources", frame != 0 && body != 0);
        com.qinggan.launcher.base.utils.AppUtils.renderingStockResources = new int[] {frame, body};
        com.qinggan.launcher.base.bean.AppBean bean =
                new com.qinggan.launcher.base.bean.AppBean(body, android.R.string.ok, packageName);
        java.lang.reflect.Method setter = bean.getClass().getMethod("setSubType", String.class);
        setter.setAccessible(true);
        setter.invoke(bean, packageName);
        apps.add(bean);
        if (screenId == 1) {
            Application application = RuntimeEnvironment.getApplication();
            int music =
                    application
                            .getResources()
                            .getIdentifier(
                                    "all_app_music_second",
                                    "drawable",
                                    application.getPackageName());
            com.qinggan.launcher.base.utils.AppUtils.readyMusicResource = music;
            com.qinggan.launcher.base.bean.AppBean reference =
                    new com.qinggan.launcher.base.bean.AppBean(
                            music, android.R.string.ok, "com.qinggan.app.music");
            reference.setSubType("stock.music");
            apps.add(reference);
        }
    }

    @org.junit.After
    public void resetNativeMusicFixture() {
        com.qinggan.launcher.base.utils.AppUtils.readyMusicResource = 0;
    }

    private static void installManagedPackage(
            ShadowPackageManager packages, String packageName, String label) {
        ApplicationInfo applicationInfo = new ApplicationInfo();
        applicationInfo.uid = android.os.Process.FIRST_APPLICATION_UID;
        applicationInfo.packageName = packageName;
        applicationInfo.sourceDir = "fixture.apk";
        applicationInfo.enabled = true;
        applicationInfo.nonLocalizedLabel = label;

        android.content.pm.ActivityInfo activity = new android.content.pm.ActivityInfo();
        activity.packageName = packageName;
        activity.name = packageName + ".Main";
        activity.enabled = true;
        activity.applicationInfo = applicationInfo;
        android.content.pm.ResolveInfo resolve = new android.content.pm.ResolveInfo();
        resolve.activityInfo = activity;

        android.content.pm.PackageInfo info = new android.content.pm.PackageInfo();
        info.packageName = packageName;
        info.applicationInfo = applicationInfo;
        info.activities = new android.content.pm.ActivityInfo[] {activity};
        info.lastUpdateTime = 7L;
        packages.installPackage(info);

        android.content.Intent query =
                new android.content.Intent(android.content.Intent.ACTION_MAIN)
                        .addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        packages.addResolveInfoForIntent(query, resolve);
        packages.addResolveInfoForIntent(
                new android.content.Intent(android.content.Intent.ACTION_MAIN)
                        .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                        .setPackage(packageName),
                resolve);
        android.content.Intent infoQuery =
                new android.content.Intent(android.content.Intent.ACTION_MAIN)
                        .addCategory(android.content.Intent.CATEGORY_INFO)
                        .setPackage(packageName);
        packages.addResolveInfoForIntent(infoQuery, resolve);
        Application application = RuntimeEnvironment.getApplication();
        packages.setApplicationIcon(
                packageName,
                application
                        .getResources()
                        .getDrawable(
                                application
                                        .getResources()
                                        .getIdentifier(
                                                "fmplay_legacy_fixture",
                                                "drawable",
                                                application.getPackageName())));
        packages.addActivityIcon(
                new android.content.ComponentName(packageName, activity.name),
                new android.graphics.drawable.ColorDrawable());
    }
}
