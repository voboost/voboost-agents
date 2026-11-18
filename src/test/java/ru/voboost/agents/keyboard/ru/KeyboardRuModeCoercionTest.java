package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.HookParam;
import ru.voboost.agents.keyboard.KeyboardModeUtils;
import ru.voboost.agents.keyboard.KeyboardOemContract;
import ru.voboost.reflect.Reflect;

class KeyboardRuModeCoercionTest {
    private static final Integer ENGLISH_FIRST = Integer.valueOf(36765696);
    private static final Integer MODE_SKB_CHINESE = Integer.valueOf(16842752);
    private static final Integer MODE_SKB_SYMBOL1_CN = Integer.valueOf(16908288);
    private static final Object[] ENGLISH_MODES = {
        Integer.valueOf(34668544),
        Integer.valueOf(35717120),
        ENGLISH_FIRST,
        Integer.valueOf(33554432),
        Integer.valueOf(33685504),
        Integer.valueOf(33751040)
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
        MODE_SKB_SYMBOL1_CN,
        Integer.valueOf(16973824),
        Integer.valueOf(50462720),
        Integer.valueOf(50528256)
    };

    @Test
    void hotStartChineseModeUsesInstalledSaveHookBeforeReadinessPostcondition() throws Exception {
        KeyboardRuAgent agent = configuredAgent();
        FixtureInputModeSwitcher switcher = new FixtureInputModeSwitcher(agent);
        setAgentField(agent, "inputModeSwitcherInstance", switcher);
        setAgentField(
                agent,
                "oemProfile",
                AgentKeyboardResolvedProfileHarness.switcher(switcher.getClass()));

        assertFalse(KeyboardModeUtils.isEnglishMode(switcher.mode, ENGLISH_MODES));

        agent.coerceCurrentModeToEnglish();

        assertEquals(1, switcher.switchHookDispatches);
        assertEquals(0, switcher.switchHookShortCircuits);
        assertEquals(1, switcher.oemSwitchCalls);
        assertTrue(switcher.saveHookObservedAmbiguousMode);
        assertEquals(ENGLISH_FIRST, switcher.mode);
        assertEquals("en", getAgentField(agent, "currentLayout"));
        assertFalse(((Boolean) getAgentField(agent, "needUpdateLayout")).booleanValue());
        assertNull(((ThreadLocal<?>) getAgentField(agent, "activationLanguageSwitchBypass")).get());
        assertTrue(KeyboardModeUtils.isEnglishMode(switcher.mode, ENGLISH_MODES));
    }

