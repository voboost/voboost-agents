package ru.voboost.agents.keyboard.en;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardOemContract;

/** Shared synthetic-OEM fixtures for the keyboard-en alternate-branch matrix tests. */
final class KeyboardEnMatrixFixtures {
    private KeyboardEnMatrixFixtures() {}

    /** English-profile OEM double with the fields/methods the EN hooks resolve. */
    static final class Oem {
        Object inputIcon = new Object();
        final Object englishIcon = new Object();
        int inputMode = 200;
        List<Object> keyRows = new ArrayList<>();
        Object keyCode;
        boolean returnNullKeyboard;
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

        public int getInputModeProbe() {
            return inputMode;
        }
    }

    /** Theme manager double answering the resolved current theme title. */
    static final class ThemeManagerFixture {
        static final ThemeManagerFixture INSTANCE = new ThemeManagerFixture("white");

        final String title;

        ThemeManagerFixture(String title) {
            this.title = title;
        }

        public static ThemeManagerFixture getInstance(android.content.Context context) {
            return INSTANCE;
        }

        public String getCurrentThemeTitle() {
            return title;
        }
    }

    /** Switcher double whose mode flips to english on the coercion path. */
    static final class Coercing {
        int mode = 100;

        public int getInputModeProbe() {
            return mode;
        }

        public int switchModeForUserKey(int code, boolean user) {
            mode = 200;
            return 99;
        }
    }

    /** Switcher double whose mode refuses to become english on the coercion path. */
    static final class Stubborn {
        int mode = 100;

        public int getInputModeProbe() {
            return mode;
        }

        public int switchModeForUserKey(int code, boolean user) {
            mode = 300;
            return 99;
        }
    }

    /**
     * Soft key / toggle state fixture: a single method binding serves every key shape, and the
     * class carries the toggle-state fields (state/icon/next) used by the repaint walk.
     */
    static class Soft {
        Soft state;
        Object icon;
        Soft next;

        public Integer getKeyCode() {
            return Integer.valueOf(-2);
        }
    }

    /** A soft key with a foreign (never language-switch) keyCode. */
    static final class ForeignKey extends Soft {
        @Override
        public Integer getKeyCode() {
            return Integer.valueOf(9999);
        }
    }

    static final class Row {
        final List<Object> softKeys;

        Row(List<Object> softKeys) {
            this.softKeys = softKeys;
        }
    }

    static final class Hooks implements AgentHookTestFixtures.Recorder {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();

        @Override
        public void installed(Method target, HookCallback callback) {
            callbacks.put(target.getName(), callback);
        }

        @Override
        public void uninstalled(Member target) {}

        HookCallback callback(String name) {
            HookCallback callback = callbacks.get(name);
            assertNotNull(callback, name);
            return callback;
        }
    }

    static KeyboardOemContract.EnglishProfile profile() throws Exception {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("save-input-mode", method(Oem.class, "saveInputMode", int.class));
        values.put(
                "switch-mode-for-user-key",
                method(Oem.class, "switchModeForUserKey", int.class, boolean.class));
        values.put(
                "load-keyboard",
                method(Oem.class, "loadKeyboard", int.class, int.class, int.class));
        values.put("switcher-input-icon", field(Oem.class, "inputIcon"));
        values.put("keyboard-key-rows", field(Oem.class, "keyRows"));
        values.put("soft-key-key-code", field(Oem.class, "keyCode"));
        values.put("key-row-soft-keys", field(Row.class, "softKeys"));
        values.put("soft-key-get-key-code", method(Soft.class, "getKeyCode"));
        values.put("toggle-state", field(Soft.class, "state"));
        values.put("toggle-state-key-icon", field(Soft.class, "icon"));
        values.put("toggle-state-next", field(Soft.class, "next"));
        return KeyboardOemContract.english(AgentHookTestFixtures.bindings(values));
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

    static KeyboardOemContract.EnglishProfile english(Map<String, Object> values) {
        return KeyboardOemContract.english(AgentHookTestFixtures.bindings(values));
    }

    static void openFence(Object agent) throws Exception {
        Field fenceField = field(agent.getClass(), "callbackFence");
        Object fence = fenceField.get(agent);
        Method open = fence.getClass().getMethod("open");
        open.invoke(fence);
    }

    /** Invoke a package-private no-arg method reflectively, unwrapping the proxy cause. */
    static void invokePrivate(Object target, String name) throws Throwable {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        try {
            method.invoke(target);
        } catch (InvocationTargetException failure) {
            throw failure.getCause() == null ? failure : failure.getCause();
        }
    }

    /** Invoke a private installXxxHook(HookEngine) method reflectively. */
    static void invokePrivateHooker(Object target, String name, HookEngine hooker)
            throws Throwable {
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
        for (Object key : keys) row.add(key);
        List<Object> rows = new ArrayList<>();
        rows.add(new Row(row));
        return rows;
    }
}
