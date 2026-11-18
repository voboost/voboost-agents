package ru.voboost.agents.steering.mediasession;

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

class SteeringMediaSessionContractTest {
    @Test
    void contractPinsStableNamedAbiWithoutArtifactIdentity() throws Exception {
        JSONObject source = new JSONObject(read("SteeringMediaSessionContracts.json"));
        assertEquals(1, source.getInt("schemaVersion"));
        assertEquals("steering-media-session", source.getString("feature"));
        JSONArray contracts = source.getJSONArray("contracts");
        assertEquals(1, contracts.length());
        assertEquals(
                "qinggan-translator-sink-media-keys", contracts.getJSONObject(0).getString("id"));
        String all = contracts.toString();
        assertTrue(all.contains("com.qinggan.keymanager.service.sinks.TranslatorSink"));
        assertTrue(all.contains("(Landroid/view/KeyEvent;)Ljava/util/List;"));
        assertTrue(all.contains("(Landroid/view/KeyEvent;)Z"));
        String lower = all.toLowerCase(Locale.ROOT);
        assertFalse(lower.contains("firmware"));
        assertFalse(lower.contains("version"));
        assertFalse(lower.contains("sha"));
        assertFalse(lower.contains("apk"));
    }

    @Test
    void productionSelectsAndReleasesTheContract() throws Exception {
        String agent = read("SteeringMediaSessionAgent.java");
        assertTrue(
                agent.indexOf("new SteeringMediaSessionContractSelector().select")
                        < agent.indexOf("SteeringTranslatorSinkHookCoordinator.register"));
        assertTrue(agent.contains("current.close()"));
        assertTrue(agent.contains("translatorAdapter.adapt(raw, translated)"));
        assertTrue(agent.contains("playbackInfo.getAudioAttributes().getUsage()"));
    }

    private static String read(String name) throws Exception {
        Path path = Paths.get("src/main/java/ru/voboost/agents/steering/mediasession", name);
        if (!Files.isRegularFile(path)) path = Paths.get("agents").resolve(path);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
