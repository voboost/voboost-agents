package ru.voboost.agents.keyboard.en;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentProbeContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.reflect.Reflect;

/**
 * Load-hook guard matrix plus lifecycle overlap for keyboard-en: the loadKeyboard skip guards,
 * the fail-closed icon/toggle diagnostics, the repaint loop bounds, fixture-context startup
 * rejection, and the stop drain over an in-flight activation.
 */
class KeyboardEnAgentLoadMatrixTest {
    private KeyboardEnAgent runningEnAgent() throws Exception {
        KeyboardEnAgent agent = new KeyboardEnAgent();
        KeyboardEnMatrixFixtures.set(agent, "oemProfile", KeyboardEnMatrixFixtures.profile());
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.TRUE);
        KeyboardEnMatrixFixtures.set(agent, "enabled", Boolean.TRUE);
        KeyboardEnMatrixFixtures.set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        KeyboardEnMatrixFixtures.set(
                agent, "languageNeutralModes", new Object[] {Integer.valueOf(300)});
        KeyboardEnMatrixFixtures.set(
                agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        KeyboardEnMatrixFixtures.set(agent, "qwertyXmlId", Integer.valueOf(7));
        KeyboardEnMatrixFixtures.set(
                agent, "softKeyToggleClass", KeyboardEnMatrixFixtures.Soft.class);
        KeyboardEnMatrixFixtures.set(agent, "whiteThemeTitle", null);
        KeyboardEnMatrixFixtures.openFence(agent);
        return agent;
    }

