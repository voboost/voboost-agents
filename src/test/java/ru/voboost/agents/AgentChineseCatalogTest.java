package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class AgentChineseCatalogTest {
    @Test
    void allSevenMetadataMapsAndGeneratedCheckboxCaptionsRetainChinese() throws Exception {
        String[] files = {
            "settings/SettingsAgent.json",
            "font/cyrillic/FontCyrillicAgent.json",
            "keyboard/ru/KeyboardRuAgent.json",
            "keyboard/en/KeyboardEnAgent.json",
            "launcher/apps/LauncherAgent.json",
            "vehicle/drive/forcedev/VehicleDriveForcedEvAgent.json",
            "vehicle/drive/pedestrianwarning/VehicleDrivePedestrianWarningAgent.json"
        };
        for (String file : files) {
            JSONObject metadata =
                    new JSONObject(
                            new String(
                                    Files.readAllBytes(
                                            Paths.get("src/main/java/ru/voboost/agents/" + file)),
                                    StandardCharsets.UTF_8));
            for (String field : new String[] {"title", "description"}) {
                JSONObject values = metadata.getJSONObject(field);
                java.util.Set<String> keys = new HashSet<>();
                java.util.Iterator<String> iterator = values.keys();
                while (iterator.hasNext()) keys.add(iterator.next());
                assertEquals(new HashSet<>(Arrays.asList("en", "ru", "zh")), keys);
                for (String locale : new String[] {"en", "ru", "zh"}) {
                    String text = values.getString(locale);
                    assertFalse(text.trim().isEmpty());
                    assertTrue(text.getBytes(StandardCharsets.UTF_8).length <= 512);
                }
            }
        }
        for (GeneratedAgentCatalog.Entry entry : GeneratedAgentCatalog.CHECKBOXES) {
            assertNotNull(entry.title.get("zh"), entry.id);
            assertNotNull(entry.description.get("zh"), entry.id);
            assertFalse(entry.description.get("zh").equals(entry.description.get("en")), entry.id);
        }
    }
}
