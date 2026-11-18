package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import android.content.Context;

import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardOemContract;

/** Shared synthetic-OEM fixtures for the keyboard-ru alternate-branch matrix tests. */
final class KeyboardRuMatrixFixtures {
    private KeyboardRuMatrixFixtures() {}

    static final class Oem {
        Object inputIcon = new Object();
        final Object englishIcon = new Object();
        final Object russianIcon = new Object();
        int inputMode = 200;
        List<Object> softKeyboards = new ArrayList<>();
        final Object skbContainer = this;
        final Object inputModeSwitcher = this;
        final Object imeService = this;
        List<Object> keyRows = new ArrayList<>();
        boolean qwertyUpper;
        boolean qwertyFirst = true;
        Object keyCode;
        Object toggleLabel = "stock";
        int cacheId;
        int xmlId = 7;
        int updateInputModeCalls;
        int updateLayoutCalls;
        int lastKeyCode;
        int resetIdleCalls;
        boolean returnNullKeyboard;
        boolean returnNullToggleState;
        int savedMode;

        public void saveInputMode(int mode) {
            savedMode = mode;
        }

        public int switchModeForUserKey(int code, boolean user) {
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
            return returnNullToggleState ? null : this;
        }

        public boolean isQwertyFirstMode() {
            return qwertyFirst;
        }

        public void resetToIdleState(boolean value) {
            resetIdleCalls++;
        }

        public int getInputModeProbe() {
            return inputMode;
        }
    }

    /**
     * Base soft-key/toggle-state fixture: every soft key seen by the profiles is a Soft, so a
     * single {@code soft-key-get-key-code} method binding serves all of them, and the same class
     * carries the toggle-state fields (state/icon/next) used by the icon repaint walk.
     */
    static class Soft {
        Soft state;
        Object icon;
        Soft next;

        public Integer getKeyCode() {
            return Integer.valueOf(-2);
        }
    }

    /** A soft key returning a null keyCode. */
    static final class NullKey extends Soft {
        @Override
        public Integer getKeyCode() {
            return null;
        }
    }

    /** A soft key with a foreign (never letter) keyCode. */
    static final class ForeignKey extends Soft {
        @Override
        public Integer getKeyCode() {
            return Integer.valueOf(9999);
        }
    }

    /** A letter key tracking case changes. */
    static final class Letter extends Soft {
        final int code;
        boolean upper;

        Letter(int code) {
            this.code = code;
        }

        @Override
        public Integer getKeyCode() {
            return Integer.valueOf(code);
        }

        public void changeCase(boolean upper) {
            this.upper = upper;
        }
    }

    static final class Row {
        final List<Object> softKeys;

        Row(List<Object> softKeys) {
            this.softKeys = softKeys;
        }
    }

    static final class KeyEvt {
        final int code;

        KeyEvt(int code) {
            this.code = code;
        }

        public int getKeyCode() {
            return code;
        }
    }

    static final class Conn {
        String committed;

        public CharSequence getTextBeforeCursor(int count, int flags) {
            return "";
        }

        public boolean commitText(CharSequence text, int advance) {
            committed = text.toString();
            return true;
        }
    }

    static final class Msg {
        static int showCalls;
        static boolean returnNull;
        static boolean throwOnMake;

        public static Msg makeText(Object context, CharSequence text, int duration) {
            if (throwOnMake) throw new IllegalStateException("toast-unavailable");
            return returnNull ? null : new Msg();
        }

        public void show() {
            showCalls++;
        }
    }

    static final class Pool {
        static final Pool INSTANCE = new Pool();
        static int resets;

        static Pool getInstance() {
            return INSTANCE;
        }

        public void resetCachedSkb() {
            resets++;
        }
    }

    /** Records installed hook callbacks keyed by the target method name. */
    static final class Hooks implements AgentHookTestFixtures.Recorder {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();
        int uninstalled;

