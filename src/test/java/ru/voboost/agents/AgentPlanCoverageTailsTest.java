package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** JVM coverage tails for AgentPlan: every remaining fail-closed branch and edge. */
class AgentPlanCoverageTailsTest {
    private static final String GENERATION = "generation";
    private static final String CATALOG = "catalog";
    private static final String RUNTIME_FACTS =
            "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                    + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                    + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}}";
    private final Set<String> registered =
            new HashSet<>(Arrays.asList("first", "second", "settings"));

    @Test
    void rejectsNullBytesBeforeAnyDecode() {
        AgentPlanUpdate result = AgentPlan.parse(null, registered, GENERATION, CATALOG);
        assertInvalid(result, "desired-document-read-failed");
    }

    @Test
    void rejectsDocumentsBeyondTheSizeBound() {
        StringBuilder oversized = new StringBuilder("{\"uninstallCleanup\":false,\"agents\":[]");
        while (oversized.length() < AgentPlan.MAX_DOCUMENT_BYTES + 1) {
            oversized.append(",\"padding\":\"");
            for (int i = 0; i < 64; i++) oversized.append('x');
            oversized.append('"');
        }
        oversized.append('}');
        assertInvalid(
                AgentPlan.parse(
                        oversized.toString().getBytes(StandardCharsets.UTF_8),
                        registered,
                        GENERATION,
                        CATALOG),
                "desired-document-too-large");
    }

    @Test
    void rejectsADoublePrecisionDocumentGeneration() {
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1.0,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-document-generation");
    }

