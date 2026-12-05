package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Field;
import ru.voboost.ui.Panel;
import ru.voboost.ui.SectionSpec;

final class SettingsLocalizationSectionsTestUnit {
    private static final String ENGLISH = "english-localization";
    private static final String RUSSIAN = "russian-localization";
    private static final List<String> IDS =
            Arrays.asList("i18n-en", "keyboard-en", "i18n-ru", "keyboard-ru", "font-cyrillic");

    @AfterEach
    void reset() {
        SettingsMutations.clearForTest();
        AgentEvents.installNativeBridge(null);
        AgentProfileState.clear();
    }

    @Test
    void sectionsFollowStartupAndContainEveryLocalizationAgentOnce() throws Exception {
        SettingsPanelModel model = model(Collections.emptySet(), Collections.emptySet());
        Panel panel = panel(model);
        List<String> sections = new ArrayList<>();
        Set<String> fields = new HashSet<>();
        for (SectionSpec section : panel.sections()) {
            sections.add(section.key());
            for (Field field : section.fields()) {
                if (field instanceof CheckboxSpec)
                    assertTrue(fields.add(((CheckboxSpec) field).key()));
            }
        }
        assertEquals(
                Arrays.asList("startup", ENGLISH, RUSSIAN, "vehicle", "interface", "uninstall"),
                sections);
        assertEquals(Arrays.asList("i18n-en", "keyboard-en"), keys(section(panel, ENGLISH)));
        assertEquals(
                Arrays.asList("i18n-ru", "keyboard-ru", "font-cyrillic"),
                keys(section(panel, RUSSIAN)));
        assertEquals(Arrays.asList("other-interface"), keys(section(panel, "interface")));
        assertEquals(model.totalRows(), fields.size());
        assertEquals("English localization", section(panel, ENGLISH).title().resolve("en"));
        assertEquals("Russian localization", section(panel, RUSSIAN).title().resolve("en"));
        for (String group : Arrays.asList(ENGLISH, RUSSIAN)) {
            assertFalse(section(panel, group).headerCheckbox().checked());
            for (String language : Arrays.asList("en", "ru", "zh"))
                assertFalse(section(panel, group).title().resolve(language).isEmpty());
        }
    }

    @Test
    void individualSelectionsDoNotOpenLocalizationSections() throws Exception {
        for (String selected : IDS) {
            Panel panel = panel(model(Collections.singleton(selected), Collections.emptySet()));
            assertFalse(section(panel, ENGLISH).headerCheckbox().checked());
            assertFalse(section(panel, RUSSIAN).headerCheckbox().checked());
            for (String id : IDS) assertEquals(id.equals(selected), checkbox(panel, id).checked());
        }
    }

    @Test
    void keyboardConflictDoesNotDisableOtherMembersOfTheNeighboringGroup() throws Exception {
        SettingsPanelModel model =
                model(new HashSet<>(IDS), new HashSet<>(Arrays.asList(ENGLISH, RUSSIAN)));
        panel(model);
        long token =
                SettingsMutations.PENDING_ROW.begin("keyboard-en", "checkbox/keyboard-en:true");
        assertTrue(SettingsMutations.PENDING_ROW.saved(token, "keyboard-en", 2, true));
        SettingsMutations.PENDING_ROW.supersedeConflictingChoices(
                token, 2, Arrays.asList("keyboard-ru"));
        Panel panel = panel(model);
        assertFalse(checkbox(panel, "keyboard-ru").checked());
        assertTrue(checkbox(panel, "i18n-ru").checked());
        assertTrue(checkbox(panel, "font-cyrillic").checked());
        assertTrue(section(panel, RUSSIAN).headerCheckbox().checked());
        assertTrue(section(panel, ENGLISH).headerCheckbox().checked());
    }

