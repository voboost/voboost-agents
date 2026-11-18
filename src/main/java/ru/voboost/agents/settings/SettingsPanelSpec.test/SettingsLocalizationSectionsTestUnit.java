package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.BiConsumer;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    }

    @Test
    void sectionsFollowStartupAndContainEveryLocalizationAgentOnce() throws Exception {
        SettingsPanelModel model = model(new HashSet<String>());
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
    void savedChoicesExpandOnlyTheirOwnGroup() throws Exception {
        for (String selected : IDS) {
            SettingsMutations.clearForTest();
            Panel panel = panel(model(new HashSet<>(Arrays.asList(selected))));
            boolean english = selected.equals("i18n-en") || selected.equals("keyboard-en");
            assertEquals(english, section(panel, ENGLISH).headerCheckbox().checked());
            assertEquals(!english, section(panel, RUSSIAN).headerCheckbox().checked());
            for (String id : IDS) assertEquals(id.equals(selected), checkbox(panel, id).checked());
        }
    }

    @Test
    void groupToggleDispatchesOnlyChangedMembersThroughExistingMutations() throws Exception {
        for (String group : Arrays.asList(ENGLISH, RUSSIAN)) {
            for (boolean enabled : new boolean[] {true, false}) {
                SettingsMutations.clearForTest();
                AgentEvents.installNativeBridge(null);
                SettingsPanelModel model =
                        model(enabled ? new HashSet<String>() : new HashSet<>(IDS));
                CheckboxSpec header = section(panel(model), group).headerCheckbox();
                List<String> sent = new ArrayList<>();
                installBridge(sent);
                toggle(header, enabled);
                List<String> expected = new ArrayList<>();
                for (String id : keys(section(panel(model), group)))
                    expected.add(id + ":" + enabled);
                assertEquals(expected, sent);
                CheckboxSpec pending = section(panel(model), group).headerCheckbox();
                assertEquals(enabled, pending.checked());
                assertFalse(pending.enabled());
                String other = group.equals(ENGLISH) ? RUSSIAN : ENGLISH;
                assertEquals(!enabled, section(panel(model), other).headerCheckbox().checked());
            }
        }
    }

    @Test
    void failedGroupOffKeepsTheUserChoiceAfterBusyEnds() throws Exception {
        SettingsPanelModel model = model(new HashSet<>(IDS));
        panel(model);
        Map<String, Long> tokens = new LinkedHashMap<>();
        for (String id : Arrays.asList("i18n-ru", "keyboard-ru", "font-cyrillic"))
            tokens.put(id, SettingsMutations.PENDING_ROW.begin(id, "checkbox/" + id + ":false"));
        assertFalse(section(panel(model), RUSSIAN).headerCheckbox().checked());
        assertFalse(section(panel(model), RUSSIAN).headerCheckbox().enabled());
        for (long token : tokens.values()) SettingsMutations.PENDING_ROW.complete(token, true);
        CheckboxSpec header = section(panel(model), RUSSIAN).headerCheckbox();
        assertFalse(header.checked());
        assertTrue(header.enabled());
        assertTrue(section(panel(model), ENGLISH).headerCheckbox().checked());
    }

    @Test
    void keyboardConflictDoesNotDisableOtherMembersOfTheNeighboringGroup() throws Exception {
        SettingsPanelModel model = model(new HashSet<>(IDS));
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
    }

    @Test
    void groupEnablesImmediatelyExcludeOnlyTheOtherKeyboardInBothDirections() throws Exception {
        for (boolean english : Arrays.asList(true, false)) {
            SettingsMutations.clearForTest();
            SettingsPanelModel model = model(new HashSet<String>());
            installBridge(new ArrayList<String>());
            toggle(section(panel(model), english ? RUSSIAN : ENGLISH).headerCheckbox(), true);
            toggle(section(panel(model), english ? ENGLISH : RUSSIAN).headerCheckbox(), true);
            Panel result = panel(model);
            assertTrue(checkbox(result, english ? "keyboard-en" : "keyboard-ru").checked());
            assertFalse(checkbox(result, english ? "keyboard-ru" : "keyboard-en").checked());
            for (String id : Arrays.asList("i18n-en", "i18n-ru", "font-cyrillic"))
                assertTrue(checkbox(result, id).checked());
            assertTrue(section(result, ENGLISH).headerCheckbox().checked());
            assertTrue(section(result, RUSSIAN).headerCheckbox().checked());
        }
    }

    @Test
    void absentAgentsDoNotProducePlaceholderSections() throws Exception {
        JSONObject snapshot = snapshot(new HashSet<String>());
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

    private static void installBridge(final List<String> sent) {
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long request, String source, String type, String payload) {
                        if ("checkbox".equals(type)) sent.add(payload);
                    }

                    @Override
                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
    }

    @SuppressWarnings("unchecked")
    private static void toggle(CheckboxSpec header, boolean checked) throws Exception {
        Method method = CheckboxSpec.class.getDeclaredMethod("checkListener");
        method.setAccessible(true);
        header.checked(checked);
        ((BiConsumer<CheckboxSpec, Boolean>) method.invoke(header)).accept(header, checked);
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

    private static SettingsPanelModel model(Set<String> enabled) throws Exception {
        AgentProfile profile = AgentProfile.fromConfirmedSnapshot(snapshot(enabled).toString());
        AgentProfileState.publish(profile);
        return SettingsPanelModel.fromProjection(profile);
    }

    private static JSONObject snapshot(Set<String> enabled) throws Exception {
        JSONArray entries = new JSONArray();
        for (String id : IDS) entries.put(entry(id, enabled.contains(id), entries.length()));
        entries.put(entry("other-interface", false, entries.length()));
        JSONObject vehicle = entry("other-vehicle", false, entries.length());
        vehicle.put("category", "vehicle");
        entries.put(vehicle);
        return new JSONObject()
                .put("documentGeneration", 1)
                .put(
                        "profile",
                        new JSONObject().put("startup", "interface").put("entries", entries));
    }

    private static JSONObject entry(String id, boolean enabled, int order) throws Exception {
        JSONArray disables = new JSONArray();
        if ("keyboard-en".equals(id)) disables.put("keyboard-ru");
        if ("keyboard-ru".equals(id)) disables.put("keyboard-en");
        JSONObject text = new JSONObject().put("en", id).put("ru", id).put("zh", id);
        return new JSONObject()
                .put("id", id)
                .put("category", "interface")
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
