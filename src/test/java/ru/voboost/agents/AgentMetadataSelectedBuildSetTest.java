package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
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
 * Selection invariants against release-profile.json (the source of truth): the
 * stable metadata and default executable roster match stableAgents; nonstable
 * source agents must be explicitly declared development candidates.
 */
class AgentMetadataSelectedBuildSetTest {
    @Test
    void defaultGeneratedRuntimeSetIsExactlyTheReleaseProfileSelection() throws Exception {
        Set<String> executable = new LinkedHashSet<>();
        Set<String> stable = new LinkedHashSet<>();
        Set<String> nonstable = new LinkedHashSet<>();
        collect(sourceRoot().toFile(), executable, stable, nonstable);
        Set<String> stableAndroid = new LinkedHashSet<>(stable);
        collect(Paths.get("src/main/cpp/agents").toFile(), executable, stable, nonstable);
        GeneratedAgentRegistry.registerAll();
        Set<String> generated = AgentRegistry.ids();

        JSONObject profile =
                new JSONObject(
                        new String(
                                Files.readAllBytes(Paths.get("release-profile.json")),
                                StandardCharsets.UTF_8));
        Set<String> profileStable = toSet(profile.getJSONArray("stableAgents"));
        Set<String> profileResident = new LinkedHashSet<>();
        profileResident.addAll(profileStable);
        Set<String> candidates = toSet(profile.getJSONArray("developmentCandidates"));
        profileResident.addAll(candidates);
        Set<String> overlap = new LinkedHashSet<>(profileStable);
        overlap.retainAll(candidates);
        assertTrue(overlap.isEmpty(), "stable and candidate IDs must be disjoint");
        assertTrue(
                candidates.containsAll(nonstable),
                "nonstable metadata must be explicitly declared");

        assertEquals(profileStable, stable, "metadata stable set does not match the profile");
        assertTrue(
                profileResident.containsAll(executable),
                "metadata executable roster contains undeclared agents");
        assertEquals(
                stableAndroid,
                generated,
                "default Android registry contains only the stable Java agents");
    }

    private static void collect(
            File directory, Set<String> executable, Set<String> stable, Set<String> nonstable)
            throws Exception {
        File[] children = directory.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                collect(child, executable, stable, nonstable);
            } else if (child.getName().endsWith("Agent.json")) {
                JSONObject metadata =
                        new JSONObject(
                                new String(
                                        Files.readAllBytes(child.toPath()),
                                        StandardCharsets.UTF_8));
                String status = metadata.getString("status");
                if (!"planned".equals(status)) executable.add(metadata.getString("id"));
                if ("stable".equals(status)) stable.add(metadata.getString("id"));
                else nonstable.add(metadata.getString("id"));
            }
        }
    }

    private static Set<String> toSet(JSONArray array) throws Exception {
        Set<String> values = new LinkedHashSet<>();
        for (int index = 0; index < array.length(); index++) values.add(array.getString(index));
        return values;
    }

    private static Path sourceRoot() {
        Path direct = Paths.get("src/main/java");
        return Files.isDirectory(direct) ? direct : Paths.get("agents/src/main/java");
    }
}
