package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class AgentContractNamedBindingsTest {
    @Test
    void selectionResolvesExactHandlesOnceAndExposesThemByAuthoredName() throws Exception {
        CountingProbe probe = new CountingProbe();
        AgentContractSelection selection =
                new AgentContractSelector().select("named", probe, catalog("ok"));

        assertTrue(selection.isSelected());
        assertEquals(Target.class, selection.bindings().type("target-type"));
        assertEquals(
                Target.class.getDeclaredConstructor(String.class),
                selection.bindings().constructor("ctor"));
        assertEquals(
                Target.class.getDeclaredMethod("value"), selection.bindings().method("getter"));
        assertEquals(Target.class.getDeclaredField("ID"), selection.bindings().field("id"));
        assertEquals(Target.class.getDeclaredField("MODE"), selection.bindings().field("mode"));
        assertEquals(
                Target.class.getDeclaredField("ENABLED"), selection.bindings().field("enabled"));
        assertEquals(6, probe.resolutions);
    }

    @Test
    void mismatchedExpectedConstantRejectsOtherwiseMatchingContract() {
        AgentContractSelection selection =
                new AgentContractSelector().select("named", new CountingProbe(), catalog("wrong"));
        assertEquals(AgentContractSelection.Status.UNSUPPORTED, selection.status());
        AgentContractSelection integerMismatch =
                new AgentContractSelector()
                        .select("named", new CountingProbe(), catalog("ok", Integer.valueOf(8)));
        assertEquals(AgentContractSelection.Status.UNSUPPORTED, integerMismatch.status());
    }

    @Test
    void revalidationChecksNamedBindingsWithoutReplacingResolvedHandles() {
        CountingProbe probe = new CountingProbe();
        AgentContractSelection selection =
                new AgentContractSelector().select("named", probe, catalog("ok"));
        AgentContractBinding binding = selection.bind(probe);
        AgentContractResolvedBindings resolved = binding.bindings();

        AgentContractRevalidation result = binding.revalidate();

        assertTrue(result.sameContract());
        assertSame(resolved, binding.bindings());
        assertEquals(12, probe.resolutions);
    }

    private static AgentContractCatalog catalog(String expected) {
        return catalog(expected, Integer.valueOf(7));
    }

    private static AgentContractCatalog catalog(String expected, Integer expectedMode) {
        String owner = Target.class.getName();
        AgentContractDefinition definition =
                new AgentContractDefinition(
                        "named",
                        "candidate",
                        new AgentContractDefinition.MatchNode(
                                AgentContractDefinition.MatchKind.CLASS,
                                new AgentContractDefinition.MatchNode[0],
                                null,
                                owner,
                                null,
                                null,
                                null,
                                null,
                                null),
                        new AgentContractDefinition.SemanticDefinition[0],
                        new AgentContractDefinition.ReadDefinition[0],
                        new AgentContractDefinition.ActionDefinition[0],
                        new AgentContractDefinition.VerificationDefinition[0],
                        new AgentContractDefinition.BindingDefinition[] {
                            binding(
                                    "target-type",
                                    AgentContractDefinition.BindingKind.CLASS,
                                    owner,
                                    null,
                                    null,
                                    null),
                            binding(
                                    "ctor",
                                    AgentContractDefinition.BindingKind.CONSTRUCTOR,
                                    owner,
                                    null,
                                    "(Ljava/lang/String;)V",
                                    null),
                            binding(
                                    "getter",
                                    AgentContractDefinition.BindingKind.METHOD,
                                    owner,
                                    "value",
                                    "()Ljava/lang/String;",
                                    null),
                            binding(
                                    "id",
                                    AgentContractDefinition.BindingKind.STATIC_STRING_CONSTANT,
                                    owner,
                                    "ID",
                                    "Ljava/lang/String;",
                                    expected),
                            binding(
                                    "mode",
                                    AgentContractDefinition.BindingKind.STATIC_CONSTANT,
                                    owner,
                                    "MODE",
                                    "I",
                                    expectedMode),
                            binding(
                                    "enabled",
                                    AgentContractDefinition.BindingKind.STATIC_CONSTANT,
                                    owner,
                                    "ENABLED",
                                    "Z",
                                    Boolean.TRUE),
                        });
        return new AgentContractCatalog(1, "named", "sha", Collections.singletonList(definition));
    }

    private static AgentContractDefinition.BindingDefinition binding(
            String name,
            AgentContractDefinition.BindingKind kind,
            String owner,
            String member,
            String descriptor,
            Object expected) {
        return new AgentContractDefinition.BindingDefinition(
                name, kind, owner, member, descriptor, expected);
    }

    static final class Target {
        static final String ID = "ok";
        static final int MODE = 7;
        static final boolean ENABLED = true;
        private final String value;

        Target(String value) {
            this.value = value;
        }

        String value() {
            return value;
        }
    }

    private static final class CountingProbe extends AgentContractExecutor {
        int resolutions;

        public String packageName() {
            return "named";
        }

        public String processName() {
            return "named";
        }

        public boolean hasClass(String name) {
            return Target.class.getName().equals(name);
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
            resolutions++;
            return Target.class;
        }

        public Constructor<?> resolveConstructorBinding(String owner, String descriptor) {
            resolutions++;
            return AgentContractExecutor.exactConstructor(Target.class, descriptor);
        }

        public Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean isStatic) {
            resolutions++;
            return AgentContractExecutor.exactMethod(Target.class, name, descriptor, isStatic);
        }

        public Field resolveFieldBinding(
                String owner, String name, String descriptor, boolean isStatic) {
            resolutions++;
            return AgentContractExecutor.exactField(Target.class, name, descriptor, isStatic);
        }

        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            return ActionResult.terminal();
        }

        public ObserverHandle observe(
                java.util.List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
            throw new UnsupportedOperationException();
        }

        public void close() {}
    }
}