    @Test
    void absentAgentsDoNotProducePlaceholderSections() throws Exception {
        JSONObject snapshot = snapshot(Collections.emptySet(), Collections.emptySet());
        JSONArray entries = new JSONArray().put(entry("other-interface", false, 0));
        snapshot.getJSONObject("profile").put("entries", entries);
        SettingsPanelModel model =
                SettingsPanelModel.fromProjection(
                        AgentProfile.fromConfirmedSnapshot(snapshot.toString()));
        assertTrue(model.englishRows().isEmpty());
        assertTrue(model.russianRows().isEmpty());
        List<String> sections = new ArrayList<>();
        for (SectionSpec section : panel(model).sections()) sections.add(section.key());
        assertEquals(Arrays.asList("startup", "interface", "uninstall"), sections);
    }

    private static Panel panel(SettingsPanelModel model) {
        return SettingsPanelSpec.panelFor(model, new SettingsUninstall());
    }

    private static SectionSpec section(Panel panel, String key) {
        for (SectionSpec section : panel.sections()) if (key.equals(section.key())) return section;
        throw new AssertionError("missing section " + key);
    }

    private static CheckboxSpec checkbox(Panel panel, String id) {
        for (SectionSpec section : panel.sections())
            for (Field field : section.fields())
                if (field instanceof CheckboxSpec && id.equals(((CheckboxSpec) field).key()))
                    return (CheckboxSpec) field;
        throw new AssertionError("missing checkbox " + id);
    }

    private static List<String> keys(SectionSpec section) {
        List<String> ids = new ArrayList<>();
        for (Field field : section.fields()) ids.add(((CheckboxSpec) field).key());
        return ids;
    }

    private static SettingsPanelModel model(Set<String> enabled, Set<String> opened)
            throws Exception {
        AgentProfile profile =
                AgentProfile.fromConfirmedSnapshot(snapshot(enabled, opened).toString());
        AgentProfileState.publish(profile);
        return SettingsPanelModel.fromProjection(profile);
    }

    private static JSONObject snapshot(Set<String> enabled, Set<String> opened) throws Exception {
        JSONArray entries = new JSONArray();
        for (String id : IDS) entries.put(entry(id, enabled.contains(id), entries.length()));
        entries.put(entry("other-interface", false, entries.length()));
        JSONObject vehicle = entry("other-vehicle", false, entries.length());
        vehicle.put("category", "vehicle").put("group", "vehicle");
        entries.put(vehicle);
        JSONObject groups = new JSONObject();
        for (String group :
                Arrays.asList(
                        ENGLISH, RUSSIAN, "vehicle", "interface", "cluster", "media", "system", "unstable")) {
            groups.put(group, opened.contains(group));
        }
        return new JSONObject()
                .put("documentGeneration", 1)
                .put(
                        "profile",
                        new JSONObject()
                                .put("startup", "interface")
                                .put("groups", groups)
                                .put("entries", entries));
    }

    private static JSONObject entry(String id, boolean enabled, int order) throws Exception {
        JSONArray disables = new JSONArray();
        if ("keyboard-en".equals(id)) disables.put("keyboard-ru");
        if ("keyboard-ru".equals(id)) disables.put("keyboard-en");
        String group = "interface";
        if (Arrays.asList("i18n-en", "keyboard-en").contains(id)) group = ENGLISH;
        if (Arrays.asList("i18n-ru", "keyboard-ru", "font-cyrillic").contains(id)) group = RUSSIAN;
        JSONObject text = new JSONObject().put("en", id).put("ru", id).put("zh", id);
        return new JSONObject()
                .put("id", id)
                .put("category", "interface")
                .put("group", group)
                .put("status", "stable")
                .put("order", order)
                .put("applicability", "supported")
                .put("title", text)
                .put("description", text)
                .put("activation", new JSONObject().put("type", "checkbox").put("default", false))
                .put("disables", disables)
                .put("options", new JSONArray())
                .put("values", new JSONObject().put("enabled", enabled));
    }
}
