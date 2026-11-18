package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

final class AgentEntryAbiDigestTest {
    @Test
    void generatedManifestPinsTheExactPublishedAgentEntryAbiBytes() throws Exception {
        Path root = Paths.get("").toAbsolutePath();
        byte[] abi = Files.readAllBytes(root.resolve("src/main/resources/agent-entry-abi.json"));
        JSONObject manifest =
                new JSONObject(
                        new String(Files.readAllBytes(root.resolve("build/agents.json")), "UTF-8"));
        assertEquals(
                hex(MessageDigest.getInstance("SHA-256").digest(abi)),
                manifest.getJSONObject("agentEntryAbi").getString("sha256"));
    }

    private static String hex(byte[] bytes) {
        StringBuilder value = new StringBuilder(bytes.length * 2);
        for (byte item : bytes) value.append(String.format("%02x", item & 0xff));
        return value.toString();
    }
}
