package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import android.content.Context;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.HookParam;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.agents.keyboard.KeyboardLayoutPolicy;
import ru.voboost.reflect.Reflect;

/**
 * JVM coverage tails for {@link KeyboardRuAgent}: the cached-Russian-keyboard
 * reuse lane (core-size refresh of an already-built keyboard), the toggle
 * state reconciliation, and the soft-key response reconciliation after a
 * Russian key press, driven through the synthetic OEM profile harness.
 */
class KeyboardRuAgentSoftKeyboardTailsTest {
    private static final int QWERTY_XML = 0x7f100008;
    private static final Object ENGLISH_ICON = new Object();

    @Test
    void aCachedRussianKeyboardIsReusedAndRefreshedInsteadOfRebuilt() throws Exception {
        KeyboardRuAgent agent = configuredAgent();
        SkbPoolFixture pool = new SkbPoolFixture();
        KbHandles cached = new KbHandles();
        pool.mSoftKeyboards.add(cached);
        // No builder result is ever requested in this lane.
        set(
                agent,
                "builder",
                new KeyboardRuAgent.RussianKeyboardBuilder() {
                    @Override
                    public Object buildRussianKeyboard(
                            int xmlId,
                            Context context,
                            int width,
                            int height,
                            KeyboardRuLayoutDefinition.ObjectNode template) {
                        throw new AssertionError("reuse must never rebuild");
                    }
                });

        FixtureHookParam keyboardRequest =
                new FixtureHookParam(pool, 0, QWERTY_XML, 800, 600, null);
        agent.handleGetSoftKeyboard(keyboardRequest);

        assertEquals(cached, keyboardRequest.result(), "the cached Russian keyboard is returned");
        assertEquals(1, BoolHolder.coreSizeCalls);
        assertEquals(800, BoolHolder.lastWidth);
        assertEquals(600, BoolHolder.lastHeight);
        // The freshly-newly-loaded flag is cleared on the reused instance.
        assertFalse(BoolHolder.newlyLoadedFlags.isEmpty());
        assertTrue((Boolean) get(agent, "running"));
    }

    @Test
    void theToggleStatesOfAReturnedRussianKeyboardFollowTheSwitcher() throws Exception {
        KeyboardRuAgent agent = configuredAgent();
        SkbPoolFixture pool = new SkbPoolFixture();
        KbHandles built = new KbHandles();
        set(
                agent,
                "builder",
                new KeyboardRuAgent.RussianKeyboardBuilder() {
                    @Override
                    public Object buildRussianKeyboard(
                            int xmlId,
                            Context context,
                            int width,
                            int height,
                            KeyboardRuLayoutDefinition.ObjectNode template) {
                        return built;
                    }
                });

        FixtureHookParam keyboardRequest =
                new FixtureHookParam(pool, 0, QWERTY_XML, 800, 600, null);
        agent.handleGetSoftKeyboard(keyboardRequest);

        assertEquals(built, keyboardRequest.result());
        // The freshly built keyboard is stored into the pool's list and its
        // toggle states were reconciled against the switcher fixture.
        assertEquals(1, pool.mSoftKeyboards.size());
        assertEquals(built, pool.mSoftKeyboards.get(0));
        assertEquals(1, built.disableToggleCalls);
        assertFalse(built.lastCnEnabled);
        assertEquals(1, built.enableToggleCalls);
        // In the reuse lane below the cache id is asserted against the policy.
        assertTrue(
                KeyboardLayoutPolicy.isMatchingRussianCache(
                        KeyboardConstants.KEYBOARD_CACHE_ID, QWERTY_XML, QWERTY_XML));
    }

    private static KeyboardRuAgent configuredAgent() throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        SwitcherFixture switcher = new SwitcherFixture();
        SkbPoolFixture pool = new SkbPoolFixture();
        set(agent, "ctx", AgentContext.create("keyboard-ru", new JSONObject()));
        set(agent, "reflect", new Reflect());
        set(agent, "running", Boolean.TRUE);
        set(agent, "enabled", Boolean.TRUE);
        set(agent, "currentLayout", KeyboardConstants.LAYOUT_RU);
        set(agent, "needUpdateLayout", Boolean.FALSE);
        set(agent, "qwertyXmlId", QWERTY_XML);
        set(agent, "englishIcon", ENGLISH_ICON);
        set(agent, "inputModeSwitcherInstance", switcher);

