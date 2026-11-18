package ru.voboost.agents;

import static ru.voboost.agents.AgentContractDefinition.*;

import java.util.Arrays;

/** Synthetic binding-engine corpus; never a production vehicle controller catalog. */
final class AgentContractPolicyFixtures {
    private AgentContractPolicyFixtures() {}

    static AgentContractCatalog catalog() {
        return new AgentContractCatalog(
                1,
                "vehicle-drive-forced-ev",
                "synthetic-policy-fixture",
                Arrays.asList(
                        definition("qinggan-canbus", "free", "IVI_SOC_MODESET", 957),
                        definition("dreamer-h56-force-v2", "dreamer", "FORCE_EV_MODE_SET", 1198)));
    }

    private static MatchNode node(MatchKind kind, String name, Object expected) {
        return new MatchNode(kind, new MatchNode[0], null, name, null, null, null, null, expected);
    }

    private static MatchNode field(String name, Object expected) {
        return new MatchNode(
                MatchKind.STATIC_FIELD_VALUE,
                new MatchNode[0],
                "com.qinggan.canbus.DFVehicleState",
                name,
                "Lcom/qinggan/canbus/VehicleState;",
                "value",
                "I",
                null,
                expected);
    }

    private static AgentContractDefinition definition(
            String id, String vehicle, String state, int value) {
        MatchNode match =
                new MatchNode(
                        MatchKind.ALL_OF,
                        new MatchNode[] {
                            node(MatchKind.PACKAGE, "com.qinggan.systemservice", null),
                            node(MatchKind.PROCESS, "com.qinggan.systemservice", null),
                            node(MatchKind.RUNTIME_FACT, "vehicle", vehicle),
                            node(MatchKind.CLASS, "com.qinggan.canbus.CanBusManager", null),
                            node(MatchKind.CLASS, "com.qinggan.canbus.CanBusListener", null),
                            node(MatchKind.SERVICE, "fixture-service", null),
                            field(state, value),
                            new MatchNode(
                                    MatchKind.STATIC_FIELD,
                                    new MatchNode[0],
                                    "fixture",
                                    "IVI_SOC_FORCEEVMODE",
                                    "I",
                                    null,
                                    null,
                                    null,
                                    null)
                        },
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);
        return new AgentContractDefinition(
                "vehicle-drive-forced-ev",
                id,
                match,
                new SemanticDefinition[] {
                    semantic("forced-ev", "drive-mode", 5), semantic("electric", "drive-mode", 2),
                    semantic("lifecycle-reset", "acc-status", 0),
                            semantic("lifecycle-resumed", "acc-status", 2),
                    semantic("transport-down", "transport", false),
                            semantic("transport-up", "transport", true)
                },
                new ReadDefinition[] {
                    read("drive-mode", ReadKind.PROVIDER, ValueType.INTEGER),
                    read("acc-status", ReadKind.PROVIDER, ValueType.INTEGER),
                    read("transport", ReadKind.STATIC_FIELD, ValueType.BOOLEAN)
                },
                new ActionDefinition[] {
                    new ActionDefinition(
                            "force-ev",
                            "fixture",
                            "receiver",
                            "()Ljava/lang/Object;",
                            "write",
                            "()I",
                            new ArgumentDefinition[0],
                            0)
                },
                new VerificationDefinition[] {
                    new VerificationDefinition("forced-ev-active", "drive-mode", "forced-ev", 1, 1)
                },
                new BindingDefinition[] {
                    new BindingDefinition("class", BindingKind.CLASS, "fixture", null, null, null),
                    new BindingDefinition(
                            "force-mode",
                            BindingKind.STATIC_CONSTANT,
                            "fixture",
                            "IVI_SOC_FORCEEVMODE",
                            "I",
                            5)
                });
    }

    private static SemanticDefinition semantic(String name, String read, Object value) {
        return new SemanticDefinition(name, read, new Object[] {value});
    }

    private static ReadDefinition read(String name, ReadKind kind, ValueType type) {
        return new ReadDefinition(
                name,
                kind,
                "fixture",
                name,
                "I",
                "content://fixture",
                new String[0],
                null,
                new String[0],
                "value",
                type,
                type == ValueType.BOOLEAN ? new Object[] {false, true} : new Object[] {0, 1, 2, 5},
                true,
                "content://fixture");
    }
}
