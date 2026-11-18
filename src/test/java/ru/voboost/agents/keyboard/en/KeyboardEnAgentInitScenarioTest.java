package ru.voboost.agents.keyboard.en;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import android.content.Context;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentIdentifierProbeContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardContractRuntime;
import ru.voboost.reflect.Reflect;

/**
 * Real-catalog startup scenario for keyboard-en against a fixture Qinggan IME
 * host: selection runs through the generated KeyboardContracts catalog, the
 * singleton switcher binds, init() resolves every mode/theme/template handle,
 * and activation fail-closes exactly at the JVM-only Base64 icon boundary
 * before any hook is installed.
 */
class KeyboardEnAgentInitScenarioTest {

    private Object pinnedHostAuthority;
    private com.qinggan.app.qgime.InputModeSwitcher installedSwitcher;

    @BeforeEach
    void installFixtureHost() throws Exception {
        // The executor resolves classes through the host loader authority;
        // pin it to the test classpath where the fixture IME classes live.
        pinnedHostAuthority = hostAuthorityOf(Reflect.class.getClassLoader());
        pinHostAuthority(KeyboardEnAgentInitScenarioTest.class.getClassLoader());
        com.qinggan.app.qgime.InputModeSwitcher.firstGetterThread = null;
        com.qinggan.app.qgime.InputModeSwitcher.requireMainFirstTouch = true;
        installedSwitcher = new com.qinggan.app.qgime.InputModeSwitcher();
        com.qinggan.app.qgime.InputModeSwitcher.install(installedSwitcher);
    }

    @AfterEach
    void restoreHostLoaderAndSingletons() throws Exception {
        pinHostAuthority((ClassLoader) pinnedHostAuthority);
        com.qinggan.app.qgime.InputModeSwitcher.requireMainFirstTouch = false;
        com.qinggan.app.qgime.InputModeSwitcher.firstGetterThread = null;
        com.qinggan.app.qgime.InputModeSwitcher.install(null);
        com.qinggan.theme.SkinQGApplication.install(null);
        setPrivateStatic(com.qinggan.theme.ThemeManager.class, "instance", null);
    }

    @Test
    void singletonContractSelectsBindsAndFailsClosedAtTheJvmIconBoundary() throws Exception {
        final KeyboardEnAgent agent = new KeyboardEnAgent();
        final RecordingHooks hooks = new RecordingHooks();
        final RecordingReadiness readiness = new RecordingReadiness();
        final com.qinggan.app.qgime.SkbPool pool = com.qinggan.app.qgime.SkbPool.getInstance();
        int resetsBefore = pool.resetsFixture();

        AgentContext context =
                fixtureContext(
                        AgentHookTestFixtures.hookEngine(hooks),
                        identifierContext("com.qinggan.app.qgime"));

        AgentStartHandle handle = agent.startAsync(context, 4L, readiness);

        // init() fail-closes at icons (the stub Base64.decode is a JVM-only
        // boundary), so the terminal readiness must report start-failed and
        // no hook may be installed on the way out.
        assertTrue(readiness.terminal.await(5, TimeUnit.SECONDS), "readiness must terminate");
        assertEquals(1, readiness.failed);
        assertEquals("keyboard-en-start-failed", readiness.reason.get());
        assertEquals(0, hooks.installed);
        assertNull(get(agent, "oemProfile"), "rollback must release the resolved OEM state");
        handle.cancel();
        // The rollback released the resolved OEM state; re-selecting the
        // contract proves the selection+binding path stays reusable after the
        // binding from the failed attempt was closed.
        KeyboardContractRuntime.Selected selected =
                KeyboardContractRuntime.select(context, "keyboard-en");
        assertEquals(KeyboardContractRuntime.COMMON, selected.id);
        assertEquals(
                installedSwitcher,
                KeyboardContractRuntime.resolveInputModeSwitcher(selected),
                "the fixture switcher singleton must bind");
        selected.close();
        // The cache-reset contract was validated; the reset itself never ran
        // because activation stopped before the fence opened.
        assertEquals(resetsBefore, pool.resetsFixture());
    }

