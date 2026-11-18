package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class KeyboardContractCatalogTest {
    @Test
    void generatedCatalogSelectsOnlyTheTwoStructuralAbiFamilies() {
        assertEquals("keyboard-layout", KeyboardContracts.catalog().feature());
        assertEquals(
                Set.of(KeyboardContractRuntime.COMMON, KeyboardContractRuntime.LIFECYCLE),
                Set.copyOf(KeyboardContracts.contractIds()));
    }

    @Test
    void authoredContractHasNoFirmwareIdentityOrNumericResourceIds() throws Exception {
        Path source = Paths.get("src/main/java/ru/voboost/agents/keyboard/KeyboardContracts.json");
        if (!Files.isRegularFile(source)) source = Paths.get("agents").resolve(source);
        String raw = new String(Files.readAllBytes(source), StandardCharsets.US_ASCII);
        JSONObject root = new JSONObject(raw);
        assertFalse(
                raw.matches("(?s).*(sha256|versionName|versionCode|apkSha|0x7f[0-9a-fA-F]+).*"));
        JSONArray contracts = root.getJSONArray("contracts");
        assertEquals(2, contracts.length());
        assertTrue(raw.contains("skb_qwerty") || !raw.contains("R$xml"));
        assertFalse(raw.contains("mInputModeSwitcher"));
        assertFalse(raw.contains("mActivitys"));
        assertTrue(raw.contains("getInstance"));
    }
}
