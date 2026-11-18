package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class AgentContractSelectorTest {
    private static final String FEATURE = "vehicle-drive-forced-ev";
    private final AgentContractCatalog catalog = AgentContractPolicyFixtures.catalog();
    private final AgentContractSelector selector = new AgentContractSelector();

    @Test
    void signedVehicleFactSelectsProtocolWithoutFirmwareIdentity() {
        AgentContractSelection free = selector.select(FEATURE, supported("free"), catalog);
        assertEquals(AgentContractSelection.Status.SELECTED, free.status());
        assertEquals("qinggan-canbus", free.selectedId());
        AgentContractSelection dreamer = selector.select(FEATURE, supported("dreamer"), catalog);
        assertEquals(AgentContractSelection.Status.SELECTED, dreamer.status());
        assertEquals("dreamer-h56-force-v2", dreamer.selectedId());
    }

    @Test
    void unknownVehicleFactIsPendingWithoutExposedBinding() {
        FakeProbe probe = supported("free");
        EnumMap<AgentRuntimeFacts.Axis, AgentRuntimeFacts.Fact> facts =
                new EnumMap<>(AgentRuntimeFacts.Axis.class);
        facts.put(AgentRuntimeFacts.Axis.CHIP, AgentRuntimeFacts.Fact.known("8155"));
        facts.put(
                AgentRuntimeFacts.Axis.VEHICLE,
                AgentRuntimeFacts.Fact.unknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE));
        facts.put(AgentRuntimeFacts.Axis.ANDROID, AgentRuntimeFacts.Fact.known(Integer.valueOf(9)));
        facts.put(AgentRuntimeFacts.Axis.POWERTRAIN, AgentRuntimeFacts.Fact.known("hybrid"));
        facts.put(AgentRuntimeFacts.Axis.MARKET, AgentRuntimeFacts.Fact.known("china"));
        probe.runtimeFacts = new AgentRuntimeFacts(facts);
        AgentContractSelection result = selector.select(FEATURE, probe, catalog);
        assertEquals(AgentContractSelection.Status.PENDING, result.status());
        assertFalse(result.isSelected());
        assertEquals(0, probe.bindingResolutions);
        assertNotBindable(result);
    }

    @Test
    void actualMissingFamilyCapabilityIsUnsupported() {
        FakeProbe free = supported("free");
        free.forceModeConstant = false;
        assertEquals(
                AgentContractSelection.Status.UNSUPPORTED,
                selector.select(FEATURE, free, catalog).status());
        FakeProbe dreamer = supported("dreamer");
        dreamer.forceState = false;
        assertEquals(
                AgentContractSelection.Status.UNSUPPORTED,
                selector.select(FEATURE, dreamer, catalog).status());
    }

    @Test
    void free412CorpusCapabilityAbsenceIsUnsupportedBeforeBinding() {
        FakeProbe probe = supported("free");
        // Original Free 4.1.2 DEX lacks both Forced-EV capabilities; the corpus test verifies
        // these absences directly from the APK. Runtime selection must use that structure only.
        probe.forceModeConstant = false;
        probe.forceState = false;

        AgentContractSelection result = selector.select(FEATURE, probe, catalog);

        assertEquals(AgentContractSelection.Status.UNSUPPORTED, result.status());
        assertEquals("contract-no-match", result.reason());
        assertFalse(result.isSelected());
        assertEquals(0, probe.bindingResolutions);
    }

    @Test
    void vehicleStateNumericIdentityMismatchIsUnsupported() {
        FakeProbe probe = supported("free");
        probe.driveStateId = 958;
        assertEquals(
                AgentContractSelection.Status.UNSUPPORTED,
                selector.select(FEATURE, probe, catalog).status());
    }

    @Test
    void forceModeConstantDriftIsUnsupported() {
        FakeProbe probe = supported("free");
        probe.forceModeValue = 4;
        assertEquals(
                AgentContractSelection.Status.UNSUPPORTED,
                selector.select(FEATURE, probe, catalog).status());
    }

    @Test
    void dreamerMissingForceModeConstantIsUnsupportedBeforeBinding() {
        FakeProbe probe = supported("dreamer");
        probe.forceModeConstant = false;

        AgentContractSelection result = selector.select(FEATURE, probe, catalog);

        assertEquals(AgentContractSelection.Status.UNSUPPORTED, result.status());
        assertEquals("contract-no-match", result.reason());
        assertFalse(result.isSelected());
        assertEquals(0, probe.bindingResolutions);
    }

    @Test
    void dreamerWrongForceModeConstantIsUnsupported() {
        FakeProbe probe = supported("dreamer");
        probe.forceModeValue = 4;

        AgentContractSelection result = selector.select(FEATURE, probe, catalog);

        assertEquals(AgentContractSelection.Status.UNSUPPORTED, result.status());
        assertEquals("contract-no-match", result.reason());
        assertFalse(result.isSelected());
    }

    @Test
    void twoExactMatchesAreAmbiguousAndNeverBindable() {
        AgentContractCatalog ambiguous =
                new AgentContractCatalog(
                        1,
                        FEATURE,
                        "test",
                        Arrays.asList(catalog.contracts().get(0), catalog.contracts().get(0)));
        FakeProbe probe = supported("free");
        AgentContractSelection result = selector.select(FEATURE, probe, ambiguous);
        assertEquals(AgentContractSelection.Status.AMBIGUOUS, result.status());
        assertFalse(result.isSelected());
        assertNotBindable(result);
    }

    @Test
    void completeMatchWaitsForStructurallyViablePendingCompetitor() {
        AgentContractDefinition pending =
                new AgentContractDefinition(
                        FEATURE,
                        "pending-chip-contract",
                        new AgentContractDefinition.MatchNode(
                                AgentContractDefinition.MatchKind.RUNTIME_FACT,
                                new AgentContractDefinition.MatchNode[0],
                                null,
                                "chip",
                                null,
                                null,
                                null,
                                null,
                                "8155"),
                        new AgentContractDefinition.SemanticDefinition[0],
                        new AgentContractDefinition.ReadDefinition[0],
                        new AgentContractDefinition.ActionDefinition[0],
                        new AgentContractDefinition.VerificationDefinition[0]);
        AgentContractCatalog competing =
                new AgentContractCatalog(
                        1, FEATURE, "test", Arrays.asList(catalog.contracts().get(0), pending));
        FakeProbe probe = supported("free");
        probe.unknownRuntimeFacts.add("chip");

        AgentContractSelection result = selector.select(FEATURE, probe, competing);

        assertEquals(AgentContractSelection.Status.PENDING, result.status());
        assertFalse(result.isSelected());
        assertNotBindable(result);
    }

    @Test
    void exactMemberLookupEnforcesStaticAndInheritedPolicy() {
        assertNotNull(
                AgentContractExecutor.exactMethod(MemberChild.class, "instance", "(I)I", false));
        assertNull(AgentContractExecutor.exactMethod(MemberChild.class, "instance", "(I)I", true));
        assertNotNull(
                AgentContractExecutor.exactMethod(MemberChild.class, "staticValue", "()I", true));
        assertNull(
                AgentContractExecutor.exactMethod(MemberChild.class, "staticValue", "()I", false));
        assertNotNull(
                AgentContractExecutor.exactField(MemberChild.class, "instanceField", "I", false));
        assertNull(AgentContractExecutor.exactField(MemberChild.class, "instanceField", "I", true));
    }

    private static FakeProbe supported(String vehicle) {
        FakeProbe probe = new FakeProbe();
        probe.serviceAvailable = true;
        probe.runtimeFacts = AgentRuntimeFacts.known("8155", vehicle, 9, "hybrid", "china");
        probe.classes.add("com.qinggan.canbus.CanBusManager");
        probe.classes.add("com.qinggan.canbus.CanBusListener");
        return probe;
    }

    private static void assertNotBindable(AgentContractSelection selection) {
        try {
            selection.bindings();
            fail("non-selected contract exposed bindings");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().startsWith("contract-selection-not-selected:"));
        }
    }

    private static final class FakeProbe implements AgentContractRuntimeProbe {
        final Set<String> classes = new HashSet<>();
        final Set<String> unknownRuntimeFacts = new HashSet<>();
        AgentRuntimeFacts runtimeFacts;
        boolean forceModeConstant = true;
        boolean forceState = true;
        boolean serviceAvailable;
        int driveStateId = 957;
        int forceStateId = 1198;
        int forceModeValue = 5;
        int bindingResolutions;

        @Override
        public String packageName() {
            return "com.qinggan.systemservice";
        }

        @Override
        public String processName() {
            return "com.qinggan.systemservice";
        }

        @Override
        public AgentRuntimeFacts.Fact runtimeFact(String axis) {
            if (unknownRuntimeFacts.contains(axis)) {
                return AgentRuntimeFacts.allUnknown(
                                AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE)
                        .fact(axis);
            }
            return runtimeFacts.fact(axis);
        }

        @Override
        public boolean hasClass(String name) {
            return classes.contains(name);
        }

        @Override
        public boolean hasMethod(String owner, String name, String descriptor, boolean isStatic) {
            return true;
        }

        @Override
        public boolean hasField(String owner, String name, String descriptor, boolean isStatic) {
            if ("IVI_SOC_FORCEEVMODE".equals(name)) return forceModeConstant;
            if ("FORCE_EV_MODE_SET".equals(name)) return forceState;
            return true;
        }

        @Override
        public boolean hasService(String name) {
            return serviceAvailable;
        }

        @Override
        public Class<?> resolveClassBinding(String name) {
            bindingResolutions++;
            return BindingFixture.class;
        }

        @Override
        public Constructor<?> resolveConstructorBinding(String owner, String descriptor) {
            bindingResolutions++;
            try {
                return BindingFixture.class.getDeclaredConstructor();
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }

        @Override
        public Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            bindingResolutions++;
            try {
                return BindingFixture.class.getDeclaredMethod(
                        staticMember ? "staticMethod" : "method");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }

        @Override
        public Field resolveFieldBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            bindingResolutions++;
            try {
                if ("IVI_SOC_FORCEEVMODE".equals(name)) {
                    return (forceModeValue == 5 ? ForceMode5.class : ForceMode4.class)
                            .getDeclaredField("forceMode");
                }
                return BindingFixture.class.getDeclaredField("field");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            if ("FORCE_EV_MODE_SET".equals(name) && !forceState) return null;
            return Integer.valueOf(name.contains("FORCE") ? forceStateId : driveStateId);
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            if (definition.kind == AgentContractDefinition.ReadKind.STATIC_FIELD)
                return Boolean.TRUE;
            return Integer.valueOf(definition.name.contains("forced") ? 0 : 2);
        }
    }

    private static final class BindingFixture {
        static Object field;

        BindingFixture() {}

        static void staticMethod() {}

        void method() {}
    }

    private static final class ForceMode5 {
        static final int forceMode = 5;
    }

    private static final class ForceMode4 {
        static final int forceMode = 4;
    }

    private static class MemberParent {
        private int instanceField;

        private int instance(int value) {
            return value;
        }

        private static int staticValue() {
            return 1;
        }
    }

    private static final class MemberChild extends MemberParent {}
}