    @Test
    void rejectsFragmentRuntimeFactsBranchesAndUnknownEnumValues() {
        // Not a JSONObject.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + "\"runtimeFacts\":[],\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        // One axis value is not an object.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":\"8155\",\"vehicle\":{\"value\":\"free\"},"
                            + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                            + "\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        // Unknown reason value on the unknown branch.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"unknown\":\"bogus\"},"
                            + "\"vehicle\":{\"unknown\":\"probe-unavailable\"},"
                            + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                            + "\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        // Unknown reason is not a String.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"unknown\":7},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},"
                            + "\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        // A known fact with a fragment value for each typed axis.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155x\"},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},"
                            + "\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                            + "\"vehicle\":{\"value\":\"bmw\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},"
                            + "\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":8},"
                            + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},"
                            + "\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"diesel\"},\"market\":{\"value\":\"china\"}},"
                            + "\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"ru\"}},"
                            + "\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        // An axis whose field set is neither {unknown} nor {value}.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\",\"extra\":1},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},"
                            + "\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
    }

    @Test
    void rejectsFragmentAgentEntriesAndConfig() {
        // Entry is not a JSONObject.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[true]}"),
                "invalid-agent-entry");
        // Missing the enabled:true marker.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"first\",\"enabled\":false,\"config\":{}}]}"),
                "invalid-agent-enabled");
        // A config larger than the bounded cap.
        StringBuilder bigConfig = new StringBuilder();
        while (bigConfig.length() < AgentPlan.MAX_AGENT_CONFIG_BYTES + 1) {
            bigConfig
                    .append("\"k")
                    .append(bigConfig.length())
                    .append("\":\"")
                    .append(bigConfig.length())
                    .append("\",");
        }
        String configJson = "{" + bigConfig.toString().replaceAll(",$", "") + "}";
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"first\",\"enabled\":true,\"config\":"
                                + configJson
                                + "}]}"),
                "agent-config-too-large");
    }

    @Test
    void rejectsFragmentProjections() {
        // profile is JSON null: no projection.
        AgentPlanUpdate result =
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[],\"profile\":null}");
        assertTrue(result instanceof AgentPlanUpdate.ValidDesiredAgents);
        assertNull(((AgentPlanUpdate.ValidDesiredAgents) result).profile());
        // Agent-entry field set is not the exact ENTRY_FIELDS.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"first\",\"enabled\":true,\"config\":{},"
                                + "\"extra\":1}]}"),
                "invalid-agent-entry-fields");
        // Projection "entries" is not a JSONArray.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                                + "\"profile\":{\"startup\":\"interface\",\"entries\":{}}}"),
                "invalid-settings-projection");
        // More than 256 projection entries.
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 257; i++) {
            if (i > 0) many.append(',');
            many.append("{\"id\":\"id-")
                    .append(i)
                    .append(
                            "\",\"values\":{\"enabled\":true},"
                                + "\"status\":\"stable\",\"category\":\"interface\",\"order\":1,"
                                + "\"applicability\":\"supported\","
                                + "\"title\":{\"en\":\"T\",\"ru\":\"T\"},"
                                + "\"description\":{\"en\":\"D\",\"ru\":\"D\"},"
                                + "\"activation\":{\"type\":\"checkbox\",\"default\":false},"
                                + "\"disables\":[],\"options\":[]}");
        }
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                                + "\"profile\":{\"startup\":\"interface\",\"entries\":["
                                + many
                                + "]}}"),
                "invalid-settings-projection");
        // Entry is not a JSONObject.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                                + "\"profile\":{\"startup\":\"interface\",\"entries\":[42]}}"),
                "invalid-settings-projection");
        // A projection entry that is not a JSONObject inside entries.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                                + "\"profile\":{\"startup\":\"interface\",\"entries\":[true]}}"),
                "invalid-settings-projection");
        // A projection entry with a non-boolean or non-object values.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                                + "\"profile\":{\"startup\":\"interface\","
                                + "\"entries\":[{\"id\":\"x\",\"values\":{\"enabled\":\"yes\"}}]}}"),
                "invalid-settings-projection");
    }

    @Test
    void rejectsTheEmptyProfileEntryIdAndANonObjectValuesBag() {
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                                + "\"profile\":{\"startup\":\"interface\","
                                + "\"entries\":[{\"id\":\"\",\"values\":{\"enabled\":true}}]}}"),
                "invalid-settings-projection");
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                                + "\"profile\":{\"startup\":\"interface\","
                                + "\"entries\":[{\"id\":\"x\",\"values\":5}]}}"),
                "invalid-settings-projection");
    }

    @Test
    void rejectsAnIncompleteRuntimeFactsAddressableByEveryPath() {
        // Every axis must be present; a missing axis is rejected by the exact key set.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"hybrid\"}},\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        // A known fact with a fragment value for the two remaining typed axes.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"gas\"},\"market\":{\"value\":\"china\"}},"
                            + "\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"europe\"}},"
                            + "\"uninstallCleanup\":false,\"agents\":[]}"),
                "invalid-runtime-facts");
    }

    @Test
    void rejectsASchemaTypeThatIsNotAnInteger() {
        assertInvalid(
                parse(
                        "{\"schemaVersion\":\"1\",\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[]}"),
                "unsupported-desired-document-schema");
    }

    @Test
    void validPlanPopulatesTheOrderedAgentConfigs() {
        AgentPlanUpdate result =
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":11,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":["
                                + "{\"id\":\"first\",\"enabled\":true,\"config\":{\"x\":1}},"
                                + "{\"id\":\"second\",\"enabled\":true,\"config\":{}}]}");
        assertTrue(result instanceof AgentPlanUpdate.ValidDesiredAgents);
        AgentPlanUpdate.ValidDesiredAgents valid = (AgentPlanUpdate.ValidDesiredAgents) result;
        assertEquals(
                Arrays.asList("first", "second"),
                new java.util.ArrayList<>(valid.agents().keySet()));
        assertTrue(valid.agents().get("first").enabled());
        assertEquals("{\"x\":1}", valid.agents().get("first").raw());
    }

    @Test
    void rejectsTheRemainingFailClosedTails() {
        // agents is not a JSONArray.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":{}}"),
                "invalid-desired-agents");
        // Agent entry id is present but empty.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"\",\"enabled\":true,\"config\":{}}]}"),
                "invalid-agent-id");
        // Projection value is not a JSONObject.
        assertInvalid(
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                                + "\"profile\":\"not-an-object\"}"),
                "invalid-settings-projection");
    }

    @Test
    void rejectsALongDocumentGenerationThatStillParsesExactly() {
        // org.json decodes 7777777777 as Long; exactLong must accept it verbatim.
        AgentPlanUpdate result =
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                                + "\"catalogSha256\":\"catalog\",\"documentGeneration\":7777777777,"
                                + RUNTIME_FACTS
                                + ",\"uninstallCleanup\":false,\"agents\":[]}");
        assertTrue(result instanceof AgentPlanUpdate.ValidDesiredAgents);
        assertEquals(
                Long.valueOf(7777777777L),
                ((AgentPlanUpdate.ValidDesiredAgents) result).documentGeneration());
    }

    @Test
    void hashingProducesANonEmptyIdentityForValidBytes() {
        assertTrue(AgentPlan.sha256("hello".getBytes(StandardCharsets.UTF_8)).length() > 0);
    }

    private AgentPlanUpdate parse(String json) {
        return AgentPlan.parse(
                json.getBytes(StandardCharsets.UTF_8), registered, GENERATION, CATALOG);
    }

    private static void assertInvalid(AgentPlanUpdate result, String reason) {
        assertTrue(result instanceof AgentPlanUpdate.InvalidDesiredAgents);
        assertEquals(reason, ((AgentPlanUpdate.InvalidDesiredAgents) result).reason());
    }
}
