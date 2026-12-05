package ru.voboost.agents;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Test-only synthetic contract: binds a raw handle map through the real selector pipeline. */
public final class AgentContractBindingFixtures {
    private AgentContractBindingFixtures() {}

    /**
     * Select a synthetic contract whose bindings resolve to the given handles (Method, Field,
     * Constructor, or Class values keyed by binding name), using a probe that accepts every
     * structural check. The caller owns closing the returned binding.
     */
    public static AgentContractBinding binding(Map<String, Object> handles) {
        return binding("synthetic", handles);
    }

    public static AgentContractBinding binding(String id, Map<String, Object> handles) {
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
                        "synthetic-test",
                        id,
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
                                "synthetic-test",
                                probe,
                                new AgentContractCatalog(
                                        1,
                                        "synthetic-test",
                                        "synthetic",
                                        java.util.Collections.singletonList(definition)));
        if (!selection.isSelected()) throw new AssertionError(selection.reason());
        return selection.bind(probe);
    }

    private static final class Probe extends AgentContractExecutor {
        private final Map<String, Object> handles;

        Probe(Map<String, Object> handles) {
            this.handles = new LinkedHashMap<>(handles);
        }

        @Override
        public String packageName() {
            return "synthetic";
        }

        @Override
        public String processName() {
            return "synthetic";
        }

        @Override
        public boolean hasClass(String name) {
            return true;
        }

        @Override
        public boolean hasMethod(String owner, String name, String descriptor, boolean isStatic) {
            return true;
        }

        @Override
        public boolean hasField(String owner, String name, String descriptor, boolean isStatic) {
            return true;
        }

        @Override
        public boolean hasService(String name) {
            return false;
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            return null;
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return null;
        }

        @Override
        public Class<?> resolveClassBinding(String name) {
            return (Class<?>) handles.get(name.substring(name.indexOf('.') + 1));
        }

        @Override
        public Constructor<?> resolveConstructorBinding(String owner, String descriptor) {
            return (Constructor<?>) value(owner);
        }

        @Override
        public Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean isStatic) {
            return (Method) value(owner);
        }

        @Override
        public Field resolveFieldBinding(
                String owner, String name, String descriptor, boolean isStatic) {
            return (Field) value(owner);
        }

        private Object value(String owner) {
            return handles.get(owner.substring("synthetic.".length()));
        }

        @Override
        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            return ActionResult.terminal();
        }

        @Override
        public ObserverHandle observe(
                List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {}
    }
}
