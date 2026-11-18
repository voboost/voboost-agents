package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Vector;

import android.content.Context;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.en.KeyboardEnAgent;
import ru.voboost.agents.keyboard.ru.KeyboardRuAgent;
import ru.voboost.reflect.Reflect;

class KeyboardHookCallbacksTest {
    @Test
    void englishLoadHookContainsNullKeyboardMissingToggleAndMissingStateFailures()
            throws Throwable {
        FakeOem oem = new FakeOem();
        RecordingHooks hooks = new RecordingHooks();
        KeyboardEnAgent agent = new KeyboardEnAgent();
        set(agent, "oemProfile", englishProfile());
        set(agent, "running", true);
        set(agent, "enabled", true);
        set(agent, "qwertyXmlId", 7);
        set(agent, "softKeyToggleClass", FakeToggle.class);
        Map<String, Object> icons = new HashMap<>();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_NAME, oem.englishIcon);
        set(agent, "icons", icons);
        openFence(agent);
        invokePrivate(agent, "installLoadKeyboardHook", AgentHookTestFixtures.hookEngine(hooks));

        oem.returnNullKeyboard = true;
        assertEquals(
                null,
                hooks.callback("loadKeyboard")
                        .invoke(
                                new Object[] {
                                    oem, Integer.valueOf(7), Integer.valueOf(1), Integer.valueOf(1)
                                }));
        oem.returnNullKeyboard = false;
        hooks.callback("loadKeyboard")
                .invoke(
                        new Object[] {
                            oem, Integer.valueOf(7), Integer.valueOf(1), Integer.valueOf(1)
                        });
        assertEquals(false, get(agent, "running"));

