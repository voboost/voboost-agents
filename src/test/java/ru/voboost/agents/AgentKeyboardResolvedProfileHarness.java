package ru.voboost.agents;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ru.voboost.agents.keyboard.KeyboardOemContract;

/** Selector-backed synthetic OEM binding harness used by keyboard unit tests. */
public final class AgentKeyboardResolvedProfileHarness {
    private AgentKeyboardResolvedProfileHarness() {}

    public static KeyboardOemContract.RussianProfile russian(Map<String, Object> requested) {
        Map<String, Object> handles = new LinkedHashMap<>(requested);
        try {
            putDefault(
                    handles, "save-input-mode", Dummy.class.getDeclaredMethod("save", int.class));
            putDefault(
                    handles,
                    "switch-mode-for-user-key",
                    Dummy.class.getDeclaredMethod("switchMode", int.class, boolean.class));
            putDefault(
                    handles,
                    "load-keyboard",
                    Dummy.class.getDeclaredMethod("load", int.class, int.class, int.class));
            putDefault(handles, "pool-get-keyboard", Dummy.class.getDeclaredMethod("none"));
            putDefault(handles, "ime-response-soft-key", Dummy.class.getDeclaredMethod("none"));
            putDefault(
                    handles, "container-update-input-mode", Dummy.class.getDeclaredMethod("none"));
            putDefault(handles, "processor-process-key", Dummy.class.getDeclaredMethod("none"));
            putDefault(handles, "keyboard-switch-qwerty", Dummy.class.getDeclaredMethod("none"));
            putDefault(handles, "keyboard-enable-toggle", Dummy.class.getDeclaredMethod("none"));
            putDefault(handles, "toggle-get-label", Dummy.class.getDeclaredMethod("none"));
        } catch (ReflectiveOperationException impossible) {
            throw new AssertionError(impossible);
        }
        List<AgentContractDefinition.BindingDefinition> definitions = new ArrayList<>();
        for (Map.Entry<String, Object> entry : handles.entrySet()) {
            Object handle = entry.getValue();
            AgentContractDefinition.BindingKind kind;
            if (handle instanceof Method) kind = AgentContractDefinition.BindingKind.METHOD;
            else if (handle instanceof Field) kind = AgentContractDefinition.BindingKind.FIELD;
            else if (handle instanceof Constructor<?>)
                kind = AgentContractDefinition.BindingKind.CONSTRUCTOR;
            else if (handle instanceof Class<?>) kind = AgentContractDefinition.BindingKind.CLASS;
            else
                throw new IllegalArgumentException(
                        "unsupported synthetic handle: " + entry.getKey());
            definitions.add(
                    new AgentContractDefinition.BindingDefinition(
                            entry.getKey(),
                            kind,
                            "synthetic." + entry.getKey(),
                            entry.getKey(),
                            "()V",
                            null));
        }
        AgentContractDefinition definition =
                new AgentContractDefinition(
                        "keyboard-test",
                        "synthetic",
                        new AgentContractDefinition.MatchNode(
                                AgentContractDefinition.MatchKind.CLASS,
                                new AgentContractDefinition.MatchNode[0],
                                null,
                                "synthetic",
                                null,
                                null,
                                null,
                                null,
                                null),
                        new AgentContractDefinition.SemanticDefinition[0],
                        new AgentContractDefinition.ReadDefinition[0],
                        new AgentContractDefinition.ActionDefinition[0],
                        new AgentContractDefinition.VerificationDefinition[0],
                        definitions.toArray(new AgentContractDefinition.BindingDefinition[0]));
        Probe probe = new Probe(handles);
        AgentContractSelection selection =
                new AgentContractSelector()
                        .select(
                                "keyboard-test",
                                probe,
                                new AgentContractCatalog(
                                        1,
                                        "keyboard-test",
                                        "synthetic",
                                        Collections.singletonList(definition)));
        if (!selection.isSelected()) throw new AssertionError(selection.reason());
        return KeyboardOemContract.russian(selection.bindings());
    }

    public static KeyboardOemContract.RussianProfile switcher(Class<?> type) {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put("switcher-get-input-mode", method(type, "getInputMode"));
        handles.put(
                "switch-mode-for-user-key",
                method(type, "switchModeForUserKey", int.class, boolean.class));
        return russian(handles);
    }

    private static void putDefault(Map<String, Object> values, String key, Object value) {
        if (!values.containsKey(key)) values.put(key, value);
    }

    public static Method method(Class<?> owner, String name, Class<?>... parameters) {
        try {
            Method method = owner.getDeclaredMethod(name, parameters);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    public static Field field(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static final class Probe extends AgentContractExecutor {
        private final Map<String, Object> handles;

        Probe(Map<String, Object> handles) {
            this.handles = handles;
        }

        public String packageName() {
            return "synthetic";
        }

        public String processName() {
            return "synthetic";
        }

        public boolean hasClass(String name) {
            return true;
        }

        public boolean hasMethod(String owner, String name, String descriptor, boolean isStatic) {
            return true;
        }

        public boolean hasField(String owner, String name, String descriptor, boolean isStatic) {
            return true;
        }

        public boolean hasService(String name) {
            return false;
        }

        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            return null;
        }

        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return null;
        }

        public Class<?> resolveClassBinding(String name) {
            return (Class<?>) handles.get(name.substring(name.indexOf('.') + 1));
        }

        public Constructor<?> resolveConstructorBinding(String owner, String descriptor) {
            return (Constructor<?>) value(owner);
        }

        public Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean isStatic) {
            return (Method) value(owner);
        }

        public Field resolveFieldBinding(
                String owner, String name, String descriptor, boolean isStatic) {
            return (Field) value(owner);
        }

        private Object value(String owner) {
            return handles.get(owner.substring("synthetic.".length()));
        }

        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            return ActionResult.terminal();
        }

        public ObserverHandle observe(
                List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
            throw new UnsupportedOperationException();
        }

        public void close() {}
    }

    private static final class Dummy {
        void save(int mode) {}

        int switchMode(int code, boolean longPress) {
            return 0;
        }

        Object load(int xml, int width, int height) {
            return null;
        }

        Object none() {
            return null;
        }
    }
}
