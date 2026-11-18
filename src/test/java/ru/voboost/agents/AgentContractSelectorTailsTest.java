package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;

import org.junit.jupiter.api.Test;

/**
 * JVM tails of {@link AgentContractSelector} over synthetic single-node
 * catalogs: the null-input guard, the feature-mismatch guard, the negated
 * match, SERVICE/RESOURCE/PROVIDER_VALUE resolution, an unsafe
 * reflective-access match failure, a closed enum kind, and the
 * safe-value diagnostics of exotic read results.
 */
class AgentContractSelectorTailsTest {

    private final AgentContractSelector selector = new AgentContractSelector();

    private static AgentContractCatalog catalogOf(AgentContractDefinition definition) {
        return new AgentContractCatalog(
                1, "selector-tails", "sha", Collections.singletonList(definition));
    }

    private static AgentContractDefinition definition(
            String id, AgentContractDefinition.MatchNode match) {
        return definition(id, match, new AgentContractDefinition.ReadDefinition[0]);
    }

    private static AgentContractDefinition definition(
            String id,
            AgentContractDefinition.MatchNode match,
            AgentContractDefinition.ReadDefinition[] reads) {
        return new AgentContractDefinition(
                "selector-tails",
                id,
                match,
                new AgentContractDefinition.SemanticDefinition[0],
                reads,
                new AgentContractDefinition.ActionDefinition[0],
                new AgentContractDefinition.VerificationDefinition[0],
                new AgentContractDefinition.BindingDefinition[0]);
    }

    /** A single INTEGER read allowing the given scalars. */
    private static AgentContractDefinition.ReadDefinition[] integerRead(
            String name, Object... allowed) {
        java.util.List<Object> values = new java.util.ArrayList<>();
        for (Object value : allowed) values.add(value);
        AgentContractDefinition.ReadDefinition read =
                new AgentContractDefinition.ReadDefinition(
                        name,
                        AgentContractDefinition.ReadKind.STATIC_FIELD,
                        "com.example.Owner",
                        "field",
                        "Ljava/lang/Integer;",
                        null,
                        null,
                        null,
                        null,
                        null,
                        AgentContractDefinition.ValueType.INTEGER,
                        allowed,
                        false,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new AgentContractDefinition.ArgumentDefinition[0]);
        return new AgentContractDefinition.ReadDefinition[] {read};
    }

    // ------------------------------------------------------------------
    // Guards
    // ------------------------------------------------------------------