    @Test
    void failedOemNormalizationClearsBypassAndCanRetryWithoutChangingLayout() throws Exception {
        final KeyboardRuAgent agent = configuredAgent();
        FixtureInputModeSwitcher switcher = new FixtureInputModeSwitcher(agent);
        switcher.failOemSwitch = true;
        setAgentField(agent, "inputModeSwitcherInstance", switcher);
        setAgentField(
                agent,
                "oemProfile",
                AgentKeyboardResolvedProfileHarness.switcher(switcher.getClass()));

        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        agent.coerceCurrentModeToEnglish();
                    }
                });

        assertEquals("en", getAgentField(agent, "currentLayout"));
        assertFalse(((Boolean) getAgentField(agent, "needUpdateLayout")).booleanValue());
        assertNull(((ThreadLocal<?>) getAgentField(agent, "activationLanguageSwitchBypass")).get());
        assertEquals(0, switcher.switchHookShortCircuits);

        switcher.failOemSwitch = false;
        agent.coerceCurrentModeToEnglish();

        assertEquals(ENGLISH_FIRST, switcher.mode);
        assertEquals("en", getAgentField(agent, "currentLayout"));
        assertFalse(((Boolean) getAgentField(agent, "needUpdateLayout")).booleanValue());
        assertEquals(2, switcher.switchHookDispatches);
        assertEquals(1, switcher.oemSwitchCalls);
    }

    @Test
    void exactNumericAndPhoneModesStayUnchangedAtSaveAndHotStart() throws Exception {
        for (Object mode : LANGUAGE_NEUTRAL_MODES) {
            KeyboardRuAgent agent = configuredAgent();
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
            assertEquals(0, switcher.switchHookDispatches);
            assertEquals(0, switcher.oemSwitchCalls);
        }
    }

    @Test
    void allExactChineseAndBlockedStockModesAreCoercedToEnglish() throws Exception {
        // Remediation 2026-10-04 (R14): the stock Smiley/IVOka modes are
        // blocked explicitly instead of being preserved — a preserved Smiley
        // made getSkbLayout resolve skb_smiley so the stock pool guard kept
        // serving the stock object after the language key selected RU.
        KeyboardRuAgent agent = configuredAgent();
        for (Object mode : CHINESE_LANGUAGE_MODES) {
            FixtureParam save = new FixtureParam(agent, (Integer) mode);
            agent.handleSaveInputMode(save);
            assertEquals(ENGLISH_FIRST, save.args()[1]);
        }

        for (int blocked : new int[] {17039360, 17301504}) {
            FixtureParam save = new FixtureParam(agent, Integer.valueOf(blocked));
            agent.handleSaveInputMode(save);
            assertEquals(ENGLISH_FIRST, save.args()[1]);
        }
    }

    @Test
    void hotStartFromBlockedStockSmileyModeCoercesThroughTheOemLanguageDispatch() throws Exception {
        KeyboardRuAgent agent = configuredAgent();
        FixtureInputModeSwitcher switcher = new FixtureInputModeSwitcher(agent);
        switcher.mode = Integer.valueOf(17039360);
        switcher.dexFaithfulLanguageBranch = true;
        setAgentField(agent, "inputModeSwitcherInstance", switcher);
        setAgentField(agent, "oemProfile", switcherProfile(switcher));

        agent.coerceCurrentModeToEnglish();

        assertEquals(1, switcher.switchHookDispatches);
        assertEquals(0, switcher.switchHookShortCircuits);
        assertEquals(1, switcher.oemSwitchCalls);
        assertEquals(ENGLISH_FIRST, switcher.mode);
        assertEquals("en", getAgentField(agent, "currentLayout"));
        assertFalse(((Boolean) getAgentField(agent, "needUpdateLayout")).booleanValue());
        assertNull(((ThreadLocal<?>) getAgentField(agent, "activationLanguageSwitchBypass")).get());
    }

    @Test
    void hotStartFromBlockedStockIvokaModeCoercesThroughTheOemPersistenceTail() throws Exception {
        // Remediation review round 2 (R16): the retained DEX -2 branch has no
        // IVOka entry — the OEM language key leaves the mode untouched. The
        // agent must not abort activation; it persists English-first through
        // the same saveInputMode tail the -2 dispatch ends with.
        KeyboardRuAgent agent = configuredAgent();
        FixtureInputModeSwitcher switcher = new FixtureInputModeSwitcher(agent);
        switcher.mode = Integer.valueOf(17301504);
        switcher.dexFaithfulLanguageBranch = true;
        setAgentField(agent, "inputModeSwitcherInstance", switcher);
        setAgentField(agent, "oemProfile", switcherProfile(switcher));

        agent.coerceCurrentModeToEnglish();

        assertEquals(1, switcher.switchHookDispatches);
        assertEquals(0, switcher.switchHookShortCircuits);
        assertEquals(1, switcher.oemSwitchCalls);
        assertEquals(ENGLISH_FIRST, switcher.mode);
        assertEquals("en", getAgentField(agent, "currentLayout"));
        assertNull(((ThreadLocal<?>) getAgentField(agent, "activationLanguageSwitchBypass")).get());
    }

    /** Resolved profile binding the fixture's input-mode members, incl. save. */
    private static KeyboardOemContract.RussianProfile switcherProfile(
            FixtureInputModeSwitcher switcher) throws Exception {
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
        return AgentKeyboardResolvedProfileHarness.russian(bindings);
    }

    private static KeyboardRuAgent configuredAgent() throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        setAgentField(agent, "reflect", new Reflect());
        setAgentField(agent, "englishModes", ENGLISH_MODES);
        setAgentField(agent, "languageNeutralModes", LANGUAGE_NEUTRAL_MODES);
        setAgentField(agent, "chineseLanguageModes", CHINESE_LANGUAGE_MODES);
        setAgentField(
                agent,
                "blockedStockModes",
                new Object[] {Integer.valueOf(17039360), Integer.valueOf(17301504)});
        setAgentField(agent, "enModeFirst", ENGLISH_FIRST);
        setAgentField(agent, "russianIcon", Integer.valueOf(900));
        setAgentField(agent, "running", Boolean.TRUE);
        return agent;
    }

    private static void setAgentField(KeyboardRuAgent agent, String name, Object value)
            throws Exception {
        java.lang.reflect.Field field = KeyboardRuAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(agent, value);
    }

    private static Object getAgentField(KeyboardRuAgent agent, String name) throws Exception {
        java.lang.reflect.Field field = KeyboardRuAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(agent);
    }

    static final class FixtureInputModeSwitcher {
        private static final int MODE_SKB_SMILEY = 17039360;
        private static final int MODE_SKB_IVOKA = 17301504;
        private final KeyboardRuAgent agent;
        Integer mode = MODE_SKB_CHINESE;
        boolean saveHookObservedAmbiguousMode;
        boolean failOemSwitch;
        int switchHookDispatches;
        int switchHookShortCircuits;
        int oemSwitchCalls;

        /**
         * When set, the OEM -2 dispatch follows the retained DEX branch table
         * (switchModeForUserKey 003f..00b2) instead of the legacy fixture
         * shortcut: Chinese/Symbol1CN→Chinese, Smiley→Chinese, Symbol/HW
         * modes→English variants; IVOka matches NO entry, requested=0 and the
         * common tail (01fa..01fc) skips saveInputMode — the mode stays.
         */
        boolean dexFaithfulLanguageBranch;

        FixtureInputModeSwitcher(KeyboardRuAgent agent) {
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
            switchHookDispatches++;
            FixtureParam dispatch = new FixtureParam(this, keyCode, longPress);
            Object handled = agent.handleSwitchModeForUserKey(dispatch);
            if (handled != null) {
                switchHookShortCircuits++;
                return handled;
            }
            if (failOemSwitch) throw new IllegalStateException("fixture-oem-switch-failed");
            oemSwitchCalls++;
            if (dexFaithfulLanguageBranch) {
                // Retained DEX 003f..00b2 mode table; IVOka is absent from it.
                if (mode == MODE_SKB_CHINESE
                        || mode == MODE_SKB_SYMBOL1_CN
                        || mode == MODE_SKB_SMILEY) {
                    persistMode(MODE_SKB_CHINESE);
                } else if (mode == 34668544
                        || mode == 35717120
                        || mode == 36765696
                        || mode == 33685504
                        || mode == 33751040
                        || mode == 17235968) {
                    persistMode(34668544);
                }
                // IVOka and unknown modes: requested=0, no save, mode kept.
                return Integer.valueOf(800);
            }
            mode = MODE_SKB_SYMBOL1_CN;
            FixtureParam save = new FixtureParam(this, mode);
            agent.handleSaveInputMode(save);
            saveHookObservedAmbiguousMode = MODE_SKB_SYMBOL1_CN.equals(save.originalMode);
            mode = (Integer) save.args()[1];
            return null;
        }

        /**
         * The OEM common tail (DEX 01fd): persist the requested mode through
         * the OEM saveInputMode member — on the device that member is hooked
         * by the production save hook, so the fixture routes through it too.
         */
        private void persistMode(int requested) {
            if (requested == 0 || requested == mode) return;
            FixtureParam save = new FixtureParam(this, requested);
            agent.handleSaveInputMode(save);
            mode = (Integer) save.args()[1];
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

        FixtureParam(Object receiver, int keyCode, boolean longPress) {
            this.receiver = receiver;
            this.originalMode = null;
            this.arguments =
                    new Object[] {receiver, Integer.valueOf(keyCode), Boolean.valueOf(longPress)};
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
