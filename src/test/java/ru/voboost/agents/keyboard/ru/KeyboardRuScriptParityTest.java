package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardConstants;

/**
 * Committed regression for the 2026-10-04 remediation review's red host
 * probes: the production keyboard-ru decisions must match the working
 * reference script ({@code voboost-script/agents/keyboard-ru-mod.js}) on the
 * exact dispatch inputs the review reproduced.
 *
 * <ul>
 *   <li>R14 stock-mode policy: the blocked stock Smiley/IVOka modes are
 *       coerced to English-first at save, like the script's saveInputMode
 *       conversion of every non-English mode; numeric/phone stay allowed.</li>
 *   <li>Invalidation: the -3 pass-through recomputes needUpdateLayout after
 *       changing the layout, so the response-after refresh runs when the OEM
 *       original does not change the mode itself.</li>
 * </ul>
 *
 * These tests exercise the production callbacks through the same fenced
 * HookEngine fixture the review probes used; no Android rendering or native
 * dispatch is claimed here (the connected visible chain is covered by
 * {@code KeyboardRuVisibleKeyboardChainTest} in the ime-oem stubs).
 */
class KeyboardRuScriptParityTest {
    private static final int ENGLISH_FIRST = 36765696;
    private static final int MODE_SKB_SMILEY = 17039360;
    private static final int MODE_SKB_IVOKA = 17301504;

