package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashSet;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/**
 * The generated manifest is checked against release-profile.json (the source of
 * truth) instead of a hardcoded roster: adding or removing an agent must only
 * touch the profile and the catalog metadata, never this test.
 */
final class AgentGeneratedStableReleaseInventoryTest {
    @Test
    void manifestCatalogMatchesReleaseProfileAndExecutorsAreDeclared() throws Exception {
        Path root = Paths.get("").toAbsolutePath();
        JSONObject profile =
                new JSONObject(
                        new String(
                                Files.readAllBytes(root.resolve("release-profile.json")),
                                StandardCharsets.UTF_8));
        Set<String> profileIds = new LinkedHashSet<>();
        profileIds.addAll(toSet(profile.getJSONArray("stableAgents")));
        assertTrue(!profileIds.isEmpty(), "release profile must select agents");

        JSONObject manifest =
                new JSONObject(
                        new String(
                                Files.readAllBytes(root.resolve("build/agents.json")),
                                StandardCharsets.UTF_8));
        Set<String> catalogIds = new LinkedHashSet<>();
        Set<String> executorIds = new LinkedHashSet<>();
        Set<String> allIds = new LinkedHashSet<>();
        JSONArray agents = manifest.getJSONArray("agents");
        for (int index = 0; index < agents.length(); index++) {
            JSONObject agent = agents.getJSONObject(index);
            String id = agent.getString("id");
            assertTrue(allIds.add(id), "duplicate manifest agent " + id);
            if ("executor".equals(agent.optString("kind"))) {
                executorIds.add(id);
            } else {
                catalogIds.add(id);
            }
        }

        assertEquals(
                profileIds,
                catalogIds,
                "manifest catalog agents must be exactly the stable release-profile selection"
                        + " (unstableAgents ship only with the development set)");
        assertTrue(!executorIds.isEmpty(), "manifest must declare at least one executor");
    }

    private static Set<String> toSet(JSONArray array) throws Exception {
        Set<String> values = new LinkedHashSet<>();
        for (int index = 0; index < array.length(); index++) values.add(array.getString(index));
        return values;
    }
}
