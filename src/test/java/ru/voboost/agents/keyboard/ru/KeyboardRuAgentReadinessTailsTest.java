package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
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
import ru.voboost.reflect.Reflect;

/**
 * Readiness lifecycle tails for {@link KeyboardRuAgent} against the fixture
 * Qinggan IME host: a host that never creates the switcher keeps the agent in
 * the pending-retry lane until the readiness budget exhausts, and the outcome
 * is claimed exactly once as {@code keyboard-ru-readiness-timeout}; a host
 * that creates the switcher late lets the retry loop proceed into activation
 * (which fail-closes at the JVM-only icon boundary like its EN sibling).
 */
class KeyboardRuAgentReadinessTailsTest {

    private Object pinnedHostAuthority;

    @BeforeEach
    void installFixtureHost() throws Exception {
        pinnedHostAuthority = hostAuthorityOf(Reflect.class.getClassLoader());
        pinHostAuthority(KeyboardRuAgentReadinessTailsTest.class.getClassLoader());
        // No switcher installed: the host has not created it yet.
        com.qinggan.app.qgime.InputModeSwitcher.install(null);
    }

    @AfterEach
    void restoreHostLoaderAndSingletons() throws Exception {
        pinHostAuthority((ClassLoader) pinnedHostAuthority);
        com.qinggan.app.qgime.InputModeSwitcher.install(null);
    }

    @Test
    void aHostThatNeverCreatesTheSwitcherExhaustsIntoASingleReadinessTimeout() throws Exception {
        final KeyboardRuAgent agent = new KeyboardRuAgent();
        final RecordingHooks hooks = new RecordingHooks();
        final RecordingReadiness readiness = new RecordingReadiness();

        AgentContext context =
                fixtureContext(
                        AgentHookTestFixtures.hookEngine(hooks),
                        identifierContext("com.qinggan.app.qgime"));

        AgentStartHandle handle = agent.startAsync(context, 4L, readiness);

        // The singleton getter keeps answering null: probeReadiness stays in the
        // pending-retry lane (ReadinessUnavailableException → RETRY) until the
        // 50×100ms budget exhausts, then the completion claims the single
        // timeout outcome. The scheduler budget is 50×100ms; the observed
        // wall clock is dominated by the per-attempt diagnostics cost
        // (the host JVM pays a full stack-trace capture for every native
        // log call) and historically lands at 15-20s under CI load, so the
        // await window carries a deliberate 2x+ margin above the budget.
        // A larger window does NOT weaken the leaf: the still-pending case
        // keeps failing at the window edge, and every outcome assertion
        // (exactly one timeout claim, no hooks, no OEM state) is unchanged
        // — this only removes the wall-clock race observed in task067
        // (19.995s pass in task065, 20.017s fail in task067).
        assertTrue(
                readiness.terminal.await(45L, TimeUnit.SECONDS),
                "the exhausted budget must publish the timeout");
        assertEquals(1, readiness.failed);
        assertEquals("keyboard-ru-readiness-timeout", readiness.reason.get());
        assertEquals(0, readiness.ready.get());
        assertEquals(0, hooks.installed, "no hook may install before readiness resolves");
        assertNull(getField(agent, "oemProfile"), "no OEM state may resolve while pending");
        handle.cancel();
    }

    @Test
    void aLateSwitcherLeavesTheRetryLaneAndReachesTheJvmIconBoundary() throws Exception {
        final com.qinggan.app.qgime.InputModeSwitcher lateSwitcher =
                new com.qinggan.app.qgime.InputModeSwitcher();
        final KeyboardRuAgent agent = new KeyboardRuAgent();
        final RecordingHooks hooks = new RecordingHooks();
        final RecordingReadiness readiness = new RecordingReadiness();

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

            // The retry loop observes the pending host, then the late switcher:
            // readiness proceeds into activation, which fail-closes at the
            // JVM-only Base64 icon boundary with a single terminal outcome.
            assertTrue(
                    readiness.terminal.await(20L, TimeUnit.SECONDS),
                    "the late switcher must let readiness terminate");
            assertEquals(1, readiness.failed);
            assertEquals("keyboard-ru-start-failed", readiness.reason.get());
            assertEquals(0, readiness.ready.get());
            assertEquals(0, hooks.installed);
            assertNull(getField(agent, "oemProfile"), "rollback must release resolved state");
            handle.cancel();
        } finally {
            host.interrupt();
            host.join();
            com.qinggan.app.qgime.InputModeSwitcher.install(null);
        }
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
        final AtomicInteger ready = new AtomicInteger();
        int failed;
        final AtomicReference<String> reason = new AtomicReference<>();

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
                KeyboardRuAgentReadinessTailsTest.class.getClassLoader(),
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

    private static Object getField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
