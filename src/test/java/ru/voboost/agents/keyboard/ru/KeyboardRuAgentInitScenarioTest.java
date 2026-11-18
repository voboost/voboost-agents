package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
 * Real-catalog startup scenario for keyboard-ru against the fixture Qinggan
 * IME host: the generated keyboard catalog selects the singleton contract,
 * resolution walks every RU binding, and init() fail-closes exactly at the
 * JVM-only Base64 icon boundary like its EN sibling.
 */
class KeyboardRuAgentInitScenarioTest {

    private Object pinnedHostAuthority;
    private com.qinggan.app.qgime.InputModeSwitcher installedSwitcher;

    @BeforeEach
    void installFixtureHost() throws Exception {
        pinnedHostAuthority = hostAuthorityOf(Reflect.class.getClassLoader());
        pinHostAuthority(KeyboardRuAgentInitScenarioTest.class.getClassLoader());
        com.qinggan.app.qgime.InputModeSwitcher.firstGetterThread = null;
        com.qinggan.app.qgime.InputModeSwitcher.requireMainFirstTouch = true;
        installedSwitcher = new com.qinggan.app.qgime.InputModeSwitcher();
        com.qinggan.app.qgime.InputModeSwitcher.install(installedSwitcher);
    }

    @AfterEach
    void restoreHostLoaderAndSingletons() throws Exception {
        pinHostAuthority((ClassLoader) pinnedHostAuthority);
        com.qinggan.app.qgime.InputModeSwitcher.install(null);
    }

    @Test
    void singletonContractRuResolutionRunsToTheJvmIconBoundary() throws Exception {
        final KeyboardRuAgent agent = new KeyboardRuAgent();
        final RecordingHooks hooks = new RecordingHooks();
        final RecordingReadiness readiness = new RecordingReadiness();
        final com.qinggan.app.qgime.SkbPool pool = com.qinggan.app.qgime.SkbPool.getInstance();
        int resetsBefore = pool.resetsFixture();

        AgentContext context =
                fixtureContext(
                        AgentHookTestFixtures.hookEngine(hooks),
                        identifierContext("com.qinggan.app.qgime"));

        AgentStartHandle handle = agent.startAsync(context, 4L, readiness);

        // RU init decodes its icon set before any hook installs; the stub
        // Base64.decode is a JVM-only boundary, so startup fail-closes there
        // with a terminal readiness failure and zero hooks installed.
        assertTrue(readiness.terminal.await(5, TimeUnit.SECONDS), "readiness must terminate");
        assertEquals(1, readiness.failed);
        assertEquals("keyboard-ru-start-failed", readiness.reason.get());
        assertEquals(0, hooks.installed);
        assertNull(get(agent, "oemProfile"), "rollback must release the resolved OEM state");
        handle.cancel();
        // The contract stays selectable after the rolled-back attempt and the
        // RU profile projects every handle from the resolved bindings.
        KeyboardContractRuntime.Selected selected =
                KeyboardContractRuntime.select(context, "keyboard-ru");
        assertEquals(KeyboardContractRuntime.COMMON, selected.id);
        ru.voboost.agents.keyboard.KeyboardOemContract.RussianProfile profile =
                ru.voboost.agents.keyboard.KeyboardOemContract.russian(selected.bindings);
        assertEquals(
                com.qinggan.app.qgime.SoftKeyboard.class,
                profile.getSoftKeyboard.getReturnType(),
                "the RU profile must project the fixture SoftKeyboard return type");
        assertEquals(
                installedSwitcher,
                KeyboardContractRuntime.resolveInputModeSwitcher(selected),
                "the fixture switcher singleton must bind");
        selected.close();
        assertEquals(resetsBefore, pool.resetsFixture());
    }

    @Test
    void commonSwitcherResolutionWithoutASingletonFailsClosedPending() throws Exception {
        com.qinggan.app.qgime.InputModeSwitcher.requireMainFirstTouch = false;
        // The COMMON switcher-get-instance projection must fail closed when no
        // singleton is installed: ReadinessUnavailable, never an invented
        // switcher, and the attempt leaves no pool residue.
        com.qinggan.app.qgime.InputModeSwitcher.install(null);
        final com.qinggan.app.qgime.SkbPool pool = com.qinggan.app.qgime.SkbPool.getInstance();
        int resetsBefore = pool.resetsFixture();
        AgentContext context =
                fixtureContext(
                        AgentHookTestFixtures.hookEngine(new RecordingHooks()),
                        identifierContext("com.qinggan.app.qgime"));
        KeyboardContractRuntime.Selected selected =
                KeyboardContractRuntime.select(context, "keyboard-ru");
        try {
            RuntimeException failure = null;
            try {
                KeyboardContractRuntime.resolveInputModeSwitcher(selected);
            } catch (RuntimeException thrown) {
                failure = thrown;
            }
            assertTrue(failure instanceof KeyboardContractRuntime.ReadinessUnavailableException);
            assertEquals(
                    "keyboard-switcher-not-ready",
                    ((KeyboardContractRuntime.ReadinessUnavailableException) failure).getMessage());
        } finally {
            selected.close();
        }
        assertEquals(resetsBefore, pool.resetsFixture());
    }

    // --- fixture plumbing below ---

    private static final class RecordingHooks implements AgentHookTestFixtures.Recorder {
        int installed;

        @Override
        public void installed(
                java.lang.reflect.Method target, ru.voboost.agents.HookCallback callback) {
            installed++;
        }

        @Override
        public void uninstalled(java.lang.reflect.Member target) {}
    }

    private static final class RecordingReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        int failed;
        final AtomicReference<String> reason = new AtomicReference<>();

        @Override
        public void ready(JSONObject details) {
            terminal.countDown();
        }

        @Override
        public void failed(String failureReason, JSONObject details) {
            failed++;
            reason.set(failureReason);
            terminal.countDown();
        }
    }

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
                "keyboard-ru",
                new AgentConfig(new JSONObject(), true),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                engine,
                new AgentScheduler("keyboard-ru") {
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
                KeyboardRuAgentInitScenarioTest.class.getClassLoader(),
                "com.qinggan.app.qgime");
    }

    /** Serialization-constructed context whose resources always resolve. */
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

    private static Object get(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
