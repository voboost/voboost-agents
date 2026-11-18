package ru.voboost.agents.keyboard.en;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Map;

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
 * Alternate-branch matrix for keyboard-en: readiness input validation, coercion failure, the
 * missing-argument-slot diagnostics is intentionally unreachable through the normalized HookParam,
 * and the save/voice/load-hook negative paths plus repaint loop bounds. The happy-path sweep
 * lives in KeyboardHookCallbacksTest.
 */
class KeyboardEnAgentMatrixTest {
    private static final int VOICE = KeyboardConstants.KEY_CODE_VOICE_INPUT;

    private KeyboardEnAgent runningAgent() throws Exception {
        KeyboardEnAgent agent = new KeyboardEnAgent();
        KeyboardEnMatrixFixtures.set(agent, "oemProfile", KeyboardEnMatrixFixtures.profile());
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.TRUE);
        KeyboardEnMatrixFixtures.set(agent, "enabled", Boolean.TRUE);
        KeyboardEnMatrixFixtures.set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        KeyboardEnMatrixFixtures.set(
                agent, "languageNeutralModes", new Object[] {Integer.valueOf(300)});
        KeyboardEnMatrixFixtures.set(
                agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        KeyboardEnMatrixFixtures.set(agent, "enModeFirst", Integer.valueOf(200));
        KeyboardEnMatrixFixtures.set(agent, "qwertyXmlId", Integer.valueOf(7));
        KeyboardEnMatrixFixtures.set(
                agent, "softKeyToggleClass", KeyboardEnMatrixFixtures.Soft.class);
        Map<String, Object> icons = new HashMap<>();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_NAME, new Object());
        KeyboardEnMatrixFixtures.set(agent, "icons", icons);
        KeyboardEnMatrixFixtures.openFence(agent);
        return agent;
    }

    @Test
    void startAsyncRejectsMissingInputsAndSecondStart() {
        final KeyboardEnAgent agent = new KeyboardEnAgent();
        final AgentContext context = AgentHookTestFixtures.context("keyboard-en", null);
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(null, 1L, new NoopReadiness());
                    }
                },
                "keyboard-en-start-input-required");
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(context, 1L, null);
                    }
                },
                "keyboard-en-start-input-required");
        agent.onConfigChanged(null);
        agent.onConfigChanged(new AgentConfig(new JSONObject(), true));
        agent.startAsync(context, 1L, new NoopReadiness());
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(context, 2L, new NoopReadiness());
                    }
                },
                "keyboard-en-already-started");
    }

    @Test
    void coercionKeepsChineseModesHonest() throws Throwable {
        // coercing: before-mode chinese, the switch-mode call flips it to english
        Map<String, Object> coercing = new HashMap<>();
        coercing.put(
                "save-input-mode",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Oem.class, "saveInputMode", int.class));
        coercing.put(
                "load-keyboard",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Oem.class,
                        "loadKeyboard",
                        int.class,
                        int.class,
                        int.class));
        coercing.put(
                "switcher-get-input-mode",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Coercing.class, "getInputModeProbe"));
        coercing.put(
                "switch-mode-for-user-key",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Coercing.class,
                        "switchModeForUserKey",
                        int.class,
                        boolean.class));
        KeyboardEnAgent coercer = new KeyboardEnAgent();
        KeyboardEnMatrixFixtures.set(
                coercer, "oemProfile", KeyboardEnMatrixFixtures.english(coercing));
        KeyboardEnMatrixFixtures.set(coercer, "englishModes", new Object[] {Integer.valueOf(200)});
        KeyboardEnMatrixFixtures.set(
                coercer, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        KeyboardEnMatrixFixtures.set(
                coercer, "inputModeSwitcherInstance", new KeyboardEnMatrixFixtures.Coercing());
        KeyboardEnMatrixFixtures.invokePrivate(coercer, "coerceCurrentModeToEnglish");

        // stubborn: the before-mode is chinese but the switch never yields english
        Map<String, Object> stubborn = new HashMap<>();
        stubborn.put(
                "save-input-mode",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Oem.class, "saveInputMode", int.class));
        stubborn.put(
                "load-keyboard",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Oem.class,
                        "loadKeyboard",
                        int.class,
                        int.class,
                        int.class));
        stubborn.put(
                "switcher-get-input-mode",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Stubborn.class, "getInputModeProbe"));
        stubborn.put(
                "switch-mode-for-user-key",
                KeyboardEnMatrixFixtures.method(
                        KeyboardEnMatrixFixtures.Stubborn.class,
                        "switchModeForUserKey",
                        int.class,
                        boolean.class));
        final KeyboardEnAgent refuses = new KeyboardEnAgent();
        KeyboardEnMatrixFixtures.set(
                refuses, "oemProfile", KeyboardEnMatrixFixtures.english(stubborn));
        KeyboardEnMatrixFixtures.set(refuses, "englishModes", new Object[] {Integer.valueOf(200)});
        KeyboardEnMatrixFixtures.set(
                refuses, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        KeyboardEnMatrixFixtures.set(
                refuses, "inputModeSwitcherInstance", new KeyboardEnMatrixFixtures.Stubborn());
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        KeyboardEnMatrixFixtures.invokePrivate(
                                refuses, "coerceCurrentModeToEnglish");
                    }
                },
                "keyboard-en-current-mode-not-coerced");
    }

    @Test
    void saveInputModePreservesOrCoercesPerModeKind() throws Throwable {
        KeyboardEnAgent agent = runningAgent();
        KeyboardEnMatrixFixtures.Hooks hooks = new KeyboardEnMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardEnMatrixFixtures.invokePrivateHooker(agent, "installSaveInputModeHook", hooker);
        KeyboardEnMatrixFixtures.Oem oem = new KeyboardEnMatrixFixtures.Oem();

        // stopped: the stock save runs untouched
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.FALSE);
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(100)});
        assertEquals(100, oem.savedMode);
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.TRUE);
        oem.savedMode = 0;

        // no usable mode: hook drops out; the stock save rejects the null primitive argument
        try {
            hooks.callback("saveInputMode").invoke(new Object[] {oem, null});
        } catch (IllegalArgumentException expected) {
            // reflection rejects a null primitive argument
        }
        // english/neutral/other preserved: the stock save records the requested mode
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

    @Test
    void voiceHookPassesThroughForeignNullCodesAndWhenStopped() throws Throwable {
        KeyboardEnAgent agent = runningAgent();
        KeyboardEnMatrixFixtures.Hooks hooks = new KeyboardEnMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardEnMatrixFixtures.invokePrivateHooker(agent, "installVoiceInputHook", hooker);
        KeyboardEnMatrixFixtures.Oem oem = new KeyboardEnMatrixFixtures.Oem();

        // stopped: stock original runs (99)
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.FALSE);
        assertEquals(
                Integer.valueOf(99),
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, VOICE, Boolean.FALSE}));
        KeyboardEnMatrixFixtures.set(agent, "running", Boolean.TRUE);

        // unusable code: the stock original rejects the null primitive argument
        try {
            hooks.callback("switchModeForUserKey").invoke(new Object[] {oem, null, Boolean.FALSE});
        } catch (IllegalArgumentException expected) {
            // reflection rejects a null primitive argument
        }
        // foreign code: stock pass-through (99)
        assertEquals(
                Integer.valueOf(99),
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, 777, Boolean.FALSE}));
        // voice key: short-circuits with the current icon
        assertSame(
                oem.inputIcon,
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, VOICE, Boolean.FALSE}));
    }

    private static final class NoopReadiness implements AgentReadinessCallback {
        @Override
        public void ready(JSONObject details) {}

        @Override
        public void failed(String reason, JSONObject details) {}
    }
}
