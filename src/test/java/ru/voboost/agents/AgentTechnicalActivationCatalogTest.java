package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/**
 * Executor catalog contract: the family UI executor ships as catalog kind
 * "executor" in the release roster and the Settings target DEX, with no
 * activation/status (never a user checkbox row).
 */
final class AgentTechnicalActivationCatalogTest {
    private static final Path MANIFEST = Paths.get("build/agents.json");
    private static final Path DEX_DIR = Paths.get("build/agents-dex");

    @Test
    void executorShipsWithExactShape() throws Exception {
        JSONObject executor = agent("ui-qinggan");
        assertEquals("executor", executor.getString("kind"));
        assertFalse(executor.has("activation"), "executors carry no activation");
        assertFalse(executor.has("status"), "executors carry no status");
        JSONArray surfaces = executor.getJSONArray("surfaces");
        assertEquals(2, surfaces.length());
        assertEquals("settings", surfaces.getString(0));
        assertEquals("vehiclesetting", surfaces.getString(1));
    }

    @Test
    void executorLandsInTheSettingsTargetDex() throws Exception {
        JSONObject executor = agent("ui-qinggan");
        Set<String> files = new HashSet<>();
        Set<String> processes = new HashSet<>();
        JSONArray targets = executor.getJSONArray("targets");
        for (int index = 0; index < targets.length(); index++) {
            JSONObject target = targets.getJSONObject(index);
            processes.add(target.getString("process"));
            String file = target.getString("file");
            files.add(file);
            assertEquals("ru.voboost.ui.qinggan.QingganExecutor", target.getString("entryClass"));
            assertTrue(Files.isRegularFile(DEX_DIR.resolve(file)), file);
        }
        Set<String> expectedFiles = new HashSet<>();
        expectedFiles.add("agent-ui-qinggan.dex");
        assertEquals(expectedFiles, files);
        Set<String> expectedProcesses = new HashSet<>();
        expectedProcesses.add("com.qinggan.app.setting");
        expectedProcesses.add("com.qinggan.app.vehiclesetting");
        assertEquals(expectedProcesses, processes);
    }

    @Test
    void developmentOutingScreenHasAnExecutorInTheSameProcess() throws Exception {
        JSONArray entries = new JSONObject(readManifest()).getJSONArray("agents");
        JSONObject outing = null;
        for (int index = 0; index < entries.length(); index++) {
            JSONObject entry = entries.getJSONObject(index);
            if ("vehicle-drive-outing".equals(entry.getString("id"))) outing = entry;
        }
        // The stable release deliberately excludes this development candidate.
        if (outing == null) return;
        JSONArray executorTargets = agent("ui-qinggan").getJSONArray("targets");
        boolean materializerPresent = false;
        for (int index = 0; index < executorTargets.length(); index++) {
            if ("com.qinggan.app.vehiclesetting"
                    .equals(executorTargets.getJSONObject(index).getString("process"))) {
                materializerPresent = true;
            }
        }
        assertTrue(materializerPresent, "Outing publication requires its process-local executor");
    }

    @Test
    void executorIsInvisibleToTheCheckboxRoster() throws Exception {
        GeneratedAgentCatalog.Entry[] checkboxes = GeneratedAgentCatalog.CHECKBOXES;
        for (int index = 0; index < checkboxes.length; index++) {
            assertFalse("ui-qinggan".equals(checkboxes[index].id), checkboxes[index].id);
        }
        // The startup-gated Voboost tab customer keeps its config activation
        // untouched.
        JSONObject host = agent("settings");
        JSONObject activation = host.getJSONObject("activation");
        assertEquals("config", activation.getString("type"));
        assertEquals("voboost-startup", activation.getString("key"));
        assertEquals("interface", activation.getString("value"));
    }

    private static JSONObject agent(String id) throws IOException, JSONException {
        JSONObject document = new JSONObject(readManifest());
        JSONArray agents = document.getJSONArray("agents");
        for (int index = 0; index < agents.length(); index++) {
            JSONObject agent = agents.getJSONObject(index);
            if (id.equals(agent.getString("id"))) return agent;
        }
        throw new AssertionError("agent missing from release roster: " + id);
    }

    private static String readManifest() throws IOException {
        assertTrue(Files.isRegularFile(MANIFEST), MANIFEST.toString());
        return new String(Files.readAllBytes(MANIFEST), StandardCharsets.UTF_8);
    }

    private static Set<String> keys(JSONObject value) throws JSONException {
        Set<String> result = new HashSet<>();
        Iterator<String> iterator = value.keys();
        while (iterator.hasNext()) result.add(iterator.next());
        return result;
    }
}