    @Test
    void aMissingSwitcherRetriesQuietlyUntilTheHostCreatesItThenReadinessProceeds()
            throws Exception {
        // The common contract selects while the singleton getter returns null:
        // probeReadiness must keep retrying (ReadinessUnavailableException is
        // pending, not terminal) until the host "creates" the switcher, and no
        // readiness outcome may be claimed while the host is still pending.
        com.qinggan.app.qgime.InputModeSwitcher.install(null);
        final KeyboardEnAgent agent = new KeyboardEnAgent();
        final RecordingHooks hooks = new RecordingHooks();
        final RecordingReadiness readiness = new RecordingReadiness();
        final com.qinggan.app.qgime.InputModeSwitcher lateSwitcher =
                new com.qinggan.app.qgime.InputModeSwitcher();

        final AgentContext context =
                fixtureContext(
                        AgentHookTestFixtures.hookEngine(hooks),
                        identifierContext("com.qinggan.app.qgime"));

        Thread host =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    Thread.sleep(250L);
                                    com.qinggan.app.qgime.InputModeSwitcher.install(lateSwitcher);
                                } catch (InterruptedException expected) {
                                    Thread.currentThread().interrupt();
                                }
                            }
                        });
        host.start();
        try {
            AgentStartHandle handle = agent.startAsync(context, 6L, readiness);

            assertTrue(
                    readiness.terminal.await(15, TimeUnit.SECONDS),
                    "the late switcher must let readiness terminate");
            assertEquals(1, readiness.failed);
            assertEquals("keyboard-en-start-failed", readiness.reason.get());
            assertEquals(0, readiness.ready.get());
            assertEquals(0, hooks.installed);
            handle.cancel();
        } finally {
            host.interrupt();
            host.join();
            com.qinggan.app.qgime.InputModeSwitcher.install(null);
        }
    }

    private static final class RecordingHooks implements AgentHookTestFixtures.Recorder {
        int installed;
        int uninstalled;

        @Override
        public void installed(Method target, ru.voboost.agents.HookCallback callback) {
            installed++;
        }

        @Override
        public void uninstalled(java.lang.reflect.Member target) {
            uninstalled++;
        }
    }

    private static final class RecordingReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        final AtomicInteger ready = new AtomicInteger();
        final AtomicReference<String> reason = new AtomicReference<>();
        int failed;

        @Override
        public void ready(JSONObject details) {
            ready.incrementAndGet();
            terminal.countDown();
        }

        @Override
        public void failed(String failureReason, JSONObject details) {
            failed++;
            reason.set(failureReason);
            terminal.countDown();
        }
    }

    // --- fixture plumbing below ---

    private static AgentContext fixtureContext(HookEngine engine, Context androidContext)
            throws Exception {
        Constructor<AgentContext> constructor =
                AgentContext.class.getDeclaredConstructor(
                        String.class,
                        AgentConfig.class,
                        AgentRuntimeFacts.class,
                        HookEngine.class,
                        AgentScheduler.class,
                        Reflect.class,
                        Context.class,
                        ClassLoader.class,
                        String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(
                "keyboard-en",
                new AgentConfig(new JSONObject(), true),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                engine,
                new AgentScheduler("keyboard-en") {
                    @Override
                    public boolean runOnMainThread(Runnable action) {
                        Thread main = new Thread(action, "fixture-main");
                        main.setDaemon(true);
                        main.start();
                        return true;
                    }
                },
                new Reflect(),
                androidContext,
                KeyboardEnAgentInitScenarioTest.class.getClassLoader(),
                "com.qinggan.app.qgime");
    }

    /**
     * A serialization-constructed Context whose resources answer a stable
     * non-zero identifier for every keyboard resource lookup.
     */
    private static Context identifierContext(final String packageName) throws Exception {
        Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
        Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
        Constructor<?> objectCtor = Object.class.getDeclaredConstructor();
        Constructor<?> silent =
                (Constructor<?>)
                        factoryClass
                                .getMethod(
                                        "newConstructorForSerialization",
                                        Class.class,
                                        Constructor.class)
                                .invoke(factory, AgentIdentifierProbeContext.class, objectCtor);
        silent.setAccessible(true);
        AgentIdentifierProbeContext context = (AgentIdentifierProbeContext) silent.newInstance();
        context.setPackageName(packageName);
        context.setResources(identifierResources());
        return context;
    }

    /** Resources body answering a stable non-zero id for every lookup. */
    public static final class AllResources extends android.content.res.Resources {
        // Never invoked: instances are materialized through the serialization
        // constructor (the android.jar constructor body throws Stub!).
        AllResources() {
            super(null, null, null);
            throw new UnsupportedOperationException("serialization-only");
        }

        @Override
        public int getIdentifier(String name, String type, String packageName) {
            return Math.abs((name + ':' + type).hashCode()) | 0x10000000;
        }
    }

    private static android.content.res.Resources identifierResources() {
        try {
            Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
            Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
            Constructor<?> objectCtor = Object.class.getDeclaredConstructor();
            Constructor<?> silent =
                    (Constructor<?>)
                            factoryClass
                                    .getMethod(
                                            "newConstructorForSerialization",
                                            Class.class,
                                            Constructor.class)
                                    .invoke(factory, AllResources.class, objectCtor);
            silent.setAccessible(true);
            return (android.content.res.Resources) silent.newInstance();
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private static void pinHostAuthority(ClassLoader loader) throws Exception {
        Field field = Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        field.set(null, loader);
    }

    private static Object hostAuthorityOf(ClassLoader fallback) throws Exception {
        Field field = Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        Object authority = field.get(null);
        return authority == null ? fallback : authority;
    }

    private static void setPrivateStatic(Class<?> owner, String name, Object value)
            throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static Object get(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
