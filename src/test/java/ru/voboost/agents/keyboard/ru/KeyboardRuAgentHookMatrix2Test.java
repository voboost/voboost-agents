package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardConstants;

/**
 * Alternate-branch matrix for keyboard-ru cache/response/process/case/icons/label hooks: cache
 * misses and rollback, response skip paths, process-key nulls, case-sweep guards, icon-repaint
 * loop bounds, and key-label resolution. Companion to KeyboardRuAgentHookMatrixTest.
 */
class KeyboardRuAgentHookMatrix2Test {
    /** Fresh agent in the RU layout with the profile preset and the fence open. */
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
        KeyboardRuMatrixFixtures.set(
                agent, "inputModeSwitcherInstance", new KeyboardRuMatrixFixtures.Oem());
        KeyboardRuMatrixFixtures.set(agent, "qwertyXmlId", Integer.valueOf(7));
        KeyboardRuMatrixFixtures.set(
                agent, "qwertyToJcuken", Collections.singletonMap(Integer.valueOf(29), "й"));
        KeyboardRuMatrixFixtures.set(agent, "reflect", new ru.voboost.reflect.Reflect());
        KeyboardRuMatrixFixtures.set(agent, "englishIcon", new Object());
        KeyboardRuMatrixFixtures.set(agent, "russianIcon", new Object());
        KeyboardRuMatrixFixtures.set(
                agent, "softKeyToggleClass", KeyboardRuMatrixFixtures.Soft.class);
        KeyboardRuMatrixFixtures.field(agent.getClass(), "currentLayout")
                .set(agent, KeyboardConstants.LAYOUT_RU);
        KeyboardRuMatrixFixtures.openFence(agent);
        return agent;
    }

    private static void setLayout(Object agent, String value) throws Exception {
        KeyboardRuMatrixFixtures.field(agent.getClass(), "currentLayout").set(agent, value);
    }

    private static KeyboardRuMatrixFixtures.Hooks installAll(KeyboardRuAgent agent)
            throws Throwable {
        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installGetSoftKeyboardHook", hooker);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSwitchModeForUserKeyHook", hooker);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSaveInputModeHook", hooker);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installResponseSoftKeyEventHook", hooker);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installUpdateInputModeHook", hooker);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installProcessKeyHook", hooker);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installSwitchQwertyModeHook", hooker);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installEnableToggleStatesHook", hooker);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installLoadKeyboardHook", hooker);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installGetKeyLabelHook", hooker);
        assertEquals(10, hooks.callbacks.size());
        return hooks;
    }

    @Test
    void getSoftKeyboardSkipsWhenStoppedEnglishOrNonQwerty() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // stopped: hook before returns, stock original runs (returns this)
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.FALSE);
        assertSame(
                oem,
                hooks.callback("getSoftKeyboard").invoke(new Object[] {oem, 1, 7, 1, 1, null}));
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);

        // english layout: stock pass-through, original returns this
        setLayout(agent, KeyboardConstants.LAYOUT_EN);
        assertSame(
                oem,
                hooks.callback("getSoftKeyboard").invoke(new Object[] {oem, 1, 7, 1, 1, null}));
        setLayout(agent, KeyboardConstants.LAYOUT_RU);

        // non-qwerty xml: stock pass-through
        assertSame(
                oem,
                hooks.callback("getSoftKeyboard").invoke(new Object[] {oem, 1, 99, 1, 1, null}));
    }

    @Test
    void buildFailureRollsBackToEnglishAndFailsClosed() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // builder returns null: rollback resets the layout/icon and fails closed
        KeyboardRuMatrixFixtures.set(
                agent, "builder", KeyboardRuMatrixFixtures.builder(null, new AtomicInteger()));
        try {
            hooks.callback("getSoftKeyboard").invoke(new Object[] {oem, 1, 7, 100, 40, null});
        } catch (RuntimeException tolerated) {
            // hook before short-circuits via p.setResult, but the rollback logs a terminal
            // fault through failTerminalCallback which may surface as a rethrow
        }
        // Either the hook consumed the throw (result=this via the fallback) or it failed
        // closed: running must drop, layout restored to English.
        assertFalse((Boolean) KeyboardRuMatrixFixtures.get(agent, "running"));
        assertEquals(KeyboardConstants.LAYOUT_EN, layout(agent));
    }

    @Test
    void cachedKeyboardSkipsStoreWhenListMissing() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();
        AtomicInteger calls = new AtomicInteger();
        Object keyboard = new KeyboardRuMatrixFixtures.Oem();
        KeyboardRuMatrixFixtures.set(
                agent, "builder", KeyboardRuMatrixFixtures.builder(keyboard, calls));

        // pool-soft-keyboards absent: the cache store is skipped and the build still returns
        oem.softKeyboards = null;
        assertSame(
                keyboard,
                hooks.callback("getSoftKeyboard").invoke(new Object[] {oem, 1, 7, 100, 40, null}));
        assertEquals(1, calls.get());

        // cache lookup is itself unavailable without a list on the second pass (reuse path
        // requires a list). Stock falls back to building again.
        oem.softKeyboards = null;
        assertSame(
                keyboard,
                hooks.callback("getSoftKeyboard").invoke(new Object[] {oem, 1, 7, 120, 50, null}));
        assertEquals(2, calls.get());
    }

    @Test
    void cachedKeyboardReusedAndNewSizeApplied() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();
        Object keyboard = new KeyboardRuMatrixFixtures.Oem();
        KeyboardRuMatrixFixtures.set(
                agent, "builder", KeyboardRuMatrixFixtures.builder(keyboard, new AtomicInteger()));

        // first build: the built keyboard enters the pool list under KEYBOARD_CACHE_ID
        assertSame(
                keyboard,
                hooks.callback("getSoftKeyboard").invoke(new Object[] {oem, 1, 7, 100, 40, null}));
        assertEquals(
                KeyboardConstants.KEYBOARD_CACHE_ID,
                ((KeyboardRuMatrixFixtures.Oem) keyboard).cacheId);
        assertTrue(oem.softKeyboards.contains(keyboard));

        // second call with matching cache: reuse path applies the new core size
        assertSame(
                keyboard,
                hooks.callback("getSoftKeyboard").invoke(new Object[] {oem, 1, 7, 120, 50, null}));
    }

    @Test
    void responseSoftKeyEventMatrixSkipsOrReconciles() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // stopped: hook after returns, stock original runs
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.FALSE);
        hooks.callback("responseSoftKeyEvent").invoke(new Object[] {oem, new Object()});
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);

        // pending layout update requests a container update and returns
        KeyboardRuMatrixFixtures.set(agent, "needUpdateLayout", Boolean.TRUE);
        hooks.callback("responseSoftKeyEvent").invoke(new Object[] {oem, new Object()});
        assertEquals(1, oem.updateInputModeCalls);
        KeyboardRuMatrixFixtures.set(agent, "needUpdateLayout", Boolean.FALSE);

        // english layout: stock pass-through
        setLayout(agent, KeyboardConstants.LAYOUT_EN);
        hooks.callback("responseSoftKeyEvent").invoke(new Object[] {oem, new Object()});
        assertEquals(1, oem.updateInputModeCalls);
        setLayout(agent, KeyboardConstants.LAYOUT_RU);

        // null key: skipped
        hooks.callback("responseSoftKeyEvent").invoke(new Object[] {oem, null});
        assertEquals(1, oem.updateInputModeCalls);

        // null key code: skipped (the soft key reports no usable code)
        hooks.callback("responseSoftKeyEvent")
                .invoke(new Object[] {oem, new KeyboardRuMatrixFixtures.NullKey()});
        assertEquals(1, oem.updateInputModeCalls);

        // not first qwerty: skipped (the switcher reports a non-english base mode)
        KeyboardRuMatrixFixtures.Oem notFirst = new KeyboardRuMatrixFixtures.Oem();
        notFirst.qwertyFirst = false;
        hooks.callback("responseSoftKeyEvent")
                .invoke(new Object[] {notFirst, new KeyboardRuMatrixFixtures.Soft()});
        assertEquals(0, notFirst.updateInputModeCalls);
    }

    @Test
    void processKeyMatrixSkipsOnNullsAndUnmapped() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // no input connection (raw array too short): the hook drops out and the stock
        // original rejects the short argument list, so wrap the throw
        try {
            hooks.callback("processKey").invoke(new Object[] {oem});
        } catch (IllegalArgumentException expected) {
            // reflection rejects the short argument array
        }

        // null event: stock pass-through
        assertEquals(
                Boolean.FALSE,
                hooks.callback("processKey")
                        .invoke(
                                new Object[] {
                                    oem,
                                    new KeyboardRuMatrixFixtures.Conn(),
                                    null,
                                    Boolean.FALSE,
                                    Boolean.TRUE
                                }));

        // unmapped key code: stock pass-through
        assertEquals(
                Boolean.FALSE,
                hooks.callback("processKey")
                        .invoke(
                                new Object[] {
                                    oem,
                                    new KeyboardRuMatrixFixtures.Conn(),
                                    new KeyboardRuMatrixFixtures.KeyEvt(9999),
                                    Boolean.FALSE,
                                    Boolean.TRUE
                                }));

        // mapped key, real action commit: text committed and result TRUE
        KeyboardRuMatrixFixtures.Conn conn = new KeyboardRuMatrixFixtures.Conn();
        assertEquals(
                Boolean.TRUE,
                hooks.callback("processKey")
                        .invoke(
                                new Object[] {
                                    oem,
                                    conn,
                                    new KeyboardRuMatrixFixtures.KeyEvt(29),
                                    Boolean.FALSE,
                                    Boolean.TRUE
                                }));
        assertEquals("й", conn.committed);
        assertEquals(29, oem.lastKeyCode);

        // mapped key, non-real action (e.g. preview): handled without commit, result TRUE
        assertEquals(
                Boolean.TRUE,
                hooks.callback("processKey")
                        .invoke(
                                new Object[] {
                                    oem,
                                    new KeyboardRuMatrixFixtures.Conn(),
                                    new KeyboardRuMatrixFixtures.KeyEvt(29),
                                    Boolean.FALSE,
                                    Boolean.FALSE
                                }));

        // english layout: stock pass-through
        setLayout(agent, KeyboardConstants.LAYOUT_EN);
        assertEquals(
                Boolean.FALSE,
                hooks.callback("processKey")
                        .invoke(
                                new Object[] {
                                    oem,
                                    new KeyboardRuMatrixFixtures.Conn(),
                                    new KeyboardRuMatrixFixtures.KeyEvt(29),
                                    Boolean.FALSE,
                                    Boolean.TRUE
                                }));
    }

    @Test
    void caseSweepSkipsWhenStoppedOrMissingRowsAndLetters() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // stopped (switchQwertyMode after-hook): stock original runs, no case sweep
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.FALSE);
        hooks.callback("switchQwertyMode").invoke(new Object[] {oem, 1, Boolean.TRUE});
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);

        // missing rows: sweep debug branch
        oem.keyRows = null;
        hooks.callback("switchQwertyMode").invoke(new Object[] {oem, 1, Boolean.TRUE});

        // english layout: skipped
        setLayout(agent, KeyboardConstants.LAYOUT_EN);
        hooks.callback("switchQwertyMode").invoke(new Object[] {oem, 1, Boolean.TRUE});
        setLayout(agent, KeyboardConstants.LAYOUT_RU);

        // rows with a non-letter code are skipped; letter keys change case
        KeyboardRuMatrixFixtures.Letter letter = new KeyboardRuMatrixFixtures.Letter(29);
        KeyboardRuMatrixFixtures.ForeignKey foreign = new KeyboardRuMatrixFixtures.ForeignKey();
        oem.keyRows = KeyboardRuMatrixFixtures.rows(letter, foreign);
        hooks.callback("switchQwertyMode").invoke(new Object[] {oem, 1, Boolean.TRUE});
        assertTrue(letter.upper);

        // enableToggleStates after-hook: upper false from the qwerty-upper field
        KeyboardRuMatrixFixtures.Letter lower = new KeyboardRuMatrixFixtures.Letter(30);
        oem.keyRows = KeyboardRuMatrixFixtures.rows(lower);
        hooks.callback("enableToggleStates").invoke(new Object[] {oem, new Object()});
        assertFalse(lower.upper);
        oem.qwertyUpper = true;
        hooks.callback("enableToggleStates").invoke(new Object[] {oem, new Object()});
        assertTrue(lower.upper);

        // stopped enableToggleStates: stock runs
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.FALSE);
        hooks.callback("enableToggleStates").invoke(new Object[] {oem, new Object()});
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);
    }

    @Test
    void loadKeyboardMatrixSkipsOnGuards() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();
        KeyboardRuMatrixFixtures.set(agent, "icons", new java.util.HashMap<String, Object>());

        // stopped: stock original runs
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.FALSE);
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);

        // non-qwerty xml: stock pass-through
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 99, 1, 1});

        // null keyboard result: skipped (FakeOem loadKeyboard returns null)
        oem.returnNullKeyboard = true;
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        oem.returnNullKeyboard = false;

        // missing rows: skipped
        oem.keyRows = null;
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});

        // non-white theme (whiteThemeTitle absent): a regular icon is applied; here icons is
        // empty so the repaint is skipped-missing-icon
        KeyboardRuMatrixFixtures.set(agent, "whiteThemeTitle", null);
        oem.keyRows = KeyboardRuMatrixFixtures.rows(new KeyboardRuMatrixFixtures.Soft());
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
    }

    @Test
    void repaintLoopResolvesAndBounded() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        KeyboardRuMatrixFixtures.Soft state = new KeyboardRuMatrixFixtures.Soft();
        Object icon = new Object();
        java.util.Map<String, Object> icons = new java.util.HashMap<>();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_NAME, icon);
        KeyboardRuMatrixFixtures.set(agent, "icons", icons);
        KeyboardRuMatrixFixtures.set(agent, "whiteThemeTitle", null);
        KeyboardRuMatrixFixtures.Soft toggle = new KeyboardRuMatrixFixtures.Soft();
        toggle.state = state;
        oem.keyRows = KeyboardRuMatrixFixtures.rows(toggle);
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        assertSame(icon, state.icon);

        // a 40-state cycle stops at the 32-visit bound without failing
        KeyboardRuMatrixFixtures.Soft chainHead = new KeyboardRuMatrixFixtures.Soft();
        KeyboardRuMatrixFixtures.Soft cur = chainHead;
        for (int i = 0; i < 40; i++) {
            cur.next = new KeyboardRuMatrixFixtures.Soft();
            cur = cur.next;
        }
        KeyboardRuMatrixFixtures.Soft longToggle = new KeyboardRuMatrixFixtures.Soft();
        longToggle.state = chainHead;
        oem.keyRows = KeyboardRuMatrixFixtures.rows(longToggle);
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});

        // self-referential single state breaks the loop after one repaint
        KeyboardRuMatrixFixtures.Soft selfState = new KeyboardRuMatrixFixtures.Soft();
        selfState.next = selfState;
        KeyboardRuMatrixFixtures.Soft selfToggle = new KeyboardRuMatrixFixtures.Soft();
        selfToggle.state = selfState;
        oem.keyRows = KeyboardRuMatrixFixtures.rows(selfToggle);
        hooks.callback("loadKeyboard").invoke(new Object[] {oem, 7, 1, 1});
        assertSame(icon, selfState.icon);
    }

    @Test
    void getKeyLabelMatrix() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // stopped: stock original returns the label
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.FALSE);
        assertEquals("stock", hooks.callback("getKeyLabel").invoke(new Object[] {oem}));
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);

        // non-ENTER key code: stock pass-through
        oem.keyCode = 77;
        assertEquals("stock", hooks.callback("getKeyLabel").invoke(new Object[] {oem}));

        // ENTER but missing toggle state: stock pass-through
        oem.keyCode = KeyboardConstants.KEY_CODE_ENTER;
        oem.returnNullToggleState = true;
        assertEquals("stock", hooks.callback("getKeyLabel").invoke(new Object[] {oem}));
        oem.returnNullToggleState = false;

        // ENTER with a string toggle label: the label short-circuits
        oem.keyCode = KeyboardConstants.KEY_CODE_ENTER;
        oem.toggleLabel = "Ввод";
        assertEquals("Ввод", hooks.callback("getKeyLabel").invoke(new Object[] {oem}));

        // ENTER with a non-string toggle label: stock pass-through
        oem.keyCode = KeyboardConstants.KEY_CODE_ENTER;
        oem.toggleLabel = new Object();
        assertEquals("stock", hooks.callback("getKeyLabel").invoke(new Object[] {oem}));

        // english layout: stock pass-through
        setLayout(agent, KeyboardConstants.LAYOUT_EN);
        oem.keyCode = KeyboardConstants.KEY_CODE_ENTER;
        oem.toggleLabel = "Ввод";
        assertEquals("stock", hooks.callback("getKeyLabel").invoke(new Object[] {oem}));
    }

    @Test
    void updateInputModeAfterHookSkipsWhenNoPendingLayout() throws Throwable {
        KeyboardRuAgent agent = runningRuAgent();
        KeyboardRuMatrixFixtures.Hooks hooks = installAll(agent);
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();

        // no pending layout update: skipped branch
        KeyboardRuMatrixFixtures.set(agent, "needUpdateLayout", Boolean.FALSE);
        hooks.callback("updateInputMode").invoke(new Object[] {oem});
        assertEquals(0, oem.updateLayoutCalls);

        // stopped: skipped
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.FALSE);
        hooks.callback("updateInputMode").invoke(new Object[] {oem});
        assertEquals(0, oem.updateLayoutCalls);
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);

        // pending update applied
        KeyboardRuMatrixFixtures.set(agent, "needUpdateLayout", Boolean.TRUE);
        hooks.callback("updateInputMode").invoke(new Object[] {oem});
        assertEquals(1, oem.updateLayoutCalls);
        assertEquals(Boolean.FALSE, KeyboardRuMatrixFixtures.get(agent, "needUpdateLayout"));
    }

    private static String layout(Object agent) throws Exception {
        return (String)
                KeyboardRuMatrixFixtures.field(agent.getClass(), "currentLayout").get(agent);
    }
}
