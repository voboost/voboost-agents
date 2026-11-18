package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentProfile;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Field;
import ru.voboost.ui.Panel;
import ru.voboost.ui.SectionSpec;

final class SettingsSectionsTestUnit {
    private static final List<String> SYSTEM =
            Arrays.asList("settings-engineering-menu", "login-activation-skip");
    private static final List<String> MEDIA = Arrays.asList(
            "media-apps", "media-popup-external-apps", "steering-media-app-switcher", "steering-media-session");

    @AfterEach
    void reset() {
        SettingsMutations.clearForTest();
        AgentEvents.installNativeBridge(null);
    }

    @Test
    void mediaAndSystemImmediatelyPrecedeUninstallWithoutDuplicatingAgents() throws Exception {
        SettingsPanelModel model = model(Collections.<String>emptySet(), false);
        Panel panel = panel(model);
        assertEquals(Arrays.asList("startup", "vehicle", "interface", "unstable", "media", "system", "uninstall"), sectionKeys(panel));
        assertEquals(MEDIA, keys(section(panel, "media")));
        assertEquals(SYSTEM, keys(section(panel, "system")));
        assertEquals(Arrays.asList("launcher", "phone"), keys(section(panel, "interface")));
        Set<String> unique = new HashSet<>();
        for (SectionSpec section : panel.sections())
            for (Field field : section.fields())
                if (field instanceof CheckboxSpec) assertTrue(unique.add(((CheckboxSpec) field).key()));
        assertEquals(model.totalRows(), unique.size());
        for (String group : Arrays.asList("media", "system")) {
            assertNotNull(section(panel, group).headerCheckbox());
            assertFalse(section(panel, group).headerCheckbox().checked());
            for (String language : Arrays.asList("en", "ru", "zh"))
                assertFalse(section(panel, group).title().resolve(language).isEmpty());
        }
        assertEquals("Media", section(panel, "media").title().resolve("en"));
        assertEquals("System", section(panel, "system").title().resolve("en"));
    }

    @Test
    void groupChangesOnlyItsMembersAndPreservesPendingOffAfterFailure() throws Exception {
        for (String group : Arrays.asList("media", "system")) {
            for (boolean enabled : Arrays.asList(true, false)) {
                SettingsMutations.clearForTest();
                AgentEvents.installNativeBridge(null);
                List<String> members = group.equals("media") ? MEDIA : SYSTEM;
                SettingsPanelModel model = model(enabled ? Collections.<String>emptySet() : new HashSet<>(members), false);
                Panel panel = panel(model);
                List<String> sent = new ArrayList<>();
                AgentEvents.installNativeBridge(new AgentEvents.NativeBridge() {
                    @Override public void emit(long request, String source, String type, String payload) {
                        if ("checkbox".equals(type)) sent.add(payload);
                    }
                    @Override public String takeMutationAck(long request) { return null; }
                });
                toggle(section(panel, group).headerCheckbox(), enabled);
                List<String> expected = new ArrayList<>();
                for (String id : members) expected.add(id + ":" + enabled);
                assertEquals(expected, sent);
                CheckboxSpec pending = section(panel(model), group).headerCheckbox();
                assertEquals(enabled, pending.checked());
                assertFalse(pending.enabled());
            }
            SettingsMutations.clearForTest();
            AgentEvents.installNativeBridge(null);
            List<String> members = group.equals("media") ? MEDIA : SYSTEM;
            SettingsPanelModel model = model(new HashSet<>(members), false);
            panel(model);
            List<Long> tokens = new ArrayList<>();
            for (String id : members) tokens.add(SettingsMutations.PENDING_ROW.begin(id, "checkbox/" + id + ":false"));
            for (long token : tokens) SettingsMutations.PENDING_ROW.complete(token, true);
            CheckboxSpec header = section(panel(model), group).headerCheckbox();
            assertFalse(header.checked());
            assertTrue(header.enabled());
        }
    }