        set(agent, "running", true);
        set(agent, "enabled", true);
        openFence(agent);
        oem.keyRows.add(
                new FakeRow(
                        Collections.<Object>singletonList(
                                new FakeToggle(KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH, null))));
        hooks.callback("loadKeyboard")
                .invoke(
                        new Object[] {
                            oem, Integer.valueOf(7), Integer.valueOf(1), Integer.valueOf(1)
                        });
        assertEquals(false, get(agent, "running"));
        agent.stop();
    }

    @Test
    void englishHooksCoerceChineseBlockVoicePassOtherLayoutsAndUnhookInCleanup() throws Throwable {
        FakeOem oem = new FakeOem();
        RecordingHooks hooks = new RecordingHooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardEnAgent agent = new KeyboardEnAgent();
        set(agent, "oemProfile", englishProfile());
        set(agent, "running", true);
        set(agent, "enabled", true);
        set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        set(agent, "languageNeutralModes", new Object[] {Integer.valueOf(300)});
        set(agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        set(agent, "enModeFirst", Integer.valueOf(200));
        set(agent, "qwertyXmlId", 7);
        set(agent, "softKeyToggleClass", FakeToggle.class);
        Map<String, Object> icons = new HashMap<>();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_NAME, oem.englishIcon);
        set(agent, "icons", icons);
        FakeToggleState first = new FakeToggleState();
        FakeToggleState second = new FakeToggleState();
        first.next = second;
        second.next = first;
        FakeToggle toggle = new FakeToggle(KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH, first);
        oem.keyRows.add(new FakeRow(Collections.<Object>singletonList(toggle)));
        openFence(agent);

        invokePrivate(agent, "installSaveInputModeHook", hooker);
        invokePrivate(agent, "installVoiceInputHook", hooker);
        invokePrivate(agent, "installLoadKeyboardHook", hooker);

        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(100)});
        assertEquals(200, oem.savedMode);
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(200)});
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(300)});
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(400)});

        Object blocked =
                hooks.callback("switchModeForUserKey")
                        .invoke(
                                new Object[] {
                                    oem,
                                    Integer.valueOf(KeyboardConstants.KEY_CODE_VOICE_INPUT),
                                    Boolean.FALSE
                                });
        assertSame(oem.inputIcon, blocked);
        assertEquals(0, oem.switchCalls);
        assertEquals(
                Integer.valueOf(99),
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, Integer.valueOf(7), Boolean.FALSE}));
        assertEquals(1, oem.switchCalls);

        Object keyboard =
                hooks.callback("loadKeyboard")
                        .invoke(
                                new Object[] {
                                    oem, Integer.valueOf(8), Integer.valueOf(1), Integer.valueOf(1)
                                });
        assertSame(oem, keyboard);
        Object repainted =
                hooks.callback("loadKeyboard")
                        .invoke(
                                new Object[] {
                                    oem, Integer.valueOf(7), Integer.valueOf(1), Integer.valueOf(1)
                                });
        assertSame(oem, repainted);
        assertSame(oem.englishIcon, first.icon);
        assertSame(oem.englishIcon, second.icon);

        set(agent, "icons", Collections.emptyMap());
        hooks.callback("loadKeyboard")
                .invoke(
                        new Object[] {
                            oem, Integer.valueOf(7), Integer.valueOf(1), Integer.valueOf(1)
                        });
        assertEquals(false, get(agent, "running"));

        agent.stop();
        agent.stop();
        assertEquals(3, hooks.uninstalled);
    }

    @Test
    void russianHookProfileExecutesEveryBeforeAfterWrapperAndReleasesAllTenHandles()
            throws Throwable {
        FakeOem oem = new FakeOem();
        RecordingHooks hooks = new RecordingHooks();
        HookEngine hooker = AgentHookTestFixtures.hookEngine(hooks);
        KeyboardRuAgent agent = new KeyboardRuAgent();
        set(agent, "oemProfile", russianProfile());
        set(agent, "running", true);
        set(agent, "enabled", true);
        set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        set(agent, "languageNeutralModes", new Object[] {Integer.valueOf(300)});
        set(agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        set(agent, "enModeFirst", Integer.valueOf(200));
        set(agent, "qwertyXmlId", 7);
        set(agent, "inputModeSwitcherInstance", oem);
        set(agent, "reflect", new Reflect());
        set(agent, "qwertyToJcuken", Collections.singletonMap(Integer.valueOf(29), "й"));
        set(agent, "englishIcon", oem.englishIcon);
        set(agent, "russianIcon", oem.russianIcon);
        Map<String, Object> icons = new HashMap<>();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_NAME, oem.englishIcon);
        set(agent, "icons", icons);
        set(agent, "softKeyToggleClass", FakeOem.class);
        Class<?> builderType =
                Class.forName(
                        "ru.voboost.agents.keyboard.ru.KeyboardRuAgent$RussianKeyboardBuilder");
        Object builder =
                Proxy.newProxyInstance(
                        builderType.getClassLoader(),
                        new Class<?>[] {builderType},
                        new InvocationHandler() {
                            @Override
                            public Object invoke(Object proxy, Method method, Object[] arguments) {
                                return oem;
                            }
                        });
        set(agent, "builder", builder);
        openFence(agent);

        String[] installers = {
            "installGetSoftKeyboardHook",
            "installSwitchModeForUserKeyHook",
            "installSaveInputModeHook",
            "installResponseSoftKeyEventHook",
            "installUpdateInputModeHook",
            "installProcessKeyHook",
            "installSwitchQwertyModeHook",
            "installEnableToggleStatesHook",
            "installLoadKeyboardHook",
            "installGetKeyLabelHook"
        };
        for (String installer : installers) invokePrivate(agent, installer, hooker);
        assertEquals(10, hooks.callbacks.size());

        set(agent, "running", false);
        hooks.callback("getSoftKeyboard")
                .invoke(
                        new Object[] {
                            oem,
                            Integer.valueOf(1),
                            Integer.valueOf(8),
                            Integer.valueOf(1),
                            Integer.valueOf(1),
                            null
                        });
        set(agent, "running", true);
        assertEquals(
                99,
                hooks.callback("switchModeForUserKey")
                        .invoke(new Object[] {oem, Integer.valueOf(99), Boolean.FALSE}));
        hooks.callback("saveInputMode").invoke(new Object[] {oem, Integer.valueOf(100)});
        assertEquals(200, oem.savedMode);

        assertSame(
                oem.russianIcon,
                hooks.callback("switchModeForUserKey")
                        .invoke(
                                new Object[] {
                                    oem,
                                    Integer.valueOf(KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH),
                                    Boolean.FALSE
                                }));
        assertEquals(KeyboardConstants.LAYOUT_RU, get(agent, "currentLayout"));
        assertSame(
                oem,
                hooks.callback("getSoftKeyboard")
                        .invoke(
                                new Object[] {
                                    oem,
                                    Integer.valueOf(1),
                                    Integer.valueOf(7),
                                    Integer.valueOf(100),
                                    Integer.valueOf(40),
                                    null
                                }));
        assertEquals(KeyboardConstants.KEYBOARD_CACHE_ID, oem.cacheId);
        assertEquals(Collections.singletonList(oem), oem.softKeyboards);
        assertSame(
                oem,
                hooks.callback("getSoftKeyboard")
                        .invoke(
                                new Object[] {
                                    oem,
                                    Integer.valueOf(1),
                                    Integer.valueOf(7),
                                    Integer.valueOf(120),
                                    Integer.valueOf(50),
                                    null
                                }));

        hooks.callback("responseSoftKeyEvent").invoke(new Object[] {oem, new Object()});
        assertEquals(1, oem.updateInputModeCalls);
        hooks.callback("updateInputMode").invoke(new Object[] {oem});
        assertEquals(1, oem.updateLayoutCalls);
        FakeLetter responseKey = new FakeLetter(10001);
        hooks.callback("responseSoftKeyEvent").invoke(new Object[] {oem, responseKey});
        assertEquals(1, oem.resetIdleCalls);
        assertEquals(3, oem.updateInputModeCalls);
        FakeInputConnection input = new FakeInputConnection();
        assertEquals(
                Boolean.TRUE,
                hooks.callback("processKey")
                        .invoke(
                                new Object[] {
                                    oem, input, new FakeKeyEvent(29), Boolean.FALSE, Boolean.TRUE
                                }));
        assertEquals("й", input.committed);
        assertEquals(29, oem.lastKeyCode);
        FakeLetter letter = new FakeLetter(29);
        oem.keyRows.add(new FakeRow(Collections.<Object>singletonList(letter)));
        hooks.callback("switchQwertyMode")
                .invoke(new Object[] {oem, Integer.valueOf(1), Boolean.TRUE});
        assertTrue(letter.upper);
        hooks.callback("enableToggleStates").invoke(new Object[] {oem, new Object()});
        assertSame(
                oem,
                hooks.callback("loadKeyboard")
                        .invoke(
                                new Object[] {
                                    oem, Integer.valueOf(8), Integer.valueOf(1), Integer.valueOf(1)
                                }));
        oem.keyCode = KeyboardConstants.KEY_CODE_ENTER;
        oem.toggleLabel = "Ввод";
        assertEquals("Ввод", hooks.callback("getKeyLabel").invoke(new Object[] {oem}));
        assertSame(
                oem.inputIcon,
                hooks.callback("switchModeForUserKey")
                        .invoke(
                                new Object[] {
                                    oem,
                                    Integer.valueOf(KeyboardConstants.KEY_CODE_VOICE_INPUT),
                                    Boolean.FALSE
                                }));
        assertEquals(1, FakeToast.showCalls);

        set(agent, "oemProfile", russianProfileWithoutEnterLabel());
        hooks.callback("getKeyLabel").invoke(new Object[] {oem});
        assertEquals(false, get(agent, "running"));

        agent.stop();
        agent.stop();
        assertEquals(10, hooks.uninstalled);
    }

    private static KeyboardOemContract.EnglishProfile englishProfile() throws Exception {
        Map<String, Object> values = commonMethods();
        values.put("switcher-input-icon", field(FakeOem.class, "inputIcon"));
        values.put("keyboard-key-rows", field(FakeOem.class, "keyRows"));
        values.put("key-row-soft-keys", field(FakeRow.class, "softKeys"));
        values.put("toggle-state", field(FakeToggle.class, "state"));
        values.put("toggle-state-key-icon", field(FakeToggleState.class, "icon"));
        values.put("toggle-state-next", field(FakeToggleState.class, "next"));
        values.put("soft-key-get-key-code", FakeToggle.class.getMethod("getKeyCode"));
        return KeyboardOemContract.english(AgentHookTestFixtures.bindings(values));
    }

    private static KeyboardOemContract.RussianProfile russianProfile() throws Exception {
        return KeyboardOemContract.russian(AgentHookTestFixtures.bindings(russianValues()));
    }

    private static KeyboardOemContract.RussianProfile russianProfileWithoutEnterLabel()
            throws Exception {
        Map<String, Object> values = russianValues();
        values.remove("toggle-state-key-label");
        return KeyboardOemContract.russian(AgentHookTestFixtures.bindings(values));
    }

    private static Map<String, Object> russianValues() throws Exception {
        Map<String, Object> values = commonMethods();
        values.put(
                "pool-get-keyboard",
                method(
                        "getSoftKeyboard",
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        Context.class));
        values.put("ime-response-soft-key", method("responseSoftKeyEvent", Object.class));
        values.put("container-update-input-mode", method("updateInputMode"));
        values.put(
                "processor-process-key",
                method("processKey", Object.class, Object.class, boolean.class, boolean.class));
        values.put("keyboard-switch-qwerty", method("switchQwertyMode", int.class, boolean.class));
        values.put("keyboard-enable-toggle", method("enableToggleStates", Object.class));
        values.put("toggle-get-label", method("getKeyLabel"));
        values.put("switcher-input-mode", field(FakeOem.class, "inputMode"));
        values.put("switcher-input-icon", field(FakeOem.class, "inputIcon"));
        values.put("pool-soft-keyboards", field(FakeOem.class, "softKeyboards"));
        values.put("ime-skb-container", field(FakeOem.class, "skbContainer"));
        values.put("ime-input-mode-switcher", field(FakeOem.class, "inputModeSwitcher"));
        values.put("switcher-ime-service", field(FakeOem.class, "imeService"));
        values.put("keyboard-key-rows", field(FakeOem.class, "keyRows"));
        values.put("keyboard-is-qwerty-upper", field(FakeOem.class, "qwertyUpper"));
        values.put("soft-key-key-code", field(FakeOem.class, "keyCode"));
        values.put("toggle-state-key-label", field(FakeOem.class, "toggleLabel"));
        values.put("processor-last-key-code", field(FakeOem.class, "lastKeyCode"));
        values.put("key-row-soft-keys", field(FakeRow.class, "softKeys"));
        values.put("soft-key-get-key-code", FakeLetter.class.getMethod("getKeyCode"));
        values.put("soft-key-change-case", FakeLetter.class.getMethod("changeCase", boolean.class));
        values.put("keyboard-set-cache-id", method("setCacheId", int.class));
        values.put("keyboard-get-cache-id", method("getCacheId"));
        values.put("keyboard-get-xml-id", method("getSkbXmlId"));
        values.put("keyboard-set-core-size", method("setSkbCoreSize", int.class, int.class));
        values.put("keyboard-set-newly-loaded", method("setNewlyLoadedFlag", boolean.class));
        values.put("switcher-cn-candidate-state", method("getTooggleStateForCnCand"));
        values.put("switcher-get-toggle-states", method("getToggleStates"));
        values.put("container-update-layout", method("updateSkbLayout"));
        values.put("toggle-get-state", method("getToggleState"));
        values.put("switcher-is-qwerty-first", method("isQwertyFirstMode"));
        values.put("ime-reset-idle", method("resetToIdleState", boolean.class));
        values.put(
                "toast-make-text",
                FakeToast.class.getMethod("makeText", Object.class, CharSequence.class, int.class));
        values.put("dialog-show", FakeToast.class.getMethod("show"));
        return values;
    }

    private static Map<String, Object> commonMethods() throws Exception {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("save-input-mode", method("saveInputMode", int.class));
        values.put(
                "switch-mode-for-user-key",
                method("switchModeForUserKey", int.class, boolean.class));
        values.put("load-keyboard", method("loadKeyboard", int.class, int.class, int.class));
        return values;
    }

    private static Method method(String name, Class<?>... arguments) throws Exception {
        return FakeOem.class.getDeclaredMethod(name, arguments);
    }

    private static void openFence(Object agent) throws Exception {
        Field field = field(agent.getClass(), "callbackFence");
        Object fence = field.get(agent);
        Method open = fence.getClass().getMethod("open");
        open.invoke(fence);
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = field(target.getClass(), name);
        field.set(target, value);
    }

    private static Object get(Object target, String name) throws Exception {
        return field(target.getClass(), name).get(target);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void invokePrivate(Object target, String name, HookEngine hooker)
            throws Throwable {
        Method method = target.getClass().getDeclaredMethod(name, HookEngine.class);
        method.setAccessible(true);
        try {
            method.invoke(target, hooker);
        } catch (InvocationTargetException failure) {
            throw failure.getCause() == null ? failure : failure.getCause();
        }
    }

    private static final class RecordingHooks implements AgentHookTestFixtures.Recorder {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();
        int uninstalled;

        @Override
        public void installed(Method target, HookCallback callback) {
            assertNotNull(callback);
            callbacks.put(target.getName(), callback);
        }

        @Override
        public void uninstalled(Member target) {
            uninstalled++;
        }

        HookCallback callback(String name) {
            HookCallback callback = callbacks.get(name);
            assertNotNull(callback, name);
            return callback;
        }
    }

    public static final class FakeOem {
        Object inputIcon = new Object();
        final Object englishIcon = new Object();
        final Object russianIcon = new Object();
        int inputMode = 200;
        final Vector<Object> softKeyboards = new Vector<>();
        final Object skbContainer = this;
        final Object inputModeSwitcher = this;
        final Object imeService = this;
        final java.util.List<Object> keyRows = new java.util.ArrayList<>();
        boolean qwertyUpper;
        int keyCode;
        String toggleLabel = "stock";
        int cacheId;
        int xmlId = 7;
        int updateInputModeCalls;
        int updateLayoutCalls;
        int lastKeyCode;
        int resetIdleCalls;
        boolean returnNullKeyboard;
        int savedMode;
        int switchCalls;

        public void saveInputMode(int mode) {
            savedMode = mode;
        }

        public int switchModeForUserKey(int code, boolean user) {
            switchCalls++;
            return 99;
        }

        public Object loadKeyboard(int xml, int width, int height) {
            return returnNullKeyboard ? null : this;
        }

        public Object getSoftKeyboard(int cache, int xml, int width, int height, Context context) {
            return this;
        }

        public void responseSoftKeyEvent(Object key) {}

        public void updateInputMode() {
            updateInputModeCalls++;
        }

        public boolean processKey(Object connection, Object event, boolean shift, boolean commit) {
            return false;
        }

        public void switchQwertyMode(int mode, boolean upper) {}

        public void enableToggleStates(Object states) {}

        public String getKeyLabel() {
            return "stock";
        }

        public void setCacheId(int value) {
            cacheId = value;
        }

        public int getCacheId() {
            return cacheId;
        }

        public int getSkbXmlId() {
            return xmlId;
        }

        public void setSkbCoreSize(int width, int height) {}

        public void setNewlyLoadedFlag(boolean value) {}

        public Object getTooggleStateForCnCand() {
            return null;
        }

        public Object getToggleStates() {
            return null;
        }

        public void updateSkbLayout() {
            updateLayoutCalls++;
        }

        public Object getToggleState() {
            return this;
        }

        public boolean isQwertyFirstMode() {
            return true;
        }

        public void resetToIdleState(boolean value) {
            resetIdleCalls++;
        }
    }

    public static final class FakeRow {
        final java.util.List<Object> softKeys;

        FakeRow(java.util.List<Object> softKeys) {
            this.softKeys = softKeys;
        }
    }

    public static final class FakeToggle {
        final int code;
        final FakeToggleState state;

        FakeToggle(int code, FakeToggleState state) {
            this.code = code;
            this.state = state;
        }

        public int getKeyCode() {
            return code;
        }
    }

    public static final class FakeToggleState {
        Object icon;
        FakeToggleState next;
    }

    public static final class FakeLetter {
        final int code;
        boolean upper;

        FakeLetter(int code) {
            this.code = code;
        }

        public int getKeyCode() {
            return code;
        }

        public void changeCase(boolean upper) {
            this.upper = upper;
        }
    }

    public static final class FakeKeyEvent {
        final int code;

        FakeKeyEvent(int code) {
            this.code = code;
        }

        public int getKeyCode() {
            return code;
        }
    }

    public static final class FakeInputConnection {
        String committed;

        public CharSequence getTextBeforeCursor(int count, int flags) {
            return "";
        }

        public boolean commitText(CharSequence text, int advance) {
            committed = text.toString();
            return true;
        }
    }

    public static final class FakeToast {
        static int showCalls;

        public static FakeToast makeText(Object context, CharSequence text, int duration) {
            showCalls = 0;
            return new FakeToast();
        }

        public void show() {
            showCalls++;
        }
    }
}
