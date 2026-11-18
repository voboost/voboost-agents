package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class DesiredAgentsDocumentParserTest {
    private static final String GENERATION = "generation";
    private static final String CATALOG = "catalog";
    private final Set<String> registered =
            new HashSet<>(Arrays.asList("first", "second", "settings"));

    @Test
    void parsesACompleteVersionedDocumentInOrder() {
        AgentPlanUpdate result =
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":7,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":["
                            + "{\"id\":\"first\",\"enabled\":true,\"config\":{\"enabled\":true}},"
                            + "{\"id\":\"second\",\"enabled\":true,\"config\":{}}]}");

        assertTrue(result instanceof AgentPlanUpdate.ValidDesiredAgents);
        AgentPlanUpdate.ValidDesiredAgents valid = (AgentPlanUpdate.ValidDesiredAgents) result;
        assertEquals(7, valid.documentGeneration());
        assertEquals(
                Arrays.asList("first", "second"),
                new java.util.ArrayList<>(valid.agents().keySet()));
    }

    @Test
    void parsesSettingsProjectionForSettingsProcess() {
        AgentPlanUpdate result =
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":9,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                            + "\"profile\":{\"startup\":\"interface\",\"entries\":["
                                + projectionEntry("first", 1, true)
                                + ","
                                + projectionEntry("second", 2, false)
                                + "]}}");
        assertTrue(result instanceof AgentPlanUpdate.ValidDesiredAgents);
        AgentProfile projection = ((AgentPlanUpdate.ValidDesiredAgents) result).profile();
        assertTrue(projection != null);
        assertEquals("interface", projection.startup());
        assertTrue(projection.enabled("first"));
        assertTrue(!projection.enabled("second"));
        assertTrue(!projection.enabled("absent-agent"));
    }

    @Test
    void rejectsInvalidSettingsProjection() {
        // Bad language enum.
        assertReason(projectionDocument("\"de\"", "\"interface\""), "invalid-settings-projection");
        // Missing startup.
        assertReason(projectionDocument("\"ru\"", null), "invalid-settings-projection");
        // Duplicate entry ids.
        assertReason(
                "{\"schemaVersion\":1,\"generationId\":\"generation\","
                    + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[],"
                    + "\"profile\":{\"startup\":\"hidden\",\"entries\":["
                        + projectionEntry("first", 1, true)
                        + ","
                        + projectionEntry("first", 2, false)
                        + "]}}",
                "invalid-settings-projection");
    }

    @Test
    void projectionOwnershipExactlyMatchesSettingsAgent() {
        assertReason(
                "{\"schemaVersion\":1,\"generationId\":\"generation\","
                    + "\"catalogSha256\":\"catalog\",\"documentGeneration\":10,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},"
                    + "\"uninstallCleanup\":false,\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}]}",
                "invalid-settings-projection-owner");
        assertReason(
                projectionDocument(null, "\"interface\""), "invalid-settings-projection-owner");
    }

    private static String projectionDocument(String language, String startup) {
        return "{\"schemaVersion\":1,\"generationId\":\"generation\","
                   + "\"catalogSha256\":\"catalog\",\"documentGeneration\":1,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[],"
                   + "\"profile\":{"
                + (language != null ? "\"language\":" + language + "," : "")
                + (startup != null ? "\"startup\":" + startup + "," : "")
                + "\"entries\":[]}}";
    }

    private static String projectionEntry(String id, int order, boolean enabled) {
        return "{\"id\":\""
                + id
                + "\",\"status\":\"stable\",\"category\":\"interface\",\"order\":"
                + order
                + ",\"applicability\":\"supported\","
                + "\"title\":{\"en\":\"Title\",\"ru\":\"Название\"},"
                + "\"description\":{\"en\":\"Description\",\"ru\":\"Описание\"},"
                + "\"activation\":{\"type\":\"checkbox\",\"default\":false},"
                + "\"disables\":[],\"options\":[],\"values\":{\"enabled\":"
                + enabled
                + "}}";
    }

    @Test
    void validEmptyIsNotAnInvalidCandidate() {
        AgentPlanUpdate result =
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\",\"documentGeneration\":8,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[]}");

        assertTrue(result instanceof AgentPlanUpdate.ValidDesiredAgents);
        assertTrue(((AgentPlanUpdate.ValidDesiredAgents) result).agents().isEmpty());
    }

    @Test
    void parsesKnownAndExplicitUnknownRuntimeFacts() {
        AgentPlanUpdate result =
                parse(
                        "{\"schemaVersion\":1,\"generationId\":\"generation\","
                            + "\"catalogSha256\":\"catalog\",\"documentGeneration\":8,"
                            + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},"
                            + "\"vehicle\":{\"unknown\":\"probe-unavailable\"},"
                            + "\"android\":{\"value\":11},"
                            + "\"powertrain\":{\"unknown\":\"conflicting-sources\"},"
                            + "\"market\":{\"value\":\"global\"}},\"uninstallCleanup\":false,\"agents\":[]}");

        assertTrue(result instanceof AgentPlanUpdate.ValidDesiredAgents);
        AgentRuntimeFacts facts = ((AgentPlanUpdate.ValidDesiredAgents) result).runtimeFacts();
        assertEquals("8155", facts.fact(AgentRuntimeFacts.Axis.CHIP).value());
        assertEquals(
                AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE,
                facts.fact(AgentRuntimeFacts.Axis.VEHICLE).unknownReason());
    }

    @Test
    void rejectsMissingExtraWrongTypedAndAmbiguousRuntimeFacts() {
        String base =
                "{\"schemaVersion\":1,\"generationId\":\"generation\","
                        + "\"catalogSha256\":\"catalog\",\"documentGeneration\":8,"
                        + "\"runtimeFacts\":%s,\"uninstallCleanup\":false,\"agents\":[]}";
        assertReason(String.format(base, "{}"), "invalid-runtime-facts");
        assertReason(
                String.format(
                        base,
                        "{\"chip\":{\"value\":\"8155\",\"unknown\":\"probe-unavailable\"},"
                            + "\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},"
                            + "\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}}"),
                "invalid-runtime-facts");
        assertReason(
                String.format(
                        base,
                        "{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                            + "\"android\":{\"value\":\"11\"},\"powertrain\":{\"value\":\"hybrid\"},"
                            + "\"market\":{\"value\":\"china\"}}"),
                "invalid-runtime-facts");
    }

    @Test
    void rejectsADesiredDocumentForAnotherResidentGeneration() {
        assertReason(
                "{\"schemaVersion\":1,\"generationId\":\"other\",\"catalogSha256\":\"catalog\",\"documentGeneration\":8,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[]}",
                "resident-generation-mismatch");
        assertReason(
                "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"other\",\"documentGeneration\":8,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[]}",
                "resident-generation-mismatch");
    }

    @Test
    void rejectsDuplicateFieldsIdsAndWrongConfigTypes() {
        assertReason(
                "{\"schemaVersion\":1,\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\",\"documentGeneration\":1,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[]}",
                "invalid-desired-document");
        assertReason(
                "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\",\"documentGeneration\":1,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":["
                    + "{\"id\":\"first\",\"enabled\":true,\"config\":{}},{\"id\":\"first\",\"enabled\":true,\"config\":{}}]}",
                "duplicate-agent-id");
        assertReason(
                "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\",\"documentGeneration\":1,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":["
                    + "{\"id\":\"first\",\"enabled\":true,\"config\":false}]}",
                "invalid-agent-config");
    }

    @Test
    void rejectsUnknownIdsFieldsSchemasAndNonIntegralGeneration() {
        assertReason(
                "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\",\"documentGeneration\":1,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":["
                    + "{\"id\":\"unknown\",\"enabled\":true,\"config\":{}}]}",
                "unknown-agent-id");
        assertReason(
                "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\",\"documentGeneration\":1,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[],\"extra\":true}",
                "invalid-desired-document-fields");
        assertReason(
                "{\"schemaVersion\":0,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\",\"documentGeneration\":1,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[]}",
                "unsupported-desired-document-schema");
        assertReason(
                "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\",\"documentGeneration\":1.0,\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":[]}",
                "invalid-document-generation");
    }

    @Test
    void malformedAndInvalidUtf8NeverBecomeEmptyDesiredState() {
        assertReason("not-json", "invalid-desired-document");
        AgentPlanUpdate invalid =
                AgentPlan.parse(
                        new byte[] {(byte) 0xc3, (byte) 0x28}, registered, GENERATION, CATALOG);
        assertTrue(invalid instanceof AgentPlanUpdate.InvalidDesiredAgents);
    }

    private AgentPlanUpdate parse(String json) {
        return AgentPlan.parse(
                json.getBytes(StandardCharsets.UTF_8), registered, GENERATION, CATALOG);
    }

    private void assertReason(String json, String reason) {
        AgentPlanUpdate result = parse(json);
        assertTrue(result instanceof AgentPlanUpdate.InvalidDesiredAgents);
        assertEquals(reason, ((AgentPlanUpdate.InvalidDesiredAgents) result).reason());
    }
}