        @Override
        public void installed(Method target, HookCallback callback) {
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

    /** A builder handle returning a fixed keyboard (or null), counting invocations. */
    static Object builder(final Object keyboard, final AtomicInteger calls) {
        return Proxy.newProxyInstance(
                KeyboardRuMatrixFixtures.class.getClassLoader(),
                new Class<?>[] {
                    ru.voboost.agents.keyboard.ru.KeyboardRuAgent.RussianKeyboardBuilder.class
                },
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] arguments) {
                        calls.incrementAndGet();
                        return keyboard;
                    }
                });
    }

    static KeyboardOemContract.RussianProfile profile() throws Exception {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("save-input-mode", method(Oem.class, "saveInputMode", int.class));
        values.put(
                "switch-mode-for-user-key",
                method(Oem.class, "switchModeForUserKey", int.class, boolean.class));
        values.put(
                "load-keyboard",
                method(Oem.class, "loadKeyboard", int.class, int.class, int.class));
        values.put(
                "pool-get-keyboard",
                method(
                        Oem.class,
                        "getSoftKeyboard",
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        Context.class));
        values.put(
                "ime-response-soft-key", method(Oem.class, "responseSoftKeyEvent", Object.class));
        values.put("container-update-input-mode", method(Oem.class, "updateInputMode"));
        values.put(
                "processor-process-key",
                method(
                        Oem.class,
                        "processKey",
                        Object.class,
                        Object.class,
                        boolean.class,
                        boolean.class));
        values.put(
                "keyboard-switch-qwerty",
                method(Oem.class, "switchQwertyMode", int.class, boolean.class));
        values.put("keyboard-enable-toggle", method(Oem.class, "enableToggleStates", Object.class));
        values.put("toggle-get-label", method(Oem.class, "getKeyLabel"));
        values.put("switcher-input-mode", field(Oem.class, "inputMode"));
        values.put("switcher-input-icon", field(Oem.class, "inputIcon"));
        values.put("pool-soft-keyboards", field(Oem.class, "softKeyboards"));
        values.put("ime-skb-container", field(Oem.class, "skbContainer"));
        values.put("ime-input-mode-switcher", field(Oem.class, "inputModeSwitcher"));
        values.put("switcher-ime-service", field(Oem.class, "imeService"));
        values.put("keyboard-key-rows", field(Oem.class, "keyRows"));
        values.put("keyboard-is-qwerty-upper", field(Oem.class, "qwertyUpper"));
        values.put("soft-key-key-code", field(Oem.class, "keyCode"));
        values.put("toggle-state-key-label", field(Oem.class, "toggleLabel"));
        values.put("processor-last-key-code", field(Oem.class, "lastKeyCode"));
        values.put("key-row-soft-keys", field(Row.class, "softKeys"));
        values.put("soft-key-get-key-code", method(Soft.class, "getKeyCode"));
        values.put("soft-key-change-case", method(Letter.class, "changeCase", boolean.class));
        values.put("toggle-state", field(Soft.class, "state"));
        values.put("toggle-state-key-icon", field(Soft.class, "icon"));
        values.put("toggle-state-next", field(Soft.class, "next"));
        values.put("keyboard-set-cache-id", method(Oem.class, "setCacheId", int.class));
        values.put("keyboard-get-cache-id", method(Oem.class, "getCacheId"));
        values.put("keyboard-get-xml-id", method(Oem.class, "getSkbXmlId"));
        values.put(
                "keyboard-set-core-size",
                method(Oem.class, "setSkbCoreSize", int.class, int.class));
        values.put(
                "keyboard-set-newly-loaded",
                method(Oem.class, "setNewlyLoadedFlag", boolean.class));
        values.put("switcher-cn-candidate-state", method(Oem.class, "getTooggleStateForCnCand"));
        values.put("switcher-get-toggle-states", method(Oem.class, "getToggleStates"));
        values.put("container-update-layout", method(Oem.class, "updateSkbLayout"));
        values.put("toggle-get-state", method(Oem.class, "getToggleState"));
        values.put("switcher-is-qwerty-first", method(Oem.class, "isQwertyFirstMode"));
        values.put("ime-reset-idle", method(Oem.class, "resetToIdleState", boolean.class));
        values.put(
                "toast-make-text",
                method(Msg.class, "makeText", Object.class, CharSequence.class, int.class));
        values.put("dialog-show", method(Msg.class, "show"));
        return KeyboardOemContract.russian(AgentHookTestFixtures.bindings(values));
    }

    static Method method(Class<?> owner, String name, Class<?>... parameters) throws Exception {
        Method method = owner.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    static void set(Object target, String name, Object value) throws Exception {
        field(target.getClass(), name).set(target, value);
    }

    static Object get(Object target, String name) throws Exception {
        return field(target.getClass(), name).get(target);
    }

    static void openFence(Object agent) throws Exception {
        Field fenceField = field(agent.getClass(), "callbackFence");
        Object fence = fenceField.get(agent);
        Method open = fence.getClass().getMethod("open");
        open.invoke(fence);
    }

    static void invokePrivate(Object target, String name, HookEngine hooker) throws Throwable {
        Method method = target.getClass().getDeclaredMethod(name, HookEngine.class);
        method.setAccessible(true);
        try {
            method.invoke(target, hooker);
        } catch (InvocationTargetException failure) {
            throw failure.getCause() == null ? failure : failure.getCause();
        }
    }

    static List<Object> rows(Object... keys) {
        List<Object> row = new ArrayList<>();
        Collections.addAll(row, keys);
        List<Object> rows = new ArrayList<>();
        rows.add(new Row(row));
        return rows;
    }
}
