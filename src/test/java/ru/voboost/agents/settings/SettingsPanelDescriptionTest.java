package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentClusterProjectionFixture;
import ru.voboost.agents.AgentClusterState;
import ru.voboost.agents.AgentProfile;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Field;
import ru.voboost.ui.Panel;
import ru.voboost.ui.SectionSpec;

class SettingsPanelDescriptionTest {
    private static AgentProfile profile(boolean enabled) throws Exception {
        JSONObject root = new JSONObject(AgentClusterProjectionFixture.profile());
        JSONObject row = root.getJSONObject("profile").getJSONArray("entries").getJSONObject(0);
        row.remove("domain");
        row.put("id", "font-cyrillic");
        row.getJSONObject("values").put("enabled", enabled);
        AgentProfile profile = AgentProfile.fromConfirmedSnapshot(root.toString());
        assertNotNull(profile);
        return profile;
    }

    @Test
    void panelKeepsOnlyCatalogDescriptionWithoutClusterRuntimeStatus() throws Exception {
        AgentClusterProjectionFixture.reset();
        AgentProfile projection = profile(true);
        assertCatalogDescription(projection);
        assertTrue(
                AgentClusterState.publishSnapshot(
                        AgentClusterProjectionFixture.snapshotFor(
                                "font-cyrillic", 1, 1, 1, true, "applied")));
        assertEquals("applied", AgentClusterState.latest().row("font-cyrillic").state);
        assertCatalogDescription(projection);
        assertTrue(
                AgentClusterState.publishSnapshot(
                        AgentClusterProjectionFixture.snapshotFor(
                                "font-cyrillic", 2, 2, 1, true, "failed")));
        assertEquals("failed", AgentClusterState.latest().row("font-cyrillic").state);
        assertCatalogDescription(projection);
        AgentClusterProjectionFixture.reset();
    }

    private static void assertCatalogDescription(AgentProfile projection) {
        Panel panel =
                SettingsPanelSpec.panelFor(
                        SettingsPanelModel.fromProjection(projection), new SettingsUninstall());
        int count = 0;
        for (SectionSpec section : panel.sections()) {
            for (Field field : section.fields()) {
                if (field instanceof CheckboxSpec) {
                    CheckboxSpec checkbox = (CheckboxSpec) field;
                    count++;
                    assertEquals("font-cyrillic", checkbox.key());
                    assertTrue(checkbox.checked());
                    assertEquals(
                            projection.entry("font-cyrillic").description("en"),
                            checkbox.description().resolve("en"));
                    assertEquals(
                            projection.entry("font-cyrillic").description("ru"),
                            checkbox.description().resolve("ru"));
                    assertEquals(
                            projection.entry("font-cyrillic").description("zh"),
                            checkbox.description().resolve("zh"));
                }
            }
        }
        assertEquals(1, count);
    }
}