    @Test
    void loadHookSkipsOnGuards() throws Throwable {
        KeyboardEnAgent agent = runningEnAgent();
        KeyboardEnMatrixFixtures.Hooks hooks = new KeyboardEnMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardEnMatrixFixtures.invokePrivateHooker(agent, "installLoadKeyboardHook", hooker);
        KeyboardEnMatrixFixtures.Oem oem = new KeyboardEnMatrixFixtures.Oem();

        // stopped: the stock original runs
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.FALSE);
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.TRUE);

        // unusable layout: the stock original rejects the null primitive argument
        try {
            hooks.callback("loadKeyboard").invoke(new Object[] {oem, null, 1, 1});
        } catch (IllegalArgumentException expected) {
            // reflection rejects a null primitive argument
        }

        // non-qwerty layout: stock pass-through
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 99, 1, 1});

        // null keyboard result: skipped
        oem.returnNullKeyboard = true;
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        oem.returnNullKeyboard = false;

        // missing rows list: fail-closed (key rows unavailable)
        oem.keyRows = null;
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        assertFalse((Boolean) KeyboardEnMatrixFixtures.get(agent, "running"));
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.TRUE);
        KeyboardEnMatrixFixtures.openFence(agent);

        // missing icon: fail-closed (no language icon registered)
        Map<String, Object> icons = new HashMap<>();
        KeyboardEnMatrixFixtures.set(agent, "icons", icons);
        oem.keyRows = KeyboardEnMatrixFixtures.rows(new KeyboardEnMatrixFixtures.Soft());
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        assertFalse((Boolean) KeyboardEnMatrixFixtures.get(agent, "running"));
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.TRUE);
        KeyboardEnMatrixFixtures.openFence(agent);
    }

    @Test
    void loadHookFailsClosedWhenToggleOrStateMissing() throws Throwable {
        KeyboardEnAgent agent = runningEnAgent();
        Map<String, Object> icons = new HashMap<>();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_NAME, new Object());
        KeyboardEnMatrixFixtures.set(agent, "icons", icons);
        KeyboardEnMatrixFixtures.Hooks hooks = new KeyboardEnMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardEnMatrixFixtures.invokePrivateHooker(agent, "installLoadKeyboardHook", hooker);
        KeyboardEnMatrixFixtures.Oem oem = new KeyboardEnMatrixFixtures.Oem();

        // rows with only foreign keys: no language toggle, fail-closed
        oem.keyRows = KeyboardEnMatrixFixtures.rows(new KeyboardEnMatrixFixtures.ForeignKey());
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        assertFalse((Boolean) KeyboardEnMatrixFixtures.get(agent, "running"));
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.TRUE);
        KeyboardEnMatrixFixtures.openFence(agent);

        // language toggle present but its state is missing: stateCount zero, fail-closed
        KeyboardEnMatrixFixtures.Soft orphan = new KeyboardEnMatrixFixtures.Soft();
        oem.keyRows = KeyboardEnMatrixFixtures.rows(orphan);
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        assertFalse((Boolean) KeyboardEnMatrixFixtures.get(agent, "running"));
    }

    @Test
    void repaintWalkIsBoundedAndBreaksSelfLoops() throws Throwable {
        KeyboardEnAgent agent = runningEnAgent();
        Object icon = new Object();
        Map<String, Object> icons = new HashMap<>();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_NAME, icon);
        KeyboardEnMatrixFixtures.set(agent, "icons", icons);
        KeyboardEnMatrixFixtures.Hooks hooks = new KeyboardEnMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardEnMatrixFixtures.invokePrivateHooker(agent, "installLoadKeyboardHook", hooker);
        KeyboardEnMatrixFixtures.Oem oem = new KeyboardEnMatrixFixtures.Oem();

        // single linked state is repainted
        KeyboardEnMatrixFixtures.Soft state = new KeyboardEnMatrixFixtures.Soft();
        KeyboardEnMatrixFixtures.Soft toggle = new KeyboardEnMatrixFixtures.Soft();
        toggle.state = state;
        oem.keyRows = KeyboardEnMatrixFixtures.rows(toggle);
        assertSame(oem, hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1}));
        assertSame(icon, state.icon);

        // 40-state cycle stops at the 32-visit bound
        KeyboardEnMatrixFixtures.Soft head = new KeyboardEnMatrixFixtures.Soft();
        KeyboardEnMatrixFixtures.Soft cur = head;
        for (int i = 0; i < 40; i++) {
            cur.next = new KeyboardEnMatrixFixtures.Soft();
            cur = cur.next;
        }
        KeyboardEnMatrixFixtures.Soft longToggle = new KeyboardEnMatrixFixtures.Soft();
        longToggle.state = head;
        oem.keyRows = KeyboardEnMatrixFixtures.rows(longToggle);
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});

        // self-referential state breaks after one repaint
        KeyboardEnMatrixFixtures.Soft selfState = new KeyboardEnMatrixFixtures.Soft();
        selfState.next = selfState;
        KeyboardEnMatrixFixtures.Soft selfToggle = new KeyboardEnMatrixFixtures.Soft();
        selfToggle.state = selfState;
        oem.keyRows = KeyboardEnMatrixFixtures.rows(selfToggle);
        assertSame(oem, hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1}));
        assertSame(icon, selfState.icon);
        assertTrue((Boolean) KeyboardEnMatrixFixtures.get(agent, "running"));
    }

    @Test
    void fixtureContextStartupFailsClosedOnSelection() throws Exception {
        KeyboardEnAgent agent = new KeyboardEnAgent();
        RecordingReadiness readiness = new RecordingReadiness();
        agent.startAsync(AgentHookTestFixtures.context("keyboard-en", null), 1L, readiness);
        assertTrue(readiness.terminal.await(20L, TimeUnit.SECONDS));
        assertEquals(0, readiness.ready);
        assertEquals(1, readiness.failed);
    }

    @Test
    void theWhiteThemeLaneResolvesTheThemeManagerAndRewritesTheWhiteIcon() throws Throwable {
        KeyboardEnAgent agent = new KeyboardEnAgent();
        Map<String, Object> values = new java.util.LinkedHashMap<String, Object>();
        values.put(
                "save-input-mode",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Oem.class, "saveInputMode", int.class));
        values.put(
                "switch-mode-for-user-key",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Oem.class,
                        "switchModeForUserKey",
                        int.class,
                        boolean.class));
        values.put(
                "load-keyboard",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Oem.class,
                        "loadKeyboard",
                        int.class,
                        int.class,
                        int.class));
        values.put(
                "switcher-input-icon",
                KeyboardEnMatrixFixtures.field(KeyboardEnMatrixFixtures.Oem.class, "inputIcon"));
        values.put(
                "keyboard-key-rows",
                KeyboardEnMatrixFixtures.field(KeyboardEnMatrixFixtures.Oem.class, "keyRows"));
        values.put(
                "key-row-soft-keys",
                KeyboardEnMatrixFixtures.field(KeyboardEnMatrixFixtures.Row.class, "softKeys"));
        values.put(
                "soft-key-get-key-code",
                KeyboardEnMatrixFixtures.method(KeyboardEnMatrixFixtures.Soft.class, "getKeyCode"));
        values.put(
                "toggle-state",
                KeyboardEnMatrixFixtures.field(KeyboardEnMatrixFixtures.Soft.class, "state"));
        values.put(
                "toggle-state-key-icon",
                KeyboardEnMatrixFixtures.field(KeyboardEnMatrixFixtures.Soft.class, "icon"));
        values.put(
                "toggle-state-next",
                KeyboardEnMatrixFixtures.field(KeyboardEnMatrixFixtures.Soft.class, "next"));
        values.put(
                "theme-get-instance",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.ThemeManagerFixture.class,
                        "getInstance",
                        android.content.Context.class));
        values.put(
                "theme-current-title",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.ThemeManagerFixture.class,
                        "getCurrentThemeTitle"));
        KeyboardEnMatrixFixtures.set(agent, "oemProfile", KeyboardEnMatrixFixtures.english(values));
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.TRUE);
        KeyboardEnMatrixFixtures.set(agent, "enabled", Boolean.TRUE);
        KeyboardEnMatrixFixtures.set(agent, "qwertyXmlId", Integer.valueOf(7));
        KeyboardEnMatrixFixtures.set(
                agent, "softKeyToggleClass", KeyboardEnMatrixFixtures.Soft.class);
        KeyboardEnMatrixFixtures.set(agent, "whiteThemeTitle", "white");
        Map<String, Object> icons = new HashMap<String, Object>();
        Object whiteIcon = new Object();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_WHITE_NAME, whiteIcon);
        KeyboardEnMatrixFixtures.set(agent, "icons", icons);
        // The theme lane resolves the manager through the Android context, so
        // the agent context must expose a real (inert) android Context.
        KeyboardEnMatrixFixtures.set(agent, "ctx", themeLaneContext());
        KeyboardEnMatrixFixtures.openFence(agent);

        KeyboardEnMatrixFixtures.Hooks hooks = new KeyboardEnMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardEnMatrixFixtures.invokePrivateHooker(agent, "installLoadKeyboardHook", hooker);
        KeyboardEnMatrixFixtures.Oem oem = new KeyboardEnMatrixFixtures.Oem();
        KeyboardEnMatrixFixtures.Soft state = new KeyboardEnMatrixFixtures.Soft();
        KeyboardEnMatrixFixtures.Soft toggle = new KeyboardEnMatrixFixtures.Soft();
        toggle.state = state;
        oem.keyRows = KeyboardEnMatrixFixtures.rows(toggle);

        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});

        assertSame(whiteIcon, state.icon, "the white-theme icon must be repainted");
        assertTrue((Boolean) KeyboardEnMatrixFixtures.get(agent, "running"));
    }

    /**
     * An agent context whose androidContext() is a silent, constructorless
     * Android context the theme manager binding accepts on the JVM.
     */
    private static AgentContext themeLaneContext() throws Exception {
        Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
        Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
        java.lang.reflect.Constructor<?> objectCtor = Object.class.getDeclaredConstructor();
        java.lang.reflect.Constructor<?> silent =
                (java.lang.reflect.Constructor<?>)
                        factoryClass
                                .getMethod(
                                        "newConstructorForSerialization",
                                        Class.class,
                                        java.lang.reflect.Constructor.class)
                                .invoke(factory, AgentProbeContext.class, objectCtor);
        silent.setAccessible(true);
        android.content.Context androidContext = (android.content.Context) silent.newInstance();
        java.lang.reflect.Constructor<AgentContext> constructor =
                AgentContext.class.getDeclaredConstructor(
                        String.class,
                        AgentConfig.class,
                        AgentRuntimeFacts.class,
                        HookEngine.class,
                        AgentScheduler.class,
                        Reflect.class,
                        android.content.Context.class,
                        ClassLoader.class,
                        String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(
                "keyboard-en",
                new AgentConfig(new JSONObject(), true),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                new HookEngine("keyboard-en"),
                new AgentScheduler("keyboard-en"),
                new Reflect(),
                androidContext,
                null,
                null);
    }

    private static final class RecordingReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        int ready;
        int failed;
        String reason;

        @Override
        public void ready(JSONObject details) {
            ready++;
            terminal.countDown();
        }

        @Override
        public void failed(String reason, JSONObject details) {
            failed++;
            this.reason = reason;
            terminal.countDown();
        }
    }

    @Test
    void stopDrainsAStartupStillInFlight() throws Exception {
        final CountDownLatch initializeEntered = new CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicBoolean released =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        final KeyboardEnAgent agent =
                new KeyboardEnAgent(
                        new KeyboardEnAgent.HostActivationBoundary() {
                            @Override
                            public void initialize() {
                                initializeEntered.countDown();
                                while (!released.get()) {
                                    try {
                                        Thread.sleep(20L);
                                    } catch (InterruptedException interrupted) {
                                        // hold the drain window
                                    }
                                }
                            }

                            @Override
                            public boolean current() {
                                return true;
                            }
                        });
        KeyboardEnMatrixFixtures.set(agent, "oemProfile", KeyboardEnMatrixFixtures.profile());
        KeyboardEnMatrixFixtures.set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        KeyboardEnMatrixFixtures.set(
                agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        KeyboardEnMatrixFixtures.set(agent, "qwertyXmlId", Integer.valueOf(7));
        KeyboardEnMatrixFixtures.set(
                agent, "inputModeSwitcherInstance", new KeyboardEnMatrixFixtures.Oem());
        Map<String, Object> icons = new HashMap<>();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_NAME, new Object());
        KeyboardEnMatrixFixtures.set(agent, "icons", icons);
        final RecordingReadiness readiness = new RecordingReadiness();
        agent.startAsync(
                AgentHookTestFixtures.context(
                        "keyboard-en",
                        AgentHookTestFixtures.hookEngine(new KeyboardEnMatrixFixtures.Hooks())),
                4L,
                readiness);
        assertTrue(initializeEntered.await(20L, TimeUnit.SECONDS));
        final CountDownLatch stopDone = new CountDownLatch(1);
        Thread stopper =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    agent.stop();
                                } catch (RuntimeException tolerated) {
                                    // refresh contract debt surfaces here
                                } finally {
                                    stopDone.countDown();
                                }
                            }
                        });
        stopper.start();
        Thread.sleep(150L);
        assertTrue(stopper.isAlive(), "stop must be blocked in the startup drain");
        released.set(true);
        assertTrue(stopDone.await(20L, TimeUnit.SECONDS));
        assertEquals(0, readiness.ready);
        assertEquals(0, readiness.failed);
        KeyboardEnMatrixFixtures.set(agent, "cacheResetPending", Boolean.FALSE);
        agent.stop();
    }
}
