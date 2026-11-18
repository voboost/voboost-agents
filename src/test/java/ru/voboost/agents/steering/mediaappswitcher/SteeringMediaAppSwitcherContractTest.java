package ru.voboost.agents.steering.mediaappswitcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class SteeringMediaAppSwitcherContractTest {
    @Test
    void contractPinsStableNamedKeyManagerAbiWithoutArtifactIdentity() throws Exception {
        JSONObject source = readJson("SteeringMediaAppSwitcherContracts.json");
        assertEquals(1, source.getInt("schemaVersion"));
        assertEquals("steering-media-app-switcher", source.getString("feature"));
        JSONArray contracts = source.getJSONArray("contracts");
        assertEquals(1, contracts.length());
        assertEquals("qinggan-translator-sink-v1", contracts.getJSONObject(0).getString("id"));

        String all = contracts.toString();
        assertTrue(all.contains("com.qinggan.keymanager.service.sinks.TranslatorSink"));
        assertTrue(all.contains("com.qinggan.keymanager.service.engine.KeyManagerSink"));
        assertTrue(all.contains("translate"));
        assertTrue(all.contains("(Landroid/view/KeyEvent;)Ljava/util/List;"));
        assertTrue(all.contains("onKeyEvent"));
        assertTrue(all.contains("(Landroid/view/KeyEvent;)Z"));

        String lower = all.toLowerCase(Locale.ROOT);
        assertFalse(lower.contains("firmware"));
        assertFalse(lower.contains("version"));
        assertFalse(lower.contains("sha"));
        assertFalse(lower.contains("apk"));
    }

    @Test
    void productionSelectsTheContractBeforeSharedHookRegistration() throws Exception {
        String agent = read("SteeringMediaAppSwitcherAgent.java");
        String selector = read("SteeringMediaAppSwitcherContractSelector.java");
        assertTrue(selector.contains("SteeringMediaAppSwitcherContracts.catalog()"));
        assertTrue(
                agent.indexOf("new SteeringMediaAppSwitcherContractSelector().select")
                        < agent.indexOf("SteeringTranslatorSinkHookCoordinator.register"));
        assertTrue(agent.contains("SteeringMediaAppSwitcherPolicy.owns(raw, translated)"));
    }

    private static JSONObject readJson(String name) throws Exception {
        return new JSONObject(read(name));
    }

    private static String read(String name) throws Exception {
        Path path = Paths.get("src/main/java/ru/voboost/agents/steering/mediaappswitcher", name);
        if (!Files.isRegularFile(path)) path = Paths.get("agents").resolve(path);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
