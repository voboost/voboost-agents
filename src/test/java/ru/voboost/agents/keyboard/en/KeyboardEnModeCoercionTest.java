package ru.voboost.agents.keyboard.en;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.HookParam;
import ru.voboost.agents.keyboard.KeyboardModeUtils;
import ru.voboost.reflect.Reflect;

class KeyboardEnModeCoercionTest {
    private static final Integer ENGLISH_FIRST = Integer.valueOf(3);
    private static final Integer MODE_SKB_CHINESE = Integer.valueOf(16842752);
    private static final Object[] ENGLISH_MODES = {
        Integer.valueOf(1),
        Integer.valueOf(2),
        ENGLISH_FIRST,
        Integer.valueOf(4),
        Integer.valueOf(5),
        Integer.valueOf(6)
    };
    private static final Object[] LANGUAGE_NEUTRAL_MODES = {
        Integer.valueOf(393216),
        Integer.valueOf(655360),
        Integer.valueOf(327680),
        Integer.valueOf(2424832)
    };
    private static final Object[] CHINESE_LANGUAGE_MODES = {
        Integer.valueOf(16777216),
        MODE_SKB_CHINESE,
        Integer.valueOf(17235968),
        Integer.valueOf(16908288),
        Integer.valueOf(16973824),
        Integer.valueOf(50462720),
        Integer.valueOf(50528256)
    };

    @Test
    void ambiguousLanguageSwitchIsInterceptedBeforeEnglishPostcondition() throws Exception {
        KeyboardEnAgent agent = new KeyboardEnAgent();
        FixtureInputModeSwitcher switcher = new FixtureInputModeSwitcher(agent);
        setAgentField(agent, "reflect", new Reflect());
        setAgentField(agent, "inputModeSwitcherInstance", switcher);
        setAgentField(
                agent,
                "oemProfile",
                AgentKeyboardResolvedProfileHarness.switcher(switcher.getClass()));
        setAgentField(agent, "englishModes", ENGLISH_MODES);
        setAgentField(agent, "languageNeutralModes", LANGUAGE_NEUTRAL_MODES);
        setAgentField(agent, "chineseLanguageModes", CHINESE_LANGUAGE_MODES);
        setAgentField(agent, "enModeFirst", ENGLISH_FIRST);
        setAgentField(agent, "running", Boolean.TRUE);

        assertFalse(KeyboardModeUtils.isEnglishMode(switcher.mode, ENGLISH_MODES));

        agent.coerceCurrentModeToEnglish();

        assertTrue(switcher.saveHookObservedAmbiguousMode);
        assertEquals(ENGLISH_FIRST, switcher.mode);
        assertTrue(KeyboardModeUtils.isEnglishMode(switcher.mode, ENGLISH_MODES));
    }

    @Test
    void exactNumericAndPhoneModesArePreservedWithoutLanguageSwitch() throws Exception {
        for (Object mode : LANGUAGE_NEUTRAL_MODES) {
            KeyboardEnAgent agent = configuredAgent();
            FixtureInputModeSwitcher switcher = new FixtureInputModeSwitcher(agent);
            switcher.mode = (Integer) mode;
            setAgentField(agent, "inputModeSwitcherInstance", switcher);
            setAgentField(
                    agent,
                    "oemProfile",
                    AgentKeyboardResolvedProfileHarness.switcher(switcher.getClass()));

            FixtureParam save = new FixtureParam(switcher, switcher.mode);
            agent.handleSaveInputMode(save);
            agent.coerceCurrentModeToEnglish();

            assertEquals(mode, save.args()[1]);
            assertEquals(mode, switcher.mode);
            assertEquals(0, switcher.switchCalls);
        }
    }

    @Test
    void hotStartFromBlockedStockIvokaModeCoercesThroughTheOemPersistenceTail() throws Exception {
        // Remediation review round 2 (R16): the retained DEX -2 branch leaves
        // IVOka untouched; the EN agent must persist English-first through the
        // same OEM saveInputMode tail instead of aborting activation.
        KeyboardEnAgent agent = new KeyboardEnAgent();
        FixtureInputModeSwitcher switcher = new FixtureInputModeSwitcher(agent);
        switcher.mode = Integer.valueOf(17301504);
        switcher.dexFaithfulLanguageBranch = true;
        setAgentField(agent, "reflect", new Reflect());
        setAgentField(agent, "inputModeSwitcherInstance", switcher);
        java.util.Map<String, Object> bindings = new java.util.LinkedHashMap<>();
        bindings.put(
                "switcher-get-input-mode",
                AgentKeyboardResolvedProfileHarness.method(
                        FixtureInputModeSwitcher.class, "getInputMode"));
        bindings.put(
                "switch-mode-for-user-key",
                AgentKeyboardResolvedProfileHarness.method(
                        FixtureInputModeSwitcher.class,
                        "switchModeForUserKey",
                        int.class,
                        boolean.class));
        bindings.put(
                "save-input-mode",
                AgentKeyboardResolvedProfileHarness.method(
                        FixtureInputModeSwitcher.class, "saveInputMode", int.class));
        setAgentField(agent, "oemProfile", AgentKeyboardResolvedProfileHarness.russian(bindings));
        setAgentField(agent, "englishModes", ENGLISH_MODES);
        setAgentField(agent, "languageNeutralModes", LANGUAGE_NEUTRAL_MODES);
        setAgentField(agent, "chineseLanguageModes", CHINESE_LANGUAGE_MODES);
        setAgentField(
                agent,
                "blockedStockModes",
                new Object[] {Integer.valueOf(17039360), Integer.valueOf(17301504)});
        setAgentField(agent, "enModeFirst", ENGLISH_FIRST);
        setAgentField(agent, "running", Boolean.TRUE);

        agent.coerceCurrentModeToEnglish();

        assertEquals(1, switcher.switchCalls);
        assertEquals(ENGLISH_FIRST, switcher.mode);
    }

