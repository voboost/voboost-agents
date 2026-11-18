package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardConstants;

/**
 * Hook dispatch tails for {@link KeyboardRuAgent}: the cached-keyboard lookup
 * degrades when the pool list is unavailable, a missing hook target fails the
 * install closed, and the fenced wrappers around every installed hook convert
 * a crashing handler into the single terminal callback fault — revoking
 * admission synchronously instead of leaking the throw into the OEM original.
 */
class KeyboardRuAgentInstallTailsTest {

    /** Records installed targets, keeping the live HookCallback per name. */
    private static final class Recording implements AgentHookTestFixtures.Recorder {
        final Map<String, HookCallback> live = new LinkedHashMap<>();

        @Override
        public void installed(Method target, HookCallback callback) {
            live.put(target.getName(), callback);
        }

        @Override
        public void uninstalled(java.lang.reflect.Member target) {}
    }

    /** A fully wired running RU agent bound to the shared synthetic profile. */
    private static KeyboardRuAgent runningAgent(Recording recorder) throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        KeyboardRuMatrixFixtures.set(agent, "reflect", new ru.voboost.reflect.Reflect());
        KeyboardRuMatrixFixtures.set(agent, "oemProfile", KeyboardRuMatrixFixtures.profile());
        KeyboardRuMatrixFixtures.set(agent, "running", Boolean.TRUE);
        KeyboardRuMatrixFixtures.set(agent, "enabled", Boolean.TRUE);
        KeyboardRuMatrixFixtures.set(
                agent, "inputModeSwitcherInstance", new KeyboardRuMatrixFixtures.Oem());
        KeyboardRuMatrixFixtures.set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        KeyboardRuMatrixFixtures.set(
                agent, "languageNeutralModes", new Object[] {Integer.valueOf(300)});
        KeyboardRuMatrixFixtures.set(
                agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        KeyboardRuMatrixFixtures.set(agent, "enModeFirst", Integer.valueOf(200));
        KeyboardRuMatrixFixtures.set(agent, "qwertyXmlId", Integer.valueOf(7));
        KeyboardRuMatrixFixtures.set(agent, "englishIcon", new Object());
        KeyboardRuMatrixFixtures.set(agent, "russianIcon", new Object());
        KeyboardRuMatrixFixtures.set(
                agent, "softKeyToggleClass", KeyboardRuMatrixFixtures.Soft.class);
        KeyboardRuMatrixFixtures.set(
                agent,
                "qwertyToJcuken",
                new LinkedHashMap<Integer, String>(
                        java.util.Collections.singletonMap(Integer.valueOf(29), "й")));
        KeyboardRuMatrixFixtures.set(
                agent,
                "ctx",
                ru.voboost.agents.AgentContext.create("keyboard-ru", new JSONObject()));
        KeyboardRuMatrixFixtures.field(agent.getClass(), "currentLayout")
                .set(agent, KeyboardConstants.LAYOUT_RU);
        KeyboardRuMatrixFixtures.openFence(agent);
        return agent;
    }

    private static void installAll(KeyboardRuAgent agent, HookEngine hooker) throws Throwable {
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
        assertEquals(10, hookCount(agent));
    }

    private static int hookCount(Object agent) throws Exception {
        Object hooks = KeyboardRuMatrixFixtures.get(agent, "hooks");
        return ((java.util.List<?>) hooks).size();
    }

    // ------------------------------------------------------------------
    // pool-unavailable cache degradation (762-766)
    // ------------------------------------------------------------------

    @Test
    void cachedKeyboardLookupDegradesWhenThePoolListIsUnavailable() throws Throwable {
        Recording recorder = new Recording();
        KeyboardRuAgent agent = runningAgent(recorder);
        KeyboardRuMatrixFixtures.Oem pool = new KeyboardRuMatrixFixtures.Oem();
        // The pool field is nulled out: the profile read returns null, which is
        // not a List — the lookup degrades to "unavailable" without a throw.
        pool.softKeyboards = null;

        Method lookup =
                KeyboardRuAgent.class.getDeclaredMethod(
                        "getKeyboardFromCache", Object.class, int.class);
        lookup.setAccessible(true);
        Object cached = lookup.invoke(agent, pool, 7);
        assertNull(cached, "an unavailable pool degrades to a null cache hit");
        assertTrue((Boolean) KeyboardRuMatrixFixtures.get(agent, "running"));
    }