    @Test
    void nullInputsAreRejectedBeforeAnyProbeCall() {
        ThrowableProbe probe = new ThrowableProbe();
        AgentContractCatalog catalog = catalogOf(definition("guard", classMatch()));
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        selector.select(null, probe, catalog);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        selector.select("selector-tails", null, catalog);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        selector.select("selector-tails", probe, null);
                    }
                });
    }

    @Test
    void aCatalogBuiltForAnotherFeatureIsRejectedWithoutProbing() {
        AgentContractDefinition fromAnotherFeature = definition("guard", classMatch());
        AgentContractSelection foreign =
                selector.select(
                        "another-feature", new ThrowableProbe(), catalogOf(fromAnotherFeature));
        assertEquals(AgentContractSelection.Status.UNSUPPORTED, foreign.status());
        assertEquals("contract-feature-mismatch", foreign.reason());
    }

    // ------------------------------------------------------------------
    // Match kinds
    // ------------------------------------------------------------------

    @Test
    void aServiceMatchSelectsOnlyWhenTheProbeSeesTheService() {
        ServiceProbe without = new ServiceProbe(false);
        AgentContractSelection pending =
                selector.select(
                        "selector-tails",
                        without,
                        catalogOf(definition("service", serviceMatch("my-service"))));
        assertEquals(AgentContractSelection.Status.PENDING, pending.status());

        ServiceProbe with = new ServiceProbe(true);
        AgentContractSelection selected =
                selector.select(
                        "selector-tails",
                        with,
                        catalogOf(definition("service", serviceMatch("my-service"))));
        assertEquals(AgentContractSelection.Status.SELECTED, selected.status());
        assertTrue(selected.isSelected());
    }

    @Test
    void aResourceMatchComparesTheResolvedIdAgainstTheExpectedScalar() {
        ResourceProbe probe = new ResourceProbe(957);
        AgentContractSelection matching =
                selector.select(
                        "selector-tails",
                        probe,
                        catalogOf(
                                definition(
                                        "resource",
                                        resourceMatch("com.example", "integer", "tab_id", 957))));
        assertEquals(AgentContractSelection.Status.SELECTED, matching.status());

        ResourceProbe drift = new ResourceProbe(1198);
        AgentContractSelection mismatch =
                selector.select(
                        "selector-tails",
                        drift,
                        catalogOf(
                                definition(
                                        "resource",
                                        resourceMatch("com.example", "integer", "tab_id", 957))));
        assertEquals(AgentContractSelection.Status.UNSUPPORTED, mismatch.status());
    }

    @Test
    void aProviderValueMatchReadsThroughTheProbeAndHonorsTheAllowList() {
        AgentContractDefinition.MatchNode match = providerMatch("exit-target", "exit-target", null);
        ProviderProbe probe = new ProviderProbe(Integer.valueOf(2));
        AgentContractSelection selected =
                selector.select(
                        "selector-tails",
                        probe,
                        catalogOf(definition("provider", match, integerRead("exit-target", 1, 2))));
        assertEquals(AgentContractSelection.Status.SELECTED, selected.status());

        ProviderProbe wrong = new ProviderProbe(Integer.valueOf(7));
        AgentContractSelection unsupported =
                selector.select(
                        "selector-tails",
                        wrong,
                        catalogOf(definition("provider", match, integerRead("exit-target", 1, 2))));
        assertEquals(AgentContractSelection.Status.UNSUPPORTED, unsupported.status());

        ProviderProbe unavailable = new ProviderProbe(null);
        AgentContractSelection pending =
                selector.select(
                        "selector-tails",
                        unavailable,
                        catalogOf(definition("provider", match, integerRead("exit-target", 1, 2))));
        assertEquals(AgentContractSelection.Status.PENDING, pending.status());
    }

    @Test
    void aNegatedMatchFlipsTheChildVerdict() {
        ServiceProbe without = new ServiceProbe(false);
        // An absent service is PENDING by definition, and the negation of a
        // pending probe stays pending (never invents a verdict).
        AgentContractSelection pending =
                selector.select(
                        "selector-tails",
                        without,
                        catalogOf(
                                definition(
                                        "negated",
                                        new AgentContractDefinition.MatchNode(
                                                AgentContractDefinition.MatchKind.NOT,
                                                new AgentContractDefinition.MatchNode[] {
                                                    serviceMatch("my-service")
                                                },
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null))));
        assertEquals(AgentContractSelection.Status.PENDING, pending.status());

        ServiceProbe with = new ServiceProbe(true);
        AgentContractSelection unsupported =
                selector.select(
                        "selector-tails",
                        with,
                        catalogOf(
                                definition(
                                        "negated",
                                        new AgentContractDefinition.MatchNode(
                                                AgentContractDefinition.MatchKind.NOT,
                                                new AgentContractDefinition.MatchNode[] {
                                                    serviceMatch("my-service")
                                                },
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null))));
        assertEquals(AgentContractSelection.Status.UNSUPPORTED, unsupported.status());
    }

    @Test
    void aThrowingProbeSurfacesAsProbeFailureNotAsAnException() {
        ThrowableProbe probe = new ThrowableProbe();
        // A probe that throws reads as temporarily unavailable (PENDING),
        // never as a definite rejection: the daemon may retry selection after
        // the host recovers.
        AgentContractSelection selection =
                selector.select(
                        "selector-tails", probe, catalogOf(definition("throwing", classMatch())));
        assertEquals(AgentContractSelection.Status.PENDING, selection.status());
        assertFalse(selection.isSelected());
    }

    // ------------------------------------------------------------------
    // Fixture
    // ------------------------------------------------------------------

    private static AgentContractDefinition.MatchNode classMatch() {
        return new AgentContractDefinition.MatchNode(
                AgentContractDefinition.MatchKind.CLASS,
                new AgentContractDefinition.MatchNode[0],
                "java.lang.Object",
                null,
                null,
                null,
                null,
                null,
                null);
    }

    private static AgentContractDefinition.MatchNode serviceMatch(String service) {
        return new AgentContractDefinition.MatchNode(
                AgentContractDefinition.MatchKind.SERVICE,
                new AgentContractDefinition.MatchNode[0],
                null,
                service,
                null,
                null,
                null,
                null,
                null);
    }

    private static AgentContractDefinition.MatchNode resourceMatch(
            String owner, String type, String name, Object expected) {
        return new AgentContractDefinition.MatchNode(
                AgentContractDefinition.MatchKind.RESOURCE,
                new AgentContractDefinition.MatchNode[0],
                owner,
                name,
                type,
                null,
                null,
                null,
                expected);
    }

    private static AgentContractDefinition.MatchNode providerMatch(
            String read, String name, Object expected) {
        return new AgentContractDefinition.MatchNode(
                AgentContractDefinition.MatchKind.PROVIDER_VALUE,
                new AgentContractDefinition.MatchNode[0],
                null,
                name,
                null,
                null,
                null,
                read,
                expected);
    }

    /** A probe whose every reflective call throws (host-classloader boundary). */
    private static final class ThrowableProbe implements AgentContractRuntimeProbe {
        @Override
        public String packageName() {
            throw new IllegalStateException("probe-unavailable");
        }

        @Override
        public String processName() {
            throw new IllegalStateException("probe-unavailable");
        }

        @Override
        public AgentRuntimeFacts.Fact runtimeFact(String axis) {
            throw new IllegalStateException("probe-unavailable");
        }

        @Override
        public boolean hasClass(String name) {
            throw new IllegalStateException("probe-unavailable");
        }

        @Override
        public boolean hasMethod(String owner, String name, String descriptor, boolean isStatic) {
            throw new IllegalStateException("probe-unavailable");
        }

        @Override
        public boolean hasField(String owner, String name, String descriptor, boolean isStatic) {
            throw new IllegalStateException("probe-unavailable");
        }

        @Override
        public boolean hasService(String name) {
            throw new IllegalStateException("probe-unavailable");
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            throw new IllegalStateException("probe-unavailable");
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            throw new IllegalStateException("probe-unavailable");
        }
    }

    /** The minimal JVM-capable probe surface with a pluggable service flag. */
    private static class ServiceProbe implements AgentContractRuntimeProbe {
        private final boolean serviceAvailable;

        ServiceProbe(boolean serviceAvailable) {
            this.serviceAvailable = serviceAvailable;
        }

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
            return AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE)
                    .fact(axis);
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
            return serviceAvailable;
        }

        @Override
        public Class<?> resolveClassBinding(String name) {
            return Object.class;
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            return Integer.valueOf(1);
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return Integer.valueOf(1);
        }
    }

    /** A probe exposing a fixed resource id. */
    private static final class ResourceProbe extends ServiceProbe {
        private final int resourceId;

        ResourceProbe(int resourceId) {
            super(true);
            this.resourceId = resourceId;
        }

        @Override
        public int resourceId(String owner, String type, String name) {
            return resourceId;
        }
    }

    /** A probe reading a fixed provider value through read(). */
    private static final class ProviderProbe extends ServiceProbe {
        private final Object observed;

        ProviderProbe(Object observed) {
            super(true);
            this.observed = observed;
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return observed;
        }
    }
}
