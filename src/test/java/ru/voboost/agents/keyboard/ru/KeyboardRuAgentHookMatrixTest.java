package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardConstants;

/**
 * Alternate-branch matrix for keyboard-ru switch/save/toast hooks: early returns, symbol-layout
 * globe behavior, voice-toast failure modes, and start-input validation. The happy-path sweep
 * lives in KeyboardHookCallbacksTest; this file drives the negative paths.
 */
class KeyboardRuAgentHookMatrixTest {
    private static final int LNG = KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH;
    private static final int SYM = KeyboardConstants.KEY_CODE_SYMBOL_SWITCH;
    private static final int VOICE = KeyboardConstants.KEY_CODE_VOICE_INPUT;

    /** Fresh agent with the RU profile preset, fence open, running in the RU layout. */
    private KeyboardRuAgent runningRuAgent() throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        KeyboardRuMatrixFixtures.set(agent, "oemProfile", KeyboardRuMatrixFixtures.profile());
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);
        KeyboardRuMatrixFixtures.set(agent, "enabled", Boolean.TRUE);
        KeyboardRuMatrixFixtures.set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        KeyboardRuMatrixFixtures.set(
                agent, "languageNeutralModes", new Object[] {Integer.valueOf(300)});
        KeyboardRuMatrixFixtures.set(
                agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        KeyboardRuMatrixFixtures.set(agent, "enModeFirst", Integer.valueOf(200));
        KeyboardRuMatrixFixtures.set(agent, "enModeSymbol1", Integer.valueOf(300));
        KeyboardRuMatrixFixtures.set(agent, "enModeSymbol2", Integer.valueOf(301));
        KeyboardRuMatrixFixtures.set(
                agent, "inputModeSwitcherInstance", new KeyboardRuMatrixFixtures.Oem());
        KeyboardRuMatrixFixtures.set(agent, "qwertyXmlId", Integer.valueOf(7));
        setLayout(agent, KeyboardConstants.LAYOUT_RU);
        KeyboardRuMatrixFixtures.openFence(agent);
        return agent;
    }

    private static String getLayout(Object agent) throws Exception {
        return (String)
                KeyboardRuMatrixFixtures.field(agent.getClass(), "currentLayout").get(agent);
    }

    private static void setLayout(Object agent, String value) throws Exception {
        KeyboardRuMatrixFixtures.field(agent.getClass(), "currentLayout").set(agent, value);
    }

    @Test
    void startAsyncRejectsMissingInputs() {
        final KeyboardRuAgent agent = new KeyboardRuAgent();
        final AgentContext context = AgentHookTestFixtures.context("keyboard-ru", null);
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(null, 1L, new NoopReadiness());
                    }
                },
                "keyboard-ru-start-input-required");
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(context, 1L, null);
                    }
                },
                "keyboard-ru-start-input-required");
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(context, -1L, new NoopReadiness());
                    }
                },
                "keyboard-ru-start-input-required");
    }

    @Test
    void secondStartRejectsDoubleStart() throws Exception {
        final KeyboardRuAgent agent = new KeyboardRuAgent();
        agent.onConfigChanged(null);
        agent.onConfigChanged(new AgentConfig(new JSONObject(), true));
        final AgentContext context = AgentHookTestFixtures.context("keyboard-ru", null);
        // The first start claims the lifecycle synchronously, so a second start is
        // rejected immediately regardless of worker progress.
        agent.startAsync(context, 1L, new NoopReadiness());
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(context, 2L, new NoopReadiness());
                    }
                },
                "keyboard-ru-already-started");
    }

    @Test
    void switchModeSkipsWhenStoppedNullCodeOrForeignCode() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSwitchModeForUserKeyHook", hooker);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // stopped: the agent stays passive and the stock OEM original runs (returns 99)
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.FALSE);
        assertEquals(
                Integer.valueOf(99),
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, Integer.valueOf(LNG), Boolean.FALSE}));
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);

        // missing usable code: the agent drops out before mutating args; the stock original
        // rejects the null primitive argument through reflection, so wrap the throw
        try {
            hooks.callback("switchModeForUserKey").invoke(new Object[] {oem, null, Boolean.FALSE});
        } catch (IllegalArgumentException expected) {
            // reflection rejects a null primitive argument
        }
        // foreign code: stock pass-through
        assertEquals(
                Integer.valueOf(99),
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, Integer.valueOf(777), Boolean.FALSE}));
        assertEquals(KeyboardConstants.LAYOUT_RU, getLayout(agent));
    }

    @Test
    void globeKeyFallsBackToEnglishFromSymbolLayouts() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSwitchModeForUserKeyHook", hooker);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // symbol layout: the globe returns to English (OEM semantics) without an icon swap,
        // and the stock OEM original runs (returns 99)
        oem.inputMode = 301;
        assertEquals(
                Integer.valueOf(99),
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, Integer.valueOf(LNG), Boolean.FALSE}));
        assertEquals(KeyboardConstants.LAYOUT_EN, getLayout(agent));
        assertEquals(Boolean.TRUE, KeyboardRuMatrixFixtures.get(agent, "needUpdateLayout"));

        // symbol switch key: straight back to English, stock pass-through
        setLayout(agent, KeyboardConstants.LAYOUT_RU);
        KeyboardRuMatrixFixtures.set(agent, "needUpdateLayout", Boolean.FALSE);
        assertEquals(
                Integer.valueOf(99),
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, Integer.valueOf(SYM), Boolean.FALSE}));
        assertEquals(KeyboardConstants.LAYOUT_EN, getLayout(agent));

        // toggle RU -> EN replaces the icon (back on the english mode, not a symbol mode)
        setLayout(agent, KeyboardConstants.LAYOUT_RU);
        oem.inputMode = 200;
        KeyboardRuMatrixFixtures.set(agent, "englishIcon", oem.englishIcon);
        KeyboardRuMatrixFixtures.set(agent, "russianIcon", oem.russianIcon);
        assertSame(
                oem.englishIcon,
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, Integer.valueOf(LNG), Boolean.FALSE}));
        assertEquals(KeyboardConstants.LAYOUT_EN, getLayout(agent));
    }

    @Test
    void activationBypassLeavesLanguageSwitchToOem() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSwitchModeForUserKeyHook", hooker);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        Object bypass = KeyboardRuMatrixFixtures.get(agent, "activationLanguageSwitchBypass");
        assertTrue(bypass instanceof ThreadLocal, "bypass holder");
        ((ThreadLocal<Object>) bypass).set(Boolean.TRUE);
        try {
            // bypass leaves the language switch to the OEM original (returns 99)
            assertEquals(
                    Integer.valueOf(99),
                    hooks.callback("switchModeForUserKey")
                            .invoke(new Object[] {oem, Integer.valueOf(LNG), Boolean.FALSE}));
            assertEquals(KeyboardConstants.LAYOUT_RU, getLayout(agent));
        } finally {
            ((ThreadLocal<Object>) bypass).remove();
        }
    }

    @Test
    void voiceKeyToastMatrixSucceedsSkipsAndFailsClosed() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSwitchModeForUserKeyHook", hooker);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // created + shown toast returns the current icon, layout stays Russian
        assertSame(
                oem.inputIcon,
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, Integer.valueOf(VOICE), Boolean.FALSE}));
        assertEquals(1, KeyboardRuMatrixFixtures.Msg.showCalls);

        // toast provider declines to create the toast: still returns the current icon
        KeyboardRuMatrixFixtures.Msg.returnNull = true;
        try {
            assertSame(
                    oem.inputIcon,
                    hooks.callback("switchModeForUserKey")
                            .invoke(new Object[] {oem, Integer.valueOf(VOICE), Boolean.FALSE}));
        } finally {
            KeyboardRuMatrixFixtures.Msg.returnNull = false;
        }

        // toast provider throws: the agent fails closed (running disabled), ctx unset so
        // the fault is only logged
        KeyboardRuMatrixFixtures.Msg.throwOnMake = true;
        try {
            hooks.callback("switchModeForUserKey")
                    .invoke(new Object[] {oem, Integer.valueOf(VOICE), Boolean.FALSE});
        } catch (RuntimeException tolerated) {
            // HookCallback may rethrow a hook-internal failure; the fail-closed contract
            // is asserted from the agent state below
        } finally {
            KeyboardRuMatrixFixtures.Msg.throwOnMake = false;
        }
        assertFalse((Boolean) KeyboardRuMatrixFixtures.get(agent, "running"));
        // A fenced-off agent ignores later keys and the stock original runs.
        assertEquals(
                Integer.valueOf(99),
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, Integer.valueOf(LNG), Boolean.FALSE}));
    }

    @Test
    void saveInputModePreservesOrCoercesPerModeKind() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSaveInputModeHook", hooker);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // stopped: the agent stays passive, the stock OEM save runs and records the mode
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.FALSE);
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(100)});
        assertEquals(100, oem.savedMode);
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);
        oem.savedMode = 0;

        // no usable mode: the agent drops out before mutating args; the stock save sees
        // the null arg and rejects the reflection call, so wrap the throw
        try {
            hooks.callback("saveInputMode").invoke(new Object[] {oem, null});
        } catch (RuntimeException expected) {
            // reflection rejects a null primitive argument
        }
        // english/neutral/other preserved: the hook leaves the args untouched, the stock
        // save records the requested mode
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(200)});
        assertEquals(200, oem.savedMode);
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(300)});
        assertEquals(300, oem.savedMode);
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(777)});
        assertEquals(777, oem.savedMode);
        // chinese coerced to the english-first mode before the stock save runs
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(100)});
        assertEquals(200, oem.savedMode);
    }

    private static final class NoopReadiness implements AgentReadinessCallback {
        @Override
        public void ready(JSONObject details) {}

        @Override
        public void failed(String reason, JSONObject details) {}
    }
}
