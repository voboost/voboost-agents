package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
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
import ru.voboost.reflect.Reflect;

class KeyboardRuBuildFailureFallbackTest {
    private static final int QWERTY_XML = 0x7f100008;
    private static final Object ENGLISH_ICON = new Object();

    @Test
    void russianBuildFailureReturnsStockQwertyWithEnglishInputSemantics() throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        InputModeSwitcherFixture switcher = new InputModeSwitcherFixture();
        SkbPoolFixture pool = new SkbPoolFixture();
        set(agent, "ctx", AgentContext.create("keyboard-ru", new JSONObject()));
        set(agent, "reflect", new Reflect());
        set(agent, "running", Boolean.TRUE);
        set(agent, "enabled", Boolean.TRUE);
        set(agent, "currentLayout", KeyboardConstants.LAYOUT_RU);
        set(agent, "needUpdateLayout", Boolean.TRUE);
        set(agent, "qwertyXmlId", QWERTY_XML);
        set(agent, "englishIcon", ENGLISH_ICON);
        set(agent, "inputModeSwitcherInstance", switcher);
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "pool-soft-keyboards",
                AgentKeyboardResolvedProfileHarness.field(SkbPoolFixture.class, "mSoftKeyboards"));
        handles.put(
                "switcher-input-icon",
                AgentKeyboardResolvedProfileHarness.field(
                        InputModeSwitcherFixture.class, "mInputIcon"));
        set(agent, "oemProfile", AgentKeyboardResolvedProfileHarness.russian(handles));
        set(agent, "template", new KeyboardRuLayoutDefinition.ObjectNode());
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
                        return null;
                    }
                });

        FixtureHookParam keyboardRequest =
                new FixtureHookParam(pool, QWERTY_XML, QWERTY_XML, 1920, 580, null);
        agent.handleGetSoftKeyboard(keyboardRequest);

        assertNull(
                keyboardRequest.result(),
                "no injected result means the exact OEM SkbPool method owns stock QWERTY");
        assertEquals(KeyboardConstants.LAYOUT_EN, get(agent, "currentLayout"));
        assertFalse((Boolean) get(agent, "needUpdateLayout"));
        assertFalse((Boolean) get(agent, "running"));
        assertEquals(ENGLISH_ICON, switcher.mInputIcon);

        FixtureHookParam keyRequest =
                new FixtureHookParam(
                        new EnglishProcessorFixture(),
                        new InputConnectionFixture(),
                        new KeyEventFixture(),
                        Boolean.FALSE,
                        Boolean.TRUE);
        agent.handleProcessKey(keyRequest);

        assertNull(
                keyRequest.result(),
                "stock QWERTY must also retain stock EnglishInputProcessor ownership");
    }

    @Test
    void terminalCallbackFailureClosesTheFenceAndLeavesTheOemStockOwnership() throws Throwable {
        // Remediation 2026-10-04: a throwing Russian build must not leave an
        // externally ready agent — the fenced dispatch publishes the terminal
        // callback failure (running=false, closed fence) and the exact OEM
        // SkbPool method keeps stock QWERTY ownership, so the visible
        // keyboard and the input mapping stay consistent stock English.
        KeyboardRuAgent agent = new KeyboardRuAgent();
        InputModeSwitcherFixture switcher = new InputModeSwitcherFixture();
        SkbPoolFixture pool = new SkbPoolFixture();
        set(agent, "ctx", AgentContext.create("keyboard-ru", new JSONObject()));
        set(agent, "reflect", new Reflect());
        set(agent, "running", Boolean.TRUE);
        set(agent, "enabled", Boolean.TRUE);
        set(agent, "currentLayout", KeyboardConstants.LAYOUT_RU);
        set(agent, "needUpdateLayout", Boolean.TRUE);
        set(agent, "qwertyXmlId", QWERTY_XML);
        set(agent, "inputModeSwitcherInstance", switcher);
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "pool-soft-keyboards",
                AgentKeyboardResolvedProfileHarness.field(SkbPoolFixture.class, "mSoftKeyboards"));
        handles.put(
                "switcher-input-icon",
                AgentKeyboardResolvedProfileHarness.field(
                        InputModeSwitcherFixture.class, "mInputIcon"));
        handles.put(
                "pool-get-keyboard",
                AgentKeyboardResolvedProfileHarness.method(
                        SkbPoolFixture.class,
                        "getSoftKeyboard",
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        Context.class));
        set(agent, "oemProfile", AgentKeyboardResolvedProfileHarness.russian(handles));
        set(agent, "template", new KeyboardRuLayoutDefinition.ObjectNode());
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
                        throw new IllegalStateException("keyboard-ru-builder-broken");
                    }
                });
        KeyboardRuMatrixFixtures.openFence(agent);

        KeyboardRuMatrixFixtures.Hooks hooks = new KeyboardRuMatrixFixtures.Hooks();
        ru.voboost.agents.HookEngine engine =
                ru.voboost.agents.AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuMatrixFixtures.invokePrivate(agent, "installGetSoftKeyboardHook", engine);
        ru.voboost.agents.HookCallback callback = hooks.callback("getSoftKeyboard");
        callback.setBackup(
                AgentKeyboardResolvedProfileHarness.method(
                        SkbPoolFixture.class,
                        "getSoftKeyboard",
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        Context.class));

        Object returned =
                callback.invoke(
                        new Object[] {
                            pool,
                            Integer.valueOf(7),
                            Integer.valueOf(QWERTY_XML),
                            Integer.valueOf(1920),
                            Integer.valueOf(580),
                            null
                        });

        assertSame(pool, returned, "the OEM stock method keeps the visible keyboard ownership");
        assertFalse(
                (Boolean) get(agent, "running"), "the terminal callback must disable the agent");
        assertFalse((Boolean) get(agent, "enabled"));
        java.lang.reflect.Field fenceField =
                KeyboardRuAgent.class.getDeclaredField("callbackFence");
        fenceField.setAccessible(true);
        Object fence = fenceField.get(agent);
        java.lang.reflect.Field accepting = fence.getClass().getDeclaredField("accepting");
        accepting.setAccessible(true);
        assertFalse(
                (Boolean) accepting.get(fence),
                "the callback fence must be closed after the terminal failure");

        // A further resolve through the same production callback is a
        // skipped-stopped pass-through: the OEM stock method runs again and
        // no Russian object ever reaches the pool cache.
        Object again =
                callback.invoke(
                        new Object[] {
                            pool,
                            Integer.valueOf(7),
                            Integer.valueOf(QWERTY_XML),
                            Integer.valueOf(1920),
                            Integer.valueOf(580),
                            null
                        });
        assertSame(pool, again);
        assertTrue(pool.mSoftKeyboards.isEmpty(), "no Russian object may reach the pool cache");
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

    public static final class XmlFixture {
        public static int skb_qwerty = QWERTY_XML;
    }

    public static final class DrawableFixture {
        public static Object ime_en = ENGLISH_ICON;
    }

    static final class InputModeSwitcherFixture {
        Object mInputIcon;
    }

    static final class SkbPoolFixture {
        final List<Object> mSoftKeyboards = new ArrayList<>();

        public Object getSoftKeyboard(int cache, int xml, int width, int height, Context context) {
            return this;
        }
    }

    static final class EnglishProcessorFixture {
        int mLastKeyCode;
    }

    static final class InputConnectionFixture {}

    static final class KeyEventFixture {
        public int getKeyCode() {
            return 45;
        }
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
        public Object invokeOriginal(Object... arguments) {
            throw new AssertionError("the unit seam does not invoke the OEM original directly");
        }
    }
}
