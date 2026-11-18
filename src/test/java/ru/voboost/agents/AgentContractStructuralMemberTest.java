package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class AgentContractStructuralMemberTest {
    @Test
    void ignoredMethodNameResolvesUniqueRawDescriptor() {
        AgentContractDefinition.MemberSelector selector = ignored("(I)Ljava/lang/String;", false);
        Method method = AgentContractExecutor.selectMethod(Renamed.class, selector);
        assertNotNull(method);
        assertEquals("a", method.getName());
    }

    @Test
    void ignoredMethodNameFailsClosedForZeroAndMultipleCandidates() {
        assertNull(AgentContractExecutor.selectMethod(Renamed.class, ignored("(J)V", false)));
        assertNull(AgentContractExecutor.selectMethod(Ambiguous.class, ignored("(I)V", false)));
    }

    @Test
    void hierarchyAndModifiersAreBounded() {
        AgentContractDefinition.MemberSelector declared =
                new AgentContractDefinition.MemberSelector(
                        AgentContractDefinition.NamePolicy.IGNORE,
                        null,
                        "I",
                        false,
                        AgentContractDefinition.HierarchyPolicy.DECLARED_ONLY,
                        Modifier.PRIVATE,
                        Modifier.STATIC,
                        true);
        Field field = AgentContractExecutor.selectField(Child.class, declared);
        assertNotNull(field);
        assertEquals("b", field.getName());

        AgentContractDefinition.MemberSelector inherited =
                new AgentContractDefinition.MemberSelector(
                        AgentContractDefinition.NamePolicy.IGNORE,
                        null,
                        "I",
                        false,
                        AgentContractDefinition.HierarchyPolicy.SUPERCLASSES,
                        Modifier.PRIVATE,
                        Modifier.STATIC,
                        true);
        assertNull(AgentContractExecutor.selectField(Child.class, inherited));
    }

    @Test
    void exactBindingSelectsDeclaredOverrideWhileExplicitSuperclassSearchStaysAmbiguous() {
        AgentContractDefinition.MemberSelector exact =
                AgentContractDefinition.MemberSelector.exact("value", "()I", false);
        Method declared = AgentContractExecutor.selectMethod(OverrideChild.class, exact);
        assertNotNull(declared);
        assertEquals(OverrideChild.class, declared.getDeclaringClass());

        AgentContractDefinition.MemberSelector inherited =
                new AgentContractDefinition.MemberSelector(
                        AgentContractDefinition.NamePolicy.EXACT,
                        "value",
                        "()I",
                        false,
                        AgentContractDefinition.HierarchyPolicy.SUPERCLASSES,
                        0,
                        Modifier.STATIC,
                        true);
        assertNull(AgentContractExecutor.selectMethod(OverrideChild.class, inherited));
    }

    @Test
    void invalidSelectorCannotRelaxUniqueOrMixIgnoredName() {
        assertInvalidSelector("jadxAlias", true);
        assertInvalidSelector(null, false);
    }

    @Test
    void mutationLiteralMustBelongToClosedAllowedSetAndRange() {
        AgentContractDefinition.ArgumentDefinition argument =
                new AgentContractDefinition.ArgumentDefinition(
                        AgentContractDefinition.ArgumentKind.INTEGER,
                        5,
                        new Object[] {2, 5},
                        1,
                        5,
                        true);
        assertTrue(argument.accepts(5));
        assertFalse(argument.accepts(2 + 4));
        try {
            new AgentContractDefinition.ArgumentDefinition(
                    AgentContractDefinition.ArgumentKind.INTEGER,
                    6,
                    new Object[] {2, 5},
                    1,
                    5,
                    true);
            fail("out-of-domain mutation accepted");
        } catch (IllegalArgumentException expected) {
            // Expected fail-closed validation.
        }
    }

    @Test
    void revalidationFailsClosedWhenUniqueShapeDriftsToAmbiguous() {
        DriftProbe probe = new DriftProbe();
        AgentContractDefinition definition =
                new AgentContractDefinition(
                        "structural",
                        "candidate",
                        new AgentContractDefinition.MatchNode(
                                AgentContractDefinition.MatchKind.CLASS,
                                new AgentContractDefinition.MatchNode[0],
                                null,
                                Renamed.class.getName(),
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
                            new AgentContractDefinition.BindingDefinition(
                                    "invoke",
                                    AgentContractDefinition.BindingKind.METHOD,
                                    Renamed.class.getName(),
                                    ignored("(I)Ljava/lang/String;", false),
                                    null)
                        });
        AgentContractSelection selection =
                new AgentContractSelector()
                        .select(
                                "structural",
                                probe,
                                new AgentContractCatalog(
                                        1,
                                        "structural",
                                        "sha",
                                        Collections.singletonList(definition)));
        assertTrue(selection.isSelected());
        AgentContractBinding binding = selection.bind(probe);
        probe.ambiguous = true;
        assertFalse(binding.revalidate().sameContract());
    }

    private static void assertInvalidSelector(String name, boolean unique) {
        try {
            new AgentContractDefinition.MemberSelector(
                    AgentContractDefinition.NamePolicy.IGNORE,
                    name,
                    "()V",
                    false,
                    AgentContractDefinition.HierarchyPolicy.DECLARED_ONLY,
                    0,
                    0,
                    unique);
            fail("invalid selector accepted");
        } catch (IllegalArgumentException expected) {
            // Expected fail-closed validation.
        }
    }

    private static AgentContractDefinition.MemberSelector ignored(
            String descriptor, boolean staticMember) {
        return new AgentContractDefinition.MemberSelector(
                AgentContractDefinition.NamePolicy.IGNORE,
                null,
                descriptor,
                staticMember,
                AgentContractDefinition.HierarchyPolicy.DECLARED_ONLY,
                0,
                0,
                true);
    }

    static final class Renamed {
        String a(int value) {
            return String.valueOf(value);
        }
    }

    static final class Ambiguous {
        String a(int value) {
            return "a";
        }

        String b(int value) {
            return "b";
        }
    }

    static class Parent {
        private int a;
    }

    static final class Child extends Parent {
        private int b;
    }

    static class OverrideParent {
        int value() {
            return 1;
        }
    }

    static final class OverrideChild extends OverrideParent {
        @Override
        int value() {
            return 2;
        }
    }

    private static final class DriftProbe extends AgentContractExecutor {
        boolean ambiguous;

        public String packageName() {
            return "structural";
        }

        public String processName() {
            return "structural";
        }

        public boolean hasClass(String name) {
            return true;
        }

        public boolean hasMethod(String o, String n, String d, boolean s) {
            return true;
        }

        public boolean hasField(String o, String n, String d, boolean s) {
            return true;
        }

        public boolean hasService(String name) {
            return false;
        }

        public Object readStaticFieldMember(String o, String n, String d, String m, String md) {
            return null;
        }

        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return null;
        }

        public Class<?> resolveClassBinding(String name) {
            return Renamed.class;
        }

        public Method resolveMethodBinding(
                String owner, AgentContractDefinition.MemberSelector selector) {
            return AgentContractExecutor.selectMethod(
                    ambiguous ? Ambiguous.class : Renamed.class, selector);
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