    @Test
    void blockedStockSmileyAndIvokaModesAreCoercedLikeTheRuAgent() throws Exception {
        // Remediation 2026-10-04 (R14): the agents are interchangeable, so the
        // EN lock blocks the same stock Smiley/IVOka modes the RU agent blocks
        // — a preserved Smiley resolved the skb_smiley stock layout while the
        // agent declared English.
        KeyboardEnAgent agent = configuredAgent();
        for (int blocked : new int[] {17039360, 17301504}) {
            FixtureParam save = new FixtureParam(agent, Integer.valueOf(blocked));
            agent.handleSaveInputMode(save);
            assertEquals(ENGLISH_FIRST, save.args()[1]);
        }
    }

    @Test
    void unrelatedSpecialModeIsNotCoerced() throws Exception {
        KeyboardEnAgent agent = configuredAgent();
        FixtureParam save = new FixtureParam(agent, Integer.valueOf(12345));

        agent.handleSaveInputMode(save);

        assertEquals(Integer.valueOf(12345), save.args()[1]);
    }

    private static KeyboardEnAgent configuredAgent() throws Exception {
        KeyboardEnAgent agent = new KeyboardEnAgent();
        setAgentField(agent, "reflect", new Reflect());
        setAgentField(agent, "englishModes", ENGLISH_MODES);
        setAgentField(agent, "languageNeutralModes", LANGUAGE_NEUTRAL_MODES);
        setAgentField(agent, "chineseLanguageModes", CHINESE_LANGUAGE_MODES);
        setAgentField(
                agent,
                "blockedStockModes",
                new Object[] {Integer.valueOf(17039360), Integer.valueOf(17301504)});
        setAgentField(agent, "enModeFirst", ENGLISH_FIRST);
        setAgentField(agent, "running", Boolean.TRUE);
        return agent;
    }

    private static void setAgentField(KeyboardEnAgent agent, String name, Object value)
            throws Exception {
        java.lang.reflect.Field field = KeyboardEnAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(agent, value);
    }

    static final class FixtureInputModeSwitcher {
        private static final int MODE_SKB_IVOKA = 17301504;
        private final KeyboardEnAgent agent;
        Integer mode = MODE_SKB_CHINESE;
        boolean saveHookObservedAmbiguousMode;
        int switchCalls;

        /**
         * Retained DEX -2 branch (003f..00b2): IVOka matches no entry —
         * requested=0 and the common tail (01fa..01fc) skips saveInputMode,
         * so the OEM language key leaves the mode untouched.
         */
        boolean dexFaithfulLanguageBranch;

        FixtureInputModeSwitcher(KeyboardEnAgent agent) {
            this.agent = agent;
        }

        public Integer getInputMode() {
            return mode;
        }

        public void saveInputMode(int requested) {
            mode = requested;
        }

        public Object switchModeForUserKey(int keyCode, boolean longPress) {
            assertEquals(-2, keyCode);
            assertFalse(longPress);
            switchCalls++;
            if (dexFaithfulLanguageBranch && mode == MODE_SKB_IVOKA) {
                return Integer.valueOf(800);
            }
            mode = MODE_SKB_CHINESE;
            FixtureParam save = new FixtureParam(this, mode);
            agent.handleSaveInputMode(save);
            saveHookObservedAmbiguousMode = MODE_SKB_CHINESE.equals(save.originalMode);
            mode = (Integer) save.args()[1];
            return null;
        }
    }

    static final class FixtureParam implements HookParam {
        private final Object receiver;
        private final Object[] arguments;
        final Integer originalMode;
        Object result;
        Throwable throwable;

        FixtureParam(Object receiver, Integer mode) {
            this.receiver = receiver;
            this.originalMode = mode;
            this.arguments = new Object[] {receiver, mode};
        }

        @Override
        public Object thiz() {
            return receiver;
        }

        @Override
        public Object[] args() {
            return arguments;
        }

        @Override
        public Object result() {
            return result;
        }

        @Override
        public void setResult(Object result) {
            this.result = result;
        }

        @Override
        public Throwable throwable() {
            return throwable;
        }

        @Override
        public void setThrowable(Throwable throwable) {
            this.throwable = throwable;
        }

        @Override
        public Object invokeOriginal(Object... ignored) {
            throw new AssertionError("original invocation is not expected in the callback");
        }
    }
}
