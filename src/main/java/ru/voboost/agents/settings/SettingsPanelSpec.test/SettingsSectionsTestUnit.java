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
    private static final List<String> GROUPS =
            Arrays.asList(
                    "english-localization",
                    "russian-localization",
                    "vehicle",
                    "interface",
                    "cluster",
                    "unstable",
                    "media",
                    "system");
    private static final List<String> SYSTEM =
            Arrays.asList("settings-engineering-menu", "login-activation-skip");
    private static final List<String> MEDIA =
            Arrays.asList(
                    "media-apps",
                    "media-popup-external-apps",
                    "steering-media-app-switcher",
                    "steering-media-session");
    private static final List<String> VEHICLE =
            Collections.singletonList("vehicle-drive-forced-ev");
    private static final List<String> INTERFACE = Arrays.asList("launcher", "phone");
    private static final String MINIMALIST = "cluster-theme-minimalist";

    @AfterEach
    void reset() {
        SettingsMutations.clearForTest();
        AgentEvents.installNativeBridge(null);
    }

    @Test
    void mediaAndSystemImmediatelyPrecedeUninstallWithoutDuplicatingAgents() throws Exception {
        SettingsPanelModel model = model(Collections.<String>emptySet(), false);
        Panel panel = panel(model);
        List<String> expectedSections = new ArrayList<>();
        expectedSections.add("startup");
        expectedSections.addAll(GROUPS);
        expectedSections.add("uninstall");
        assertEquals(expectedSections, sectionKeys(panel));
        assertEquals(MEDIA, keys(section(panel, "media")));
        assertEquals(SYSTEM, keys(section(panel, "system")));
        assertEquals(INTERFACE, keys(section(panel, "interface")));
        assertEquals(VEHICLE, keys(section(panel, "vehicle")));
        assertEquals(Collections.singletonList(MINIMALIST), keys(section(panel, "cluster")));
        Set<String> unique = new HashSet<>();
        for (SectionSpec section : panel.sections())
            for (Field field : section.fields())
                if (field instanceof CheckboxSpec)
                    assertTrue(unique.add(((CheckboxSpec) field).key()));
        assertEquals(model.totalRows(), unique.size());
        assertChoices(Collections.emptySet(), panel);
        for (String group : GROUPS) {
            assertNotNull(section(panel, group).headerCheckbox());
            assertFalse(section(panel, group).headerCheckbox().checked());
            for (String language : Arrays.asList("en", "ru", "zh"))
                assertFalse(section(panel, group).title().resolve(language).isEmpty());
        }
        assertEquals("Media", section(panel, "media").title().resolve("en"));
        assertEquals("Cluster", section(panel, "cluster").title().resolve("en"));
        assertEquals("System", section(panel, "system").title().resolve("en"));
    }

    @Test
    void togglingEverySectionSubmitsOnlyItsOwnFlagWithoutChangingAnyMember() throws Exception {
        Set<String> selected =
                new HashSet<>(
                        Arrays.asList(
                                "i18n-en",
                                "keyboard-ru",
                                "vehicle-drive-forced-ev",
                                "phone",
                                MINIMALIST,
                                "media-apps"));
        for (String group : GROUPS) {
            for (boolean enabled : new boolean[] {true, false}) {
                SettingsMutations.clearForTest();
                AgentEvents.installNativeBridge(null);
                Set<String> opened =
                        enabled ? Collections.emptySet() : Collections.singleton(group);
                SettingsPanelModel model = model(selected, opened, false);
                List<String> sent = new ArrayList<>();
                List<Boolean> atDispatch = new ArrayList<>();
                List<Boolean> pending = new ArrayList<>();
                AgentEvents.installNativeBridge(
                        new AgentEvents.NativeBridge() {
                            @Override
                            public void emit(
                                    long request, String source, String type, String payload) {
                                if ("desired-read".equals(type)) return;
                                sent.add(type + "/" + payload);
                                atDispatch.add(
                                        section(panel(model), group).headerCheckbox().checked());
                            }

                            @Override
                            public String takeMutationAck(long request) {
                                return null;
                            }
                        });
                SettingsMutations.Listener listener =
                        new SettingsMutations.Listener() {
                            @Override
                            public void onMutationTerminal() {}

                            @Override
                            public void onMutationPending() {
                                CheckboxSpec header = section(panel(model), group).headerCheckbox();
                                assertFalse(header.enabled());
                                pending.add(header.checked());
                            }
                        };
                SettingsMutations.addTerminalListener(listener);
                try {
                    CheckboxSpec header = section(panel(model), group).headerCheckbox();
                    assertEquals(!enabled, header.checked());
                    toggle(header, enabled);
                    assertEquals(
                            Collections.singletonList("group/groups/" + group + ":" + enabled),
                            sent);
                    assertEquals(Collections.singletonList(enabled), atDispatch);
                    assertEquals(Collections.singletonList(enabled), pending);
                    Panel updated = panel(model);
                    assertChoices(selected, updated);
                    for (String other : GROUPS) {
                        assertEquals(
                                group.equals(other) && enabled,
                                section(updated, other).headerCheckbox().checked(),
                                other);
                    }
                } finally {
                    SettingsMutations.removeTerminalListener(listener);
                }
            }
        }
    }

    @Test
    void aStaleSnapshotAndFailedSaveKeepTheUserSelectionOnTheExistingHeader() throws Exception {
        for (String group : GROUPS) {
            SettingsMutations.clearForTest();
            String row = "groups/" + group;
            SettingsPanelModel confirmed =
                    model(Collections.emptySet(), Collections.singleton(group), false);
            long token = SettingsMutations.PENDING_ROW.begin(row, "group/" + row + ":false");
            CheckboxSpec pending = section(panel(confirmed), group).headerCheckbox();
            assertFalse(pending.checked());
            assertFalse(pending.enabled());
            SettingsMutations.PENDING_ROW.complete(token, true);
            Panel updated = panel(confirmed);
            assertTrue(section(updated, group).headerCheckbox().enabled());
            for (String other : GROUPS) {
                assertFalse(section(updated, other).headerCheckbox().checked(), other);
            }
        }
    }

    @Test
    void turningASectionOffAndOnKeepsTheSavedOnAndOffMembers() throws Exception {
        Set<String> enabled =
                new HashSet<>(Arrays.asList("media-apps", "login-activation-skip", "phone"));
        Set<String> opened = new HashSet<>(Arrays.asList("media", "system", "interface"));
        assertChoices(enabled, panel(model(enabled, opened, false)));
        opened.remove("interface");
        Panel off = panel(model(enabled, opened, false));
        assertFalse(section(off, "interface").headerCheckbox().checked());
        assertChoices(enabled, off);
        opened.add("interface");
        Panel on = panel(model(enabled, opened, false));
        assertTrue(section(on, "interface").headerCheckbox().checked());
        assertChoices(enabled, on);
    }

    private static void assertChoices(Set<String> selected, Panel panel) {
        for (SectionSpec section : panel.sections()) {
            for (Field field : section.fields()) {
                if (field instanceof CheckboxSpec) {
                    CheckboxSpec checkbox = (CheckboxSpec) field;
                    assertEquals(
                            selected.contains(checkbox.key()), checkbox.checked(), checkbox.key());
                }
            }
        }
    }

    @Test
    void musicLightingBelongsToMediaOnlyWhenTheProjectionProvidesIt() throws Exception {
        List<String> expected = new ArrayList<>(MEDIA);
        expected.add("vehicle-lighting-rhythm-external-media");
        assertEquals(
                expected,
                keys(section(panel(model(Collections.<String>emptySet(), true)), "media")));
        assertEquals(
                MEDIA, keys(section(panel(model(Collections.<String>emptySet(), false)), "media")));
    }

    @Test
    void emptySectionsAreOmitted() throws Exception {
        JSONArray entries = new JSONArray().put(entry("launcher", "interface", false, 0));
        Panel panel = panel(fromEntries(entries));
        assertEquals(Arrays.asList("startup", "interface", "uninstall"), sectionKeys(panel));
    }

    @Test
    void existingProfileWithoutClusterStillRendersItsSections() throws Exception {
        JSONArray entries = new JSONArray().put(entry("launcher", "interface", false, 0));
        JSONObject snapshot = snapshot(entries, Collections.emptySet());
        snapshot.getJSONObject("profile").getJSONObject("groups").remove("cluster");
        AgentProfile parsed = AgentProfile.fromConfirmedSnapshot(snapshot.toString());
        assertNotNull(parsed);
        assertEquals(
                Arrays.asList("startup", "interface", "uninstall"),
                sectionKeys(panel(SettingsPanelModel.fromProjection(parsed))));
    }

    @Test
    void profileWithClusterAgentRequiresItsSectionFlag() throws Exception {
        JSONArray entries = new JSONArray().put(entry(MINIMALIST, "interface", false, 0));
        JSONObject snapshot = snapshot(entries, Collections.emptySet());
        snapshot.getJSONObject("profile").getJSONObject("groups").remove("cluster");
        assertNull(AgentProfile.fromConfirmedSnapshot(snapshot.toString()));
    }

    private static SettingsPanelModel model(Set<String> enabled, boolean lighting)
            throws Exception {
        return model(enabled, Collections.emptySet(), lighting);
    }

    private static SettingsPanelModel model(
            Set<String> enabled, Set<String> opened, boolean lighting) throws Exception {
        JSONArray entries = new JSONArray();
        for (String id :
                Arrays.asList("i18n-en", "keyboard-en", "i18n-ru", "keyboard-ru", "font-cyrillic"))
            entries.put(entry(id, "interface", enabled.contains(id), entries.length()));
        for (String id : SYSTEM)
            entries.put(entry(id, "interface", enabled.contains(id), entries.length()));
        for (String id : MEDIA)
            entries.put(entry(id, "interface", enabled.contains(id), entries.length()));
        if (lighting)
            entries.put(
                    entry(
                            "vehicle-lighting-rhythm-external-media",
                            "vehicle",
                            false,
                            entries.length()));
        entries.put(entry("launcher", "interface", enabled.contains("launcher"), entries.length()));
        entries.put(entry("phone", "interface", enabled.contains("phone"), entries.length()));
        for (String id : VEHICLE)
            entries.put(entry(id, "vehicle", enabled.contains(id), entries.length()));
        entries.put(entry(MINIMALIST, "interface", enabled.contains(MINIMALIST), entries.length()));
        entries.put(entry("other-agent", "diagnostic", false, entries.length()));
        return fromEntries(entries, opened);
    }

    private static SettingsPanelModel fromEntries(JSONArray entries) throws Exception {
        return fromEntries(entries, Collections.emptySet());
    }

    private static SettingsPanelModel fromEntries(JSONArray entries, Set<String> opened)
            throws Exception {
        AgentProfile parsed =
                AgentProfile.fromConfirmedSnapshot(snapshot(entries, opened).toString());
        assertNotNull(parsed, "Settings projection must accept the declared sections");
        return SettingsPanelModel.fromProjection(parsed);
    }

    private static JSONObject snapshot(JSONArray entries, Set<String> opened) throws Exception {
        JSONObject sections = new JSONObject();
        for (String group : GROUPS) sections.put(group, opened.contains(group));
        return new JSONObject()
                .put("documentGeneration", 1)
                .put(
                        "profile",
                        new JSONObject()
                                .put("startup", "interface")
                                .put("groups", sections)
                                .put("entries", entries));
    }

    private static JSONObject entry(String id, String category, boolean enabled, int order)
            throws Exception {
        JSONObject text = new JSONObject().put("en", id).put("ru", id).put("zh", id);
        String group = category;
        if (SYSTEM.contains(id)) group = "system";
        else if (MINIMALIST.equals(id)) group = "cluster";
        else if (MEDIA.contains(id) || id.equals("vehicle-lighting-rhythm-external-media"))
            group = "media";
        else if (id.equals("i18n-en") || id.equals("keyboard-en")) group = "english-localization";
        else if (id.equals("i18n-ru") || id.equals("keyboard-ru") || id.equals("font-cyrillic"))
            group = "russian-localization";
        else if (category.equals("diagnostic")) group = "unstable";
        return new JSONObject()
                .put("id", id)
                .put("category", category)
                .put("group", group)
                .put("status", "stable")
                .put("order", order)
                .put("applicability", "supported")
                .put("title", text)
                .put("description", text)
                .put("activation", new JSONObject().put("type", "checkbox").put("default", false))
                .put("disables", new JSONArray())
                .put("options", new JSONArray())
                .put("values", new JSONObject().put("enabled", enabled));
    }

    private static Panel panel(SettingsPanelModel model) {
        return SettingsPanelSpec.panelFor(model, new SettingsUninstall());
    }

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
        Method method = CheckboxSpec.class.getDeclaredMethod("checkListener");
        method.setAccessible(true);
        header.checked(checked);
        ((BiConsumer<CheckboxSpec, Boolean>) method.invoke(header)).accept(header, checked);
    }
}
