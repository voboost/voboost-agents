package ru.voboost.agents.keyboard;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import ru.voboost.agents.AgentContractResolvedBindings;

/** Immutable typed projection of handles resolved by the declarative selector. */
public final class KeyboardOemContract {
    public static class EnglishProfile {
        protected final AgentContractResolvedBindings bindings;
        public final Method saveInputMode, switchModeForUserKey, loadKeyboard;

        protected EnglishProfile(AgentContractResolvedBindings b) {
            bindings = b;
            saveInputMode = b.method("save-input-mode");
            switchModeForUserKey = b.method("switch-mode-for-user-key");
            loadKeyboard = b.method("load-keyboard");
        }

        public Class<?> type(String key) {
            return bindings.type(key);
        }

        public Method method(String key) {
            return bindings.method(key);
        }

        public java.lang.reflect.Field field(String key) {
            return bindings.field(key);
        }

        public Object get(String key, Object receiver) {
            try {
                return bindings.field(key).get(receiver);
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("keyboard-binding-field-read:" + key, failure);
            }
        }

        public void set(String key, Object receiver, Object value) {
            try {
                bindings.field(key).set(receiver, value);
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("keyboard-binding-field-write:" + key, failure);
            }
        }

        public Object staticValue(String key) {
            return get(key, null);
        }

        public Object construct(String key, Object... arguments) {
            Constructor<?> constructor = bindings.constructor(key);
            try {
                return constructor.newInstance(arguments);
            } catch (InvocationTargetException failure) {
                Throwable cause = failure.getCause();
                if (cause instanceof RuntimeException) throw (RuntimeException) cause;
                if (cause instanceof Error) throw (Error) cause;
                throw new IllegalStateException(
                        "keyboard-binding-construct:" + key, cause == null ? failure : cause);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("keyboard-binding-construct:" + key, failure);
            }
        }

        public Object invoke(String key, Object receiver, Object... arguments) {
            try {
                return bindings.method(key).invoke(receiver, arguments);
            } catch (InvocationTargetException failure) {
                Throwable cause = failure.getCause();
                if (cause instanceof RuntimeException) throw (RuntimeException) cause;
                if (cause instanceof Error) throw (Error) cause;
                throw new IllegalStateException(
                        "keyboard-binding-invoke:" + key, cause == null ? failure : cause);
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("keyboard-binding-invoke:" + key, failure);
            }
        }
    }

    public static final class RussianProfile extends EnglishProfile {
        public final Method getSoftKeyboard, responseSoftKeyEvent, updateInputMode, processKey;
        public final Method switchQwertyMode, enableToggleStates, getKeyLabel;

        private RussianProfile(AgentContractResolvedBindings b) {
            super(b);
            getSoftKeyboard = b.method("pool-get-keyboard");
            responseSoftKeyEvent = b.method("ime-response-soft-key");
            updateInputMode = b.method("container-update-input-mode");
            processKey = b.method("processor-process-key");
            switchQwertyMode = b.method("keyboard-switch-qwerty");
            enableToggleStates = b.method("keyboard-enable-toggle");
            getKeyLabel = b.method("toggle-get-label");
        }
    }

    private KeyboardOemContract() {}

    public static EnglishProfile english(AgentContractResolvedBindings b) {
        return new EnglishProfile(b);
    }

    public static RussianProfile russian(AgentContractResolvedBindings b) {
        return new RussianProfile(b);
    }
}