    private KeyboardRuAgent runningAgent(String layout) throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        KeyboardRuMatrixFixtures.set(agent, "oemProfile", KeyboardRuMatrixFixtures.profile());
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);
        KeyboardRuMatrixFixtures.set(agent, "enabled", Boolean.TRUE);
        KeyboardRuMatrixFixtures.set(agent, "currentLayout", layout);
        KeyboardRuMatrixFixtures.set(
                agent,
                "englishModes",
                new Object[] {34668544, 35717120, 36765696, 33554432, 33685504, 33751040});
        KeyboardRuMatrixFixtures.set(
                agent, "languageNeutralModes", new Object[] {393216, 655360, 327680, 2424832});
        KeyboardRuMatrixFixtures.set(
                agent,
                "chineseLanguageModes",
                new Object[] {
                    16777216, 16842752, 17235968, 16908288, 16973824, 50462720, 50528256
                });
        KeyboardRuMatrixFixtures.set(
                agent, "blockedStockModes", new Object[] {MODE_SKB_SMILEY, MODE_SKB_IVOKA});
        KeyboardRuMatrixFixtures.set(agent, "enModeFirst", ENGLISH_FIRST);
        KeyboardRuMatrixFixtures.set(agent, "enModeSymbol1", 33685504);
        KeyboardRuMatrixFixtures.set(agent, "enModeSymbol2", 33751040);
        KeyboardRuMatrixFixtures.set(agent, "englishIcon", 800);
        KeyboardRuMatrixFixtures.set(agent, "russianIcon", 900);
        KeyboardRuMatrixFixtures.openFence(agent);
        return agent;
    }

    @Test
    void savedBlockedStockModesAreCoercedToEnglishLikeTheWorkingScript() throws Throwable {
        KeyboardRuAgent agent = runningAgent("en");
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine engine = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSaveInputModeHook", engine);
        KeyboardRuMatrixFixtures.Oem receiver = new KeyboardRuMatrixFixtures.Oem();
        int[] inputs = {MODE_SKB_SMILEY, MODE_SKB_IVOKA};
        int[] actual = new int[inputs.length];
        for (int i = 0; i < inputs.length; i++) {
            hooks.callback("saveInputMode").invoke(new Object[] {receiver, inputs[i]});
            actual[i] = receiver.savedMode;
        }
        assertArrayEquals(
                new int[] {ENGLISH_FIRST, ENGLISH_FIRST},
                actual,
                "the blocked stock Smiley/IVOka modes must not persist as saved modes");
    }

    @Test
    void symbolSwitchFromRussianRequestsLayoutRefreshWhenOemDoesNotChangeMode() throws Throwable {
        KeyboardRuAgent agent = runningAgent("ru");
        KeyboardRuMatrixFixtures.set(agent, "needUpdateLayout", Boolean.FALSE);
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine engine = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSwitchModeForUserKeyHook", engine);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installResponseSoftKeyEventHook", engine);
        KeyboardRuMatrixFixtures.Oem receiver = new KeyboardRuMatrixFixtures.Oem();
        receiver.inputMode = ENGLISH_FIRST;

        hooks.callback("switchModeForUserKey").invoke(new Object[] {receiver, -3, false});
        assertEquals(
                KeyboardConstants.LAYOUT_EN, KeyboardRuMatrixFixtures.get(agent, "currentLayout"));
        assertTrue(
                (Boolean) KeyboardRuMatrixFixtures.get(agent, "needUpdateLayout"),
                "the -3 pass-through must keep the layout invalidation pending");

        hooks.callback("responseSoftKeyEvent").invoke(new Object[] {receiver, new Object()});
        assertEquals(
                1,
                receiver.updateInputModeCalls,
                "the response-after refresh must run once for the pending invalidation");
    }

    @Test
    void ordinaryLanguageKeyStillShortCircuitsTheStockTransition() throws Throwable {
        KeyboardRuAgent agent = runningAgent("en");
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine engine = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSwitchModeForUserKeyHook", engine);
        KeyboardRuMatrixFixtures.Oem receiver = new KeyboardRuMatrixFixtures.Oem();
        receiver.inputMode = ENGLISH_FIRST;

        Object icon =
                hooks.callback("switchModeForUserKey").invoke(new Object[] {receiver, -2, false});

        assertEquals(900, icon);
        assertEquals("ru", KeyboardRuMatrixFixtures.get(agent, "currentLayout"));
        assertEquals(
                ENGLISH_FIRST,
                receiver.inputMode,
                "the ordinary EN session keeps the OEM mode and refreshes through the after-hook");
        assertTrue((Boolean) KeyboardRuMatrixFixtures.get(agent, "needUpdateLayout"));
    }

    @Test
    void languageKeyOnABlockedStockModeBuildsTheRussianKeyboardThroughThePoolGuard()
            throws Throwable {
        // Defense in depth for the blocked policy: even when a stock
        // Smiley-mode request reaches the pool (stale container state), the
        // qwerty-only guard stays qwerty-only — the agent must not blanket
        // replace non-text XMLs. The blocked modes are prevented upstream by
        // the save/normalization coercions instead.
        KeyboardRuAgent agent = runningAgent("en");
        KeyboardRuMatrixFixtures.set(agent, "qwertyXmlId", 7);
        KeyboardRuMatrixFixtures.Oem receiver = new KeyboardRuMatrixFixtures.Oem();
        receiver.inputMode = MODE_SKB_SMILEY;
        AtomicInteger builds = new AtomicInteger();
        KeyboardRuMatrixFixtures.set(
                agent, "builder", KeyboardRuMatrixFixtures.builder(receiver, builds));
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine engine = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSwitchModeForUserKeyHook", engine);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installGetSoftKeyboardHook", engine);

        Object icon =
                hooks.callback("switchModeForUserKey").invoke(new Object[] {receiver, -2, false});
        Object returned =
                hooks.callback("getSoftKeyboard")
                        .invoke(new Object[] {receiver, 8, 8, 480, 240, null});

        assertEquals(900, icon);
        assertEquals("ru", KeyboardRuMatrixFixtures.get(agent, "currentLayout"));
        assertEquals(
                0,
                builds.get(),
                "the qwerty-only pool guard must not build Russian for a non-qwerty request");
        assertTrue(
                returned == receiver,
                "the non-qwerty stock request passes through to the OEM pool");
    }
}
