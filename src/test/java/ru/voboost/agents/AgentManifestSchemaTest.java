package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AgentManifestSchemaTest {
    @BeforeAll
    static void registerGeneratedAgents() {
        GeneratedAgentRegistry.registerAll();
    }

    @Test
    void allCheckboxAgentsAreDisabledByDefault() throws Exception {
        Set<String> checked = new HashSet<>();
        JSONArray agents = manifest().getJSONArray("agents");
        for (int index = 0; index < agents.length(); index++) {
            JSONObject agent = agents.getJSONObject(index);
            JSONObject activation = agent.optJSONObject("activation");
            if (activation == null || !"checkbox".equals(activation.getString("type"))) continue;

            String id = agent.getString("id");
            assertEquals(Boolean.FALSE, activation.get("default"), id);
            checked.add(id);
        }
        assertTrue(checked.contains("vehicle-drive-pedestrian-warning"));
        assertTrue(checked.contains("vehicle-drive-forced-ev"));
    }

    @Test
    void manifestUsesVersionlessCoreAndTargetLevelModuleIdentity() throws Exception {
        JSONObject document = manifest();
        assertEquals(2, document.getInt("schemaVersion"));
        assertEquals(
                Set.of(
                        "schemaVersion",
                        "supportedAbis",
                        "agentEntryAbi",
                        "core",
                        "clusterRuntime",
                        "agents"),
                keys(document));
        JSONObject core = document.getJSONObject("core");
        assertEquals("agent-common.dex", core.getString("file"));
        assertArtifact(core);

        Set<String> ids = new HashSet<>();
        Set<String> catalogIds = new HashSet<>();
        Set<String> files = new HashSet<>();
        JSONArray agents = document.getJSONArray("agents");
        for (int index = 0; index < agents.length(); index++) {
            JSONObject agent = agents.getJSONObject(index);
            String id = agent.getString("id");
            assertTrue(ids.add(id), "duplicate logical agent " + id);
            boolean executor = "executor".equals(agent.optString("kind"));
            if (!executor) catalogIds.add(id);
            assertFalse(agent.has("file"), id + " file must be target-level");
            assertFalse(agent.has("entryClass"), id + " entryClass must be target-level");
            assertFalse(agent.has("requiresArtifacts"), id + " must not require a resource APK");
            JSONArray targets = agent.getJSONArray("targets");
            assertTrue(targets.length() > 0, id);
            Set<String> processes = new HashSet<>();
            String moduleFile = "agent-" + id + ".dex";
            assertTrue(files.add(moduleFile), "duplicate logical module DEX " + moduleFile);
            for (int targetIndex = 0; targetIndex < targets.length(); targetIndex++) {
                JSONObject target = targets.getJSONObject(targetIndex);
                if ("qnx".equals(target.getString("platform"))) {
                    assertEquals("font-cyrillic", id);
                    assertEquals("cluster", target.getString("domain"));
                    assertEquals("voboost-agent3-v1", target.getString("entryAbi"));
                    assertEquals("gauge", target.getString("process"));
                    assertFalse(target.has("entryClass"));
                    assertArtifact(target);
                    continue;
                }
                assertEquals("android", target.getString("domain"));
                assertEquals("android-java-v1", target.getString("entryAbi"));
                assertEquals(
                        Set.of(
                                "process",
                                "file",
                                "size",
                                "sha256",
                                "platform",
                                "domain",
                                "entryAbi",
                                "entryClass",
                                "boot"),
                        keys(target));
                assertTrue(processes.add(target.getString("process")), id);
                assertFalse(target.getBoolean("boot"));
                assertTrue(
                        executor
                                ? target.getString("entryClass").startsWith("ru.voboost.")
                                : target.getString("entryClass").startsWith("ru.voboost.agents."),
                        id);
                String file = target.getString("file");
                assertTrue(file.startsWith("agent-") && file.endsWith(".dex"), file);
                assertEquals(moduleFile, file, id + " targets must share one logical module DEX");
                assertArtifact(target);
            }
            if (!executor) assertEquals(AgentRegistry.processesFor(id), processes, id);
        }
        assertEquals(AgentRegistry.ids().size(), catalogIds.size());
        assertEquals(AgentRegistry.ids(), catalogIds);
    }

    @Test
    void multiTargetAgentsReuseOneExactDexIdentityAndRetainEveryFontProcess() throws Exception {
        JSONArray agents = manifest().getJSONArray("agents");
        boolean fontFound = false;
        int multiTargetAgents = 0;
        for (int index = 0; index < agents.length(); index++) {
            JSONObject agent = agents.getJSONObject(index);
            JSONArray targets = agent.getJSONArray("targets");
            if ("font-cyrillic".equals(agent.getString("id"))) {
                fontFound = true;
                assertEquals(43, targets.length(), "42 Android targets and one QNX target");
            }
            if (targets.length() < 2) continue;
            multiTargetAgents++;
            JSONObject first = targets.getJSONObject(0);
            for (int targetIndex = 1; targetIndex < targets.length(); targetIndex++) {
                JSONObject target = targets.getJSONObject(targetIndex);
                if (!"android".equals(target.getString("platform"))) continue;
                for (String field : Set.of("file", "size", "sha256", "entryClass")) {
                    assertEquals(
                            first.get(field),
                            target.get(field),
                            agent.getString("id") + "/" + field);
                }
            }
        }
        assertTrue(fontFound);
        assertTrue(multiTargetAgents > 0, "shared DEX regression requires multi-target metadata");
    }

    @Test
    void plannedAgentsAreAbsentFromCatalogAndDexClosure() throws Exception {
        String exact = new String(Files.readAllBytes(manifestPath()), StandardCharsets.UTF_8);
        assertTrue(exact.endsWith("\n"));
        assertFalse(exact.endsWith("\n\n"));
        assertFalse(exact.contains("\"status\":\"planned\""));
        assertFalse(exact.contains("voboost-ui"));
        assertFalse(exact.contains("bundleVersion"));
        String placement =
                new String(
                        Files.readAllBytes(Paths.get("build/agents-dex/descriptor-placement.tsv")),
                        StandardCharsets.UTF_8);
        // AgentEvents is now a resident helper (settings/logs/ui-qinggan); its
        // placement in target dexes is expected and verified by the reachability test.
        assertFalse(placement.contains("Lru/voboost/agents/AgentUnsupportedScaffoldState;"));
        assertFalse(
                placement.contains("agent-common.dex\tLru/voboost/agents/AgentBinaryPatchPlan;"));
        assertTrue(
                placement.contains(
                        "agent-font-cyrillic.dex" + "\tLru/voboost/agents/AgentBinaryPatchPlan;"));

        Set<String> declared = new HashSet<>();
        JSONObject document = new JSONObject(exact);
        declared.add(document.getJSONObject("core").getString("file"));
        JSONArray agents = document.getJSONArray("agents");
        for (int index = 0; index < agents.length(); index++) {
            JSONArray targets = agents.getJSONObject(index).getJSONArray("targets");
            for (int targetIndex = 0; targetIndex < targets.length(); targetIndex++) {
                JSONObject target = targets.getJSONObject(targetIndex);
                if ("android".equals(target.getString("platform")))
                    declared.add(target.getString("file"));
            }
        }
        Set<String> actual = new HashSet<>();
        try (java.nio.file.DirectoryStream<Path> entries =
                Files.newDirectoryStream(Paths.get("build/agents-dex"), "*.dex")) {
            for (Path path : entries) actual.add(path.getFileName().toString());
        }
        assertEquals(declared, actual);
    }

    private static void assertArtifact(JSONObject artifact) throws Exception {
        assertTrue(artifact.getLong("size") > 0);
        assertTrue(artifact.getString("sha256").matches("[0-9a-f]{64}"));
        String name = artifact.getString("file");
        Path file =
                Paths.get(
                                name.endsWith(".so")
                                        ? System.getProperty(
                                                "clusterNativeDirectory", "build/cluster/product")
                                        : "build/agents-dex")
                        .resolve(name);
        assertEquals(Files.size(file), artifact.getLong("size"));
        assertEquals(
                hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file))),
                artifact.getString("sha256"));
    }

    private static JSONObject manifest() throws Exception {
        return new JSONObject(
                new String(Files.readAllBytes(manifestPath()), StandardCharsets.UTF_8));
    }

    private static Path manifestPath() {
        return Paths.get("build/agents.json");
    }

    private static Set<String> keys(JSONObject object) {
        Set<String> result = new HashSet<>();
        JSONArray names = object.names();
        for (int index = 0; names != null && index < names.length(); index++) {
            result.add(names.optString(index));
        }
        return result;
    }

    private static String hex(byte[] bytes) {
        StringBuilder value = new StringBuilder(bytes.length * 2);
        for (byte item : bytes) value.append(String.format("%02x", item & 0xff));
        return value.toString();
    }
}