    @Test
    void confirmedChoicesRemainAttachedToTheirAgentsAfterRebuildingThePanel() throws Exception {
        Set<String> enabled = new HashSet<>(Arrays.asList("media-apps", "login-activation-skip", "phone"));
        for (int count = 0; count < 2; count++) {
            Panel panel = panel(model(enabled, false));
            for (SectionSpec section : panel.sections())
                for (Field field : section.fields())
                    if (field instanceof CheckboxSpec) assertEquals(enabled.contains(((CheckboxSpec) field).key()), ((CheckboxSpec) field).checked());
            assertTrue(section(panel, "media").headerCheckbox().checked());
            assertTrue(section(panel, "system").headerCheckbox().checked());
        }
    }

    @Test
    void musicLightingBelongsToMediaOnlyWhenTheProjectionProvidesIt() throws Exception {
        List<String> expected = new ArrayList<>(MEDIA);
        expected.add("vehicle-lighting-rhythm-external-media");
        assertEquals(expected, keys(section(panel(model(Collections.<String>emptySet(), true)), "media")));
        assertEquals(MEDIA, keys(section(panel(model(Collections.<String>emptySet(), false)), "media")));
    }

    @Test
    void emptySectionsAreOmitted() throws Exception {
        JSONArray entries = new JSONArray().put(entry("launcher", "interface", false, 0));
        Panel panel = panel(fromEntries(entries));
        assertEquals(Arrays.asList("startup", "interface", "uninstall"), sectionKeys(panel));
    }

    private static SettingsPanelModel model(Set<String> enabled, boolean lighting) throws Exception {
        JSONArray entries = new JSONArray();
        for (String id : SYSTEM) entries.put(entry(id, "interface", enabled.contains(id), entries.length()));
        for (String id : MEDIA) entries.put(entry(id, "interface", enabled.contains(id), entries.length()));
        if (lighting) entries.put(entry("vehicle-lighting-rhythm-external-media", "vehicle", false, entries.length()));
        entries.put(entry("launcher", "interface", enabled.contains("launcher"), entries.length()));
        entries.put(entry("phone", "interface", enabled.contains("phone"), entries.length()));
        entries.put(entry("vehicle-drive-forced-ev", "vehicle", false, entries.length()));
        entries.put(entry("other-agent", "diagnostic", false, entries.length()));
        return fromEntries(entries);
    }

    private static SettingsPanelModel fromEntries(JSONArray entries) throws Exception {
        JSONObject snapshot = new JSONObject().put("documentGeneration", 1).put("profile", new JSONObject().put("startup", "interface").put("entries", entries));
        return SettingsPanelModel.fromProjection(AgentProfile.fromConfirmedSnapshot(snapshot.toString()));
    }

    private static JSONObject entry(String id, String category, boolean enabled, int order) throws Exception {
        JSONObject text = new JSONObject().put("en", id).put("ru", id).put("zh", id);
        return new JSONObject().put("id", id).put("category", category).put("status", "stable").put("order", order)
                .put("applicability", "supported").put("title", text).put("description", text)
                .put("activation", new JSONObject().put("type", "checkbox").put("default", false))
                .put("disables", new JSONArray()).put("options", new JSONArray()).put("values", new JSONObject().put("enabled", enabled));
    }

    private static Panel panel(SettingsPanelModel model) { return SettingsPanelSpec.panelFor(model, new SettingsUninstall()); }
    private static SectionSpec section(Panel panel, String key) {
        for (SectionSpec section : panel.sections()) if (section.key().equals(key)) return section;
        throw new AssertionError("missing section " + key);
    }
    private static List<String> sectionKeys(Panel panel) {
        List<String> keys = new ArrayList<>();
        for (SectionSpec section : panel.sections()) keys.add(section.key());
        return keys;
    }
    private static List<String> keys(SectionSpec section) {
        List<String> keys = new ArrayList<>();
        for (Field field : section.fields()) keys.add(((CheckboxSpec) field).key());
        return keys;
    }
    @SuppressWarnings("unchecked")
    private static void toggle(CheckboxSpec header, boolean checked) throws Exception {
        Method method = CheckboxSpec.class.getDeclaredMethod("checkListener"); method.setAccessible(true);
        header.checked(checked);
        ((BiConsumer<CheckboxSpec, Boolean>) method.invoke(header)).accept(header, checked);
    }
}
