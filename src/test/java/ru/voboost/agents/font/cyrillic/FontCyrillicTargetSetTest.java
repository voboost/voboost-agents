package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class FontCyrillicTargetSetTest {
    private static final Set<String> EXACT_TARGETS =
            new LinkedHashSet<>(
                    Arrays.asList(
                            "com.huawei.hicar",
                            "com.pateo.vuivendor",
                            "com.pateonavi.naviapp",
                            "com.qinggan.app.calendar",
                            "com.qinggan.app.campmode",
                            "com.qinggan.app.ehandbook",
                            "com.qinggan.app.factorytest",
                            "com.qinggan.app.gallery",
                            "com.qinggan.app.hiboard",
                            "com.qinggan.app.islandapp",
                            "com.qinggan.app.launcher",
                            "com.qinggan.app.login",
                            "com.qinggan.app.messagecenter",
                            "com.qinggan.app.music",
                            "com.qinggan.app.netease",
                            "com.qinggan.app.qgime",
                            "com.qinggan.app.qgime.second",
                            "com.qinggan.app.qscene",
                            "com.qinggan.app.radio",
                            "com.qinggan.app.restmode",
                            "com.qinggan.app.setting",
                            "com.qinggan.app.settingnewwork",
                            "com.qinggan.app.thirdscreen",
                            "com.qinggan.app.vehicle",
                            "com.qinggan.app.vehicle.second",
                            "com.qinggan.app.vehiclesetting",
                            "com.qinggan.app.video",
                            "com.qinggan.bluetoothphone",
                            "com.qinggan.camera",
                            "com.qinggan.dvr",
                            "com.qinggan.instrumentcard",
                            "com.qinggan.media",
                            "com.qinggan.qingai.voiceclone",
                            "com.qinggan.quickapp",
                            "com.qinggan.remotedebug",
                            "com.qinggan.roa",
                            "com.qinggan.smartscene",
                            "com.qinggan.systempolicy",
                            "com.qinggan.systemui",
                            "com.qinggan.updateservice",
                            "com.qinggan.usersettingtracking",
                            "com.reachauto.clouddesk"));

    @Test
    void metadataAndGeneratedManifestPreserveExactAuditedProcessAuthority() throws Exception {
        metadataCarriesTheExactAuditedDefaultProcessSet();
        generatedSignedManifestPreservesEveryExactProcess();
        runtimeContractDoesNotDuplicateOrMixSignedProcessAuthority();
    }

    @Test
    void metadataCarriesTheExactAuditedDefaultProcessSet() throws Exception {
        JSONObject metadata = json(source("FontCyrillicAgent.json"));
        Set<String> actual = strings(metadata.getJSONArray("target"));

        assertEquals(42, actual.size());
        assertEquals(EXACT_TARGETS, actual);
        assertFalse(actual.contains("com.qinggan.app.driving"));
    }

    @Test
    void metadataCarriesTheExactChinaApplicabilityMatrix() throws Exception {
        JSONObject applicability =
                json(source("FontCyrillicAgent.json")).getJSONObject("applicability");

        assertEquals(set("8155", "nxp"), strings(applicability.getJSONArray("chip")));
        assertEquals(set("free", "dreamer"), strings(applicability.getJSONArray("vehicle")));
        assertEquals(set("9", "11"), strings(applicability.getJSONArray("android")));
        assertEquals(set("ev", "hybrid"), strings(applicability.getJSONArray("powertrain")));
        assertEquals(set("china"), strings(applicability.getJSONArray("market")));
    }

    @Test
    void generatedSignedManifestPreservesEveryExactProcess() throws Exception {
        Path manifest = projectRoot().resolve("build/agents.json");
        assertTrue(Files.isRegularFile(manifest), "generated signed-input manifest is required");
        JSONArray agents = json(manifest).getJSONArray("agents");
        JSONObject font = null;
        for (int index = 0; index < agents.length(); index++) {
            JSONObject candidate = agents.getJSONObject(index);
            if ("font-cyrillic".equals(candidate.getString("id"))) font = candidate;
        }
        assertTrue(font != null, "font-cyrillic manifest entry");
        Set<String> actual = new LinkedHashSet<>();
        JSONArray targets = font.getJSONArray("targets");
        int nativeTargets = 0;
        for (int index = 0; index < targets.length(); index++) {
            JSONObject target = targets.getJSONObject(index);
            assertEquals(false, target.getBoolean("boot"));
            if ("qnx".equals(target.getString("platform"))) {
                nativeTargets++;
                assertEquals("cluster", target.getString("domain"));
                assertEquals("gauge", target.getString("process"));
            } else {
                assertEquals("android", target.getString("platform"));
                actual.add(target.getString("process"));
            }
        }
        assertEquals(1, nativeTargets);
        assertEquals(EXACT_TARGETS, actual);
    }

    @Test
    void runtimeContractDoesNotDuplicateOrMixSignedProcessAuthority() throws Exception {
        assertContractHasNoTargetAuthority(
                "FontCyrillicContracts.json", "system-semibold-runtime-v1");
        assertContractHasNoTargetAuthority(
                "FontCyrillicOptionalOemContracts.json", "pateo-bold-text-view-v1");
    }

    private static void assertContractHasNoTargetAuthority(String name, String contractId)
            throws Exception {
        String contract = new String(Files.readAllBytes(source(name)), StandardCharsets.UTF_8);
        assertFalse(contract.contains("\"package\""), name);
        assertFalse(contract.contains("\"process\""), name);
        assertTrue(contract.contains("\"" + contractId + "\""), name);
    }

    private static Set<String> strings(JSONArray values) throws Exception {
        Set<String> result = new LinkedHashSet<>();
        for (int index = 0; index < values.length(); index++) {
            result.add(String.valueOf(values.get(index)));
        }
        return result;
    }

    private static Set<String> set(String... values) {
        return new LinkedHashSet<>(Arrays.asList(values));
    }

    private static JSONObject json(Path path) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
    }

    private static Path source(String name) {
        Path direct = Paths.get("src/main/java/ru/voboost/agents/font/cyrillic").resolve(name);
        return Files.isRegularFile(direct)
                ? direct
                : Paths.get("agents/src/main/java/ru/voboost/agents/font/cyrillic").resolve(name);
    }

    private static Path projectRoot() {
        return Paths.get("").toAbsolutePath();
    }
}
