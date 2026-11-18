package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;

import org.junit.jupiter.api.Test;

class AgentContractRuntimeFactTest {
    @Test
    void knownFactMatchesAndUnknownFactRemainsPending() {
        AgentContractDefinition.MatchNode match =
                new AgentContractDefinition.MatchNode(
                        AgentContractDefinition.MatchKind.RUNTIME_FACT,
                        new AgentContractDefinition.MatchNode[0],
                        null,
                        "vehicle",
                        null,
                        null,
                        null,
                        null,
                        "free");
        AgentContractDefinition definition =
                new AgentContractDefinition(
                        "feature",
                        "free",
                        match,
                        new AgentContractDefinition.SemanticDefinition[0],
                        new AgentContractDefinition.ReadDefinition[0],
                        new AgentContractDefinition.ActionDefinition[0],
                        new AgentContractDefinition.VerificationDefinition[0]);
        AgentContractCatalog catalog =
                new AgentContractCatalog(
                        1, "feature", "source", Collections.singletonList(definition));
        AgentContractSelector selector = new AgentContractSelector();

        assertEquals(
                AgentContractSelection.Status.SELECTED,
                selector.select("feature", new FactProbe("free"), catalog).status());
        assertEquals(
                AgentContractSelection.Status.UNSUPPORTED,
                selector.select("feature", new FactProbe("dreamer"), catalog).status());
        assertEquals(
                AgentContractSelection.Status.PENDING,
                selector.select("feature", new FactProbe(null), catalog).status());
    }

    private static final class FactProbe implements AgentContractRuntimeProbe {
        private final AgentRuntimeFacts.Fact vehicle;

        FactProbe(String value) {
            vehicle =
                    value == null
                            ? AgentRuntimeFacts.allUnknown(
                                            AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE)
                                    .fact(AgentRuntimeFacts.Axis.VEHICLE)
                            : AgentRuntimeFacts.known("8155", value, 9, "hybrid", "china")
                                    .fact(AgentRuntimeFacts.Axis.VEHICLE);
        }

        @Override
        public String packageName() {
            return "package";
        }

        @Override
        public String processName() {
            return "process";
        }

        @Override
        public AgentRuntimeFacts.Fact runtimeFact(String axis) {
            return "vehicle".equals(axis) ? vehicle : null;
        }

        @Override
        public boolean hasClass(String name) {
            return false;
        }

        @Override
        public boolean hasMethod(
                String owner, String name, String descriptor, boolean staticMember) {
            return false;
        }

        @Override
        public boolean hasField(
                String owner, String name, String descriptor, boolean staticMember) {
            return false;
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
    }
}