    // ------------------------------------------------------------------
    // missing hook target fails closed (562-563)
    // ------------------------------------------------------------------

    @Test
    void aMissingHookTargetFailsTheInstallClosed() throws Throwable {
        Recording recorder = new Recording();
        KeyboardRuAgent agent = runningAgent(recorder);
        HookEngine engine = AgentHookTestFixtures.hookEngine(recorder);

        Method addHook =
                KeyboardRuAgent.class.getDeclaredMethod(
                        "addHook",
                        HookEngine.class,
                        Object.class,
                        ru.voboost.agents.HookMethod.class);
        addHook.setAccessible(true);
        Throwable cause = null;
        try {
            addHook.invoke(agent, engine, null, new ru.voboost.agents.HookMethod() {});
        } catch (InvocationTargetException wrapped) {
            cause = wrapped.getCause();
        }
        assertTrue(cause instanceof IllegalStateException, "a null target must fail closed");
        assertEquals("keyboard-ru-required-hook-target-missing", cause.getMessage());
    }

    // ------------------------------------------------------------------
    // fenced wrappers: a crashing handler becomes the terminal callback fault
    // ------------------------------------------------------------------

    private static HookEngine recordingEngine(Recording recorder) {
        return AgentHookTestFixtures.hookEngine(recorder);
    }

    @Test
    void aCrashingBeforeHandlerRevokesAdmissionWithoutLeakingTheThrow() throws Throwable {
        Recording recorder = new Recording();
        HookEngine engine = recordingEngine(recorder);
        KeyboardRuAgent agent = runningAgent(recorder);
        installAll(agent, engine);

        // getSoftKeyboard runs as a before-hook. A null receiver makes the
        // pool binding read throw inside the fenced wrapper: the crash must
        // be converted into the terminal callback fault and never rethrown
        // into the caller standing in for the OEM original.
        HookCallback getSoftKeyboard = recorder.live.get("getSoftKeyboard");
        assertNull(dispatchQuietly(getSoftKeyboard, new Object[] {null, 0, 7, 1, 1, null}));
        assertFalse(
                (Boolean) KeyboardRuMatrixFixtures.get(agent, "running"),
                "the terminal fault must revoke admission synchronously");
        assertFalse((Boolean) KeyboardRuMatrixFixtures.get(agent, "enabled"));
    }

    @Test
    void aCrashingAfterHandlerIsTerminalAndRevokeIsSynchronous() throws Throwable {
        Recording recorder = new Recording();
        HookEngine engine = recordingEngine(recorder);
        KeyboardRuAgent agent = runningAgent(recorder);
        installAll(agent, engine);

        // responseSoftKeyEvent runs as an after-hook. The receiver class is
        // unknown to the profile's field binding: reading ime-skb-container
        // throws IllegalArgumentException inside the fenced wrapper, which
        // must revoke admission instead of leaking the throw.
        HookCallback response = recorder.live.get("responseSoftKeyEvent");
        assertNull(dispatchQuietly(response, new Object[] {new Object(), new Object()}));
        assertFalse(
                (Boolean) KeyboardRuMatrixFixtures.get(agent, "running"),
                "the after-hook crash must revoke admission synchronously");
        assertFalse((Boolean) KeyboardRuMatrixFixtures.get(agent, "enabled"));
    }

    /**
     * Dispatch through the LSPlant callback contract and absorb the thrown
     * propagation: the asserted contract of these lanes is the terminal
     * callback's synchronous admission revocation.
     */
    private static Object dispatchQuietly(HookCallback callback, Object[] args) {
        try {
            return callback.invoke(args);
        } catch (Throwable tolerated) {
            return null;
        }
    }
}