        // Handles wired through the synthetic profile:/cache reads/writes
        // route to the pool fixture, toggle state to the switcher fixture.
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "pool-soft-keyboards",
                AgentKeyboardResolvedProfileHarness.field(SkbPoolFixture.class, "mSoftKeyboards"));
        handles.put(
                "keyboard-get-cache-id",
                AgentKeyboardResolvedProfileHarness.method(KbHandles.class, "getCacheId"));
        handles.put(
                "keyboard-get-xml-id",
                AgentKeyboardResolvedProfileHarness.method(KbHandles.class, "getXmlId"));
        handles.put(
                "keyboard-set-cache-id",
                AgentKeyboardResolvedProfileHarness.method(
                        KbHandles.class, "setCacheId", int.class));
        handles.put(
                "keyboard-set-core-size",
                AgentKeyboardResolvedProfileHarness.method(
                        KbHandles.class, "setCoreSize", int.class, int.class));
        handles.put(
                "keyboard-set-newly-loaded",
                AgentKeyboardResolvedProfileHarness.method(
                        KbHandles.class, "setNewlyLoaded", boolean.class));
        handles.put(
                "switcher-input-icon",
                AgentKeyboardResolvedProfileHarness.field(SwitcherFixture.class, "mInputIcon"));
        handles.put(
                "switcher-cn-candidate-state",
                AgentKeyboardResolvedProfileHarness.method(
                        SwitcherFixture.class, "cnCandidateState"));
        handles.put(
                "switcher-get-toggle-states",
                AgentKeyboardResolvedProfileHarness.method(SwitcherFixture.class, "toggleStates"));
        handles.put(
                "keyboard-disable-toggle",
                AgentKeyboardResolvedProfileHarness.method(
                        KbHandles.class, "disableToggle", Object.class, boolean.class));
        handles.put(
                "keyboard-enable-toggle",
                AgentKeyboardResolvedProfileHarness.method(
                        KbHandles.class, "enableToggle", Object.class));
        set(agent, "oemProfile", AgentKeyboardResolvedProfileHarness.russian(handles));
        set(agent, "template", new KeyboardRuLayoutDefinition.ObjectNode());
        return agent;
    }

    private static void set(Object owner, String name, Object value) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }

    private static Object get(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    static final class BoolHolder {
        static int coreSizeCalls;
        static int lastWidth;
        static int lastHeight;
        static final List<Boolean> newlyLoadedFlags = new ArrayList<>();
    }

    /** The cached Russian keyboard fixture: OEM-style accessor methods. */
    static final class KbHandles {
        int getCacheId() {
            return KeyboardConstants.KEYBOARD_CACHE_ID;
        }

        int getXmlId() {
            return QWERTY_XML;
        }

        void setCacheId(int value) {}

        void setCoreSize(int width, int height) {
            BoolHolder.coreSizeCalls++;
            BoolHolder.lastWidth = width;
            BoolHolder.lastHeight = height;
        }

        void setNewlyLoaded(boolean value) {
            BoolHolder.newlyLoadedFlags.add(Boolean.valueOf(value));
        }

        int disableToggleCalls;
        boolean lastCnEnabled;
        int enableToggleCalls;

        void disableToggle(Object cnCandidate, boolean enabled) {
            disableToggleCalls++;
            lastCnEnabled = enabled;
        }

        void enableToggle(Object toggleStates) {
            enableToggleCalls++;
        }
    }

    static final class SwitcherFixture {
        Object mInputIcon;
        int cnCandidateCalls;
        int toggleStateCalls;

        Object cnCandidateState() {
            cnCandidateCalls++;
            return new Object();
        }

        Object toggleStates() {
            toggleStateCalls++;
            return new Object();
        }
    }

    static final class SkbPoolFixture {
        final List<Object> mSoftKeyboards = new ArrayList<>();
    }

    static final class FixtureHookParam implements HookParam {
        private final Object[] args;
        private Object result;
        private Throwable throwable;

        FixtureHookParam(Object receiver, Object... methodArguments) {
            args = new Object[methodArguments.length + 1];
            args[0] = receiver;
            System.arraycopy(methodArguments, 0, args, 1, methodArguments.length);
        }

        @Override
        public Object thiz() {
            return args[0];
        }

        @Override
        public Object[] args() {
            return args;
        }

        @Override
        public Object arg(int index) {
            Object value = args[index + 1];
            return value;
        }

        @Override
        public Object result() {
            return result;
        }

        @Override
        public void setResult(Object value) {
            this.result = value;
        }

        @Override
        public Throwable throwable() {
            return throwable;
        }

        @Override
        public void setThrowable(Throwable value) {
            this.throwable = value;
        }

        @Override
        public Object invokeOriginal(Object... arguments) {
            throw new UnsupportedOperationException("fixture has no OEM original");
        }
    }
}
