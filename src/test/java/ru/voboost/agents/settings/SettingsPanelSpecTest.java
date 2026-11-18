package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentProfile;
import ru.voboost.ui.AgentUi;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Field;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.Registration;
import ru.voboost.ui.SectionSpec;
import ru.voboost.ui.State;

/**
 * The published Voboost tab Panel matches the confirmed settings model:
 * section structure per category, unique checkbox keys, Lang (ru+en) on every
 * string, radios reflecting the confirmed language/startup, and a valid ABI
 * publish of the mount.
 */
final class SettingsPanelSpecTest {

    @Test
    void uninstallDescriptionStaysFunctionalAcrossEveryOperationState() throws Exception {
        SettingsPanelModel model =
                SettingsPanelModel.fromProjection(
                        AgentProfile.fromConfirmedSnapshot(snapshot("en", "interface")));
        SettingsUninstall uninstall = new SettingsUninstall();
        for (String result :
                new String[] {"idle", "confirmed", "unavailable", "cancelled", "accepted"}) {
            if ("idle".equals(result)) uninstall.onClick();
            else uninstall.onResult(result);
            ButtonSpec button =
                    (ButtonSpec)
                            field(
                                    section(
                                            SettingsPanelSpec.panelFor(model, uninstall),
                                            "uninstall"),
                                    "uninstall");
            for (String language : new String[] {"en", "ru", "zh"})
                assertEquals(
                        ru.voboost.ui.UninstallCopy.description(language),
                        button.description().resolve(language));
        }
    }

    @Test
    void confirmedSelectionYieldsToNewerExternalPanelState() throws Exception {
        SettingsMutations.clearForTest();
        try {
            JSONObject initial = new JSONObject(snapshot("en", "interface"));
            SettingsPanelModel before =
                    SettingsPanelModel.fromProjection(
                            AgentProfile.fromConfirmedSnapshot(initial.toString()));
            long token = SettingsMutations.PENDING_ROW.begin("agent-a", "checkbox/agent-a:false");
            SettingsMutations.PENDING_ROW.complete(token, false);
            SettingsMutations.PENDING_ROW.observeSuccess("agent-a", false, 2);
            assertEquals(
                    false,
                    checkbox(SettingsPanelSpec.panelFor(before, new SettingsUninstall()), "agent-a")
                            .checked());
            initial.put("documentGeneration", 3);
            SettingsPanelModel external =
                    SettingsPanelModel.fromProjection(
                            AgentProfile.fromConfirmedSnapshot(initial.toString()));
            assertTrue(
                    checkbox(
                                    SettingsPanelSpec.panelFor(external, new SettingsUninstall()),
                                    "agent-a")
                            .checked());
        } finally {
            SettingsMutations.clearForTest();
        }
    }

    @Test
    void failureToastUsesTheCatalogTitleInsteadOfTheAgentId() throws Exception {
        ru.voboost.agents.AgentProfileState.publish(
                AgentProfile.fromConfirmedSnapshot(snapshot("en", "interface")));
        try {
            assertTrue(
                    SettingsMutationFailure.message(
                                    "en",
                                    "checkbox/agent-a:false",
                                    SettingsMutationFailure.Reason.TRANSPORT_UNAVAILABLE)
                            .startsWith("Voboost agent-a en: disable — "));
        } finally {
            ru.voboost.agents.AgentProfileState.clear();
        }
    }

    @Test
    void failedEnableAndDisableKeepTheUserChoiceAfterTheBusyFenceEnds() throws Exception {
        SettingsMutations.clearForTest();
        try {
            SettingsPanelModel model =
                    SettingsPanelModel.fromProjection(
                            AgentProfile.fromConfirmedSnapshot(snapshot("en", "interface")));
            for (String id : new String[] {"agent-a", "agent-b"}) {
                boolean requested = "agent-b".equals(id);
                long token =
                        SettingsMutations.PENDING_ROW.begin(id, "checkbox/" + id + ":" + requested);
                CheckboxSpec busy =
                        checkbox(SettingsPanelSpec.panelFor(model, new SettingsUninstall()), id);
                assertEquals(requested, busy.checked());
                assertEquals(false, busy.enabled());
                SettingsMutations.PENDING_ROW.complete(token, true);
                CheckboxSpec failed =
                        checkbox(SettingsPanelSpec.panelFor(model, new SettingsUninstall()), id);
                assertEquals(requested, failed.checked());
                assertTrue(failed.enabled());
            }
        } finally {
            SettingsMutations.clearForTest();
        }
    }

    private static CheckboxSpec checkbox(Panel panel, String id) {
        for (SectionSpec section : panel.sections()) {
            for (Field field : section.fields()) {
                if (field instanceof CheckboxSpec && id.equals(((CheckboxSpec) field).key()))
                    return (CheckboxSpec) field;
            }
        }
        throw new AssertionError("missing checkbox " + id);
    }

    @Test
    void failedMutationNeverReplacesSectionContent() throws Exception {
        SettingsMutations.clearForTest();
        SettingsPanelModel model =
                SettingsPanelModel.fromProjection(
                        AgentProfile.fromConfirmedSnapshot(snapshot("ru", "interface")));
        Panel before = SettingsPanelSpec.panelFor(model, new SettingsUninstall());
        long token =
                SettingsMutations.PENDING_ROW.begin(
                        "voboost-startup", "radio/voboost-startup:none");
        SettingsMutations.PENDING_ROW.complete(token, true);
        Panel after = SettingsPanelSpec.panelFor(model, new SettingsUninstall());
        assertEquals(before.sections().get(0).description(), after.sections().get(0).description());
        assertNull(after.sections().get(0).description());
        assertEquals(
                "interface", ((RadioSpec) field(after.sections().get(0), "startup")).selected());
        SettingsMutations.clearForTest();
    }

    @Test
    void radioUsesNextBootSelectionWithoutChangingEffectiveSession() throws Exception {
        JSONObject data = new JSONObject(snapshot("ru", "interface"));
        data.getJSONObject("profile").put("configuredStartup", "none");
        AgentProfile projection = AgentProfile.fromConfirmedSnapshot(data.toString());
        assertNotNull(projection);
        SettingsPanelModel model = SettingsPanelModel.fromProjection(projection);
        Panel panel = SettingsPanelSpec.panelFor(model, new SettingsUninstall());
        RadioSpec radio = (RadioSpec) field(panel.sections().get(0), "startup");
        assertEquals("none", model.startup());
        assertEquals("none", radio.selected());
        assertEquals("interface", projection.startup());
        assertEquals(
                SettingsMenuPolicy.startupDescription("none", "ru"),
                radio.description().resolve("ru"));
    }

    @Test
    void selectedModeDescriptionAndChineseCopyFollowTheConfirmedProjection() throws Exception {
        AgentProfile confirmed = AgentProfile.fromConfirmedSnapshot(snapshot("zh", "interface"));
        assertNotNull(confirmed);
        SettingsPanelModel model = SettingsPanelModel.fromProjection(confirmed);
        Panel panel = SettingsPanelSpec.panelFor(model, new SettingsUninstall());
        SectionSpec languageSection = panel.sections().get(0);
        assertEquals(1, languageSection.fields().size());
        RadioSpec startup = (RadioSpec) field(languageSection, "startup");
        assertEquals(
                SettingsMenuPolicy.startupDescription("interface", "zh"),
                startup.description().resolve("zh"));
        startup.selected("none");
        assertTrue(startup.description().resolve("zh").contains("voboost-installer"));
        assertEquals("interface", confirmed.startup());
        Panel rebuilt = SettingsPanelSpec.panelFor(model, new SettingsUninstall());
        RadioSpec restored = (RadioSpec) field(rebuilt.sections().get(0), "startup");
        assertEquals("interface", restored.selected());
        assertEquals(
                SettingsMenuPolicy.startupDescription("interface", "zh"),
                restored.description().resolve("zh"));
        for (String mode : new String[] {"none", "hidden", "interface"}) {
            AgentProfile accepted = AgentProfile.fromConfirmedSnapshot(snapshot("zh", mode));
            Panel acceptedPanel =
                    SettingsPanelSpec.panelFor(
                            SettingsPanelModel.fromProjection(accepted), new SettingsUninstall());
            RadioSpec selected = (RadioSpec) field(acceptedPanel.sections().get(0), "startup");
            for (String locale : new String[] {"en", "ru", "zh"}) {
                assertEquals(
                        SettingsMenuPolicy.startupDescription(mode, locale),
                        selected.description().resolve(locale));
            }
        }
        SectionSpec removal = panel.sections().get(panel.sections().size() - 1);
        assertEquals("卸载", removal.title().resolve("zh"));
        assertEquals("卸载", ((ButtonSpec) removal.fields().get(0)).label().resolve("zh"));
        assertTrue(
                ((ButtonSpec) removal.fields().get(0)).description().resolve("zh").contains("重启"));
    }

    @Test
    void panelMatchesConfirmedModel() throws Exception {
        AgentProfile projection = AgentProfile.fromConfirmedSnapshot(snapshot("ru", "interface"));
        assertNotNull(projection);
        SettingsPanelModel model = SettingsPanelModel.fromProjection(projection);
        assertTrue(model.isAvailable());

        Panel panel = SettingsPanelSpec.panelFor(model, new SettingsUninstall());
        assertNotNull(panel);
        List<SectionSpec> sections = panel.sections();
        // Confirmed structure: ONE first section titled with the version label
        // carrying the startup radio, then one section per agent
        // category (vehicle, interface; the unstable bucket is empty when
        // every row belongs to a named category).
        // Confirmed structure plus the anchored uninstall section last.
        assertEquals(4, sections.size());
        assertEquals("startup", sections.get(0).key());
        assertTrue(sections.get(0).title().raw().containsValue("Voboost 1.0.0-beta1"));
        assertEquals("vehicle", sections.get(1).key());
        assertEquals("interface", sections.get(2).key());
        assertEquals("uninstall", sections.get(3).key());

        assertEquals(1, sections.get(0).fields().size());
        assertEquals("startup", keyOf(sections.get(0).fields().get(0)));

        // Startup radio lives inside the first (version-titled) section:
        // none/hidden/interface, confirmed selection.
        RadioSpec startup = (RadioSpec) field(sections.get(0), "startup");
        assertNull(startup.title());
        assertTrue(startup.hasDescriptionBeside());
        assertEquals("Normal start", SettingsMenuPolicy.startupLabel(2, "en"));
        assertEquals("interface", startup.selected());
        assertEquals(3, startup.options().size());
        assertEquals("interface", startup.options().get(0));
        assertEquals("hidden", startup.options().get(1));
        assertEquals("none", startup.options().get(2));

        // Agent rows become checkbox rows: keys are agent ids, checked state
        // mirrors the confirmed projection, labels carry ru+en.
        CheckboxSpec interfaceRow = (CheckboxSpec) field(sections.get(2), "agent-a");
        assertTrue(interfaceRow.checked());
        assertBilingual(interfaceRow.label());
        assertBilingual(interfaceRow.description());
        CheckboxSpec vehicleRow = (CheckboxSpec) field(sections.get(1), "agent-b");
        assertTrue(!vehicleRow.checked());
        // Category wins over unstable status: agent-c is vehicle+unstable and
        // stays in the Vehicle section.
        CheckboxSpec outingRow = (CheckboxSpec) field(sections.get(1), "agent-c");
        assertTrue(outingRow.checked());

        // Every field key in the panel is unique within its section and every
        // checkbox label is present.
        Set<String> allCheckboxKeys = new HashSet<>();
        for (SectionSpec section : sections) {
            Set<String> keys = new HashSet<>();
            for (Field field : section.fields()) {
                assertTrue(keys.add(keyOf(field)), "duplicate field key: " + keyOf(field));
                if (field instanceof CheckboxSpec) {
                    assertTrue(allCheckboxKeys.add(((CheckboxSpec) field).key()));
                    assertNotNull(((CheckboxSpec) field).label());
                } else if (field instanceof ButtonSpec) {
                    assertNotNull(((ButtonSpec) field).label());
                }
            }
        }
        assertEquals(model.totalRows(), allCheckboxKeys.size());

        // The anchored uninstall section is last: the shared copy carries its
        // bilingual title, idle status description and action button.
        SectionSpec uninstall = sections.get(sections.size() - 1);
        assertEquals("uninstall", uninstall.key());
        assertEquals(ru.voboost.ui.UninstallCopy.group("ru"), uninstall.title().resolve("ru"));
        assertEquals(
                ru.voboost.ui.UninstallCopy.description("en"),
                ((ButtonSpec) uninstall.fields().get(0)).description().resolve("en"));
        ButtonSpec action = (ButtonSpec) field(uninstall, "uninstall");
        assertEquals(ru.voboost.ui.UninstallCopy.buttonText("ru"), action.label().resolve("ru"));

        // Unavailable model publishes nothing (no false defaults).
        assertNull(
                SettingsPanelSpec.panelFor(
                        SettingsPanelModel.unavailable(), new SettingsUninstall()));
    }

    @Test
    void panelPublishesAsValidatedTabMount() throws Exception {
        AgentProfile projection = AgentProfile.fromConfirmedSnapshot(snapshot("en", "hidden"));
        SettingsPanelModel model = SettingsPanelModel.fromProjection(projection);
        Panel panel = SettingsPanelSpec.panelFor(model, new SettingsUninstall());
        assertNotNull(panel);

        Registration registration =
                AgentUi.forOwner("settings")
                        .show("settings", "voboost")
                        .position(10)
                        .panel(panel)
                        .publish();
        try {
            Mount mount = null;
            for (Mount candidate : State.get().latest()) {
                if ("settings".equals(candidate.owner())
                        && "settings".equals(candidate.surface())
                        && "voboost".equals(candidate.tab())) {
                    mount = candidate;
                }
            }
            assertNotNull(mount);
            assertEquals(10, mount.position());
            assertTrue(mount.ownsTab());
            assertEquals(4, mount.panel().sections().size());
            RadioSpec startup = (RadioSpec) field(section(mount.panel(), "startup"), "startup");
            assertEquals("hidden", startup.selected());
        } finally {
            registration.close();
        }
        for (Mount candidate : State.get().latest()) {
            assertTrue(
                    !("settings".equals(candidate.owner()) && "voboost".equals(candidate.tab())));
        }
    }

    private static void assertBilingual(Lang value) {
        assertNotNull(value);
        assertTrue(value.raw().containsKey("ru"), "missing ru variant");
        assertTrue(value.raw().containsKey("en"), "missing en variant");
    }

    private static Field field(SectionSpec section, String key) {
        for (Field field : section.fields()) {
            if (key.equals(keyOf(field))) return field;
        }
        throw new AssertionError("field missing: " + key);
    }

    private static SectionSpec section(Panel panel, String key) {
        for (SectionSpec section : panel.sections()) {
            if (key.equals(section.key())) return section;
        }
        throw new AssertionError("section missing: " + key);
    }

    private static String keyOf(Field field) {
        if (field instanceof CheckboxSpec) return ((CheckboxSpec) field).key();
        if (field instanceof RadioSpec) return ((RadioSpec) field).key();
        if (field instanceof ButtonSpec) return ((ButtonSpec) field).key();
        throw new AssertionError("unexpected field type: " + field);
    }

    private static String snapshot(String language, String startup) throws JSONException {
        JSONObject document = new JSONObject();
        document.put("documentGeneration", 1);
        JSONObject projection = new JSONObject();
        projection.put("startup", startup);
        projection.put(
                "entries",
                new JSONArray()
                        .put(entry("agent-a", "stable", "interface", 0, true))
                        .put(entry("agent-b", "stable", "vehicle", 1, false))
                        .put(entry("agent-c", "unstable", "vehicle", 2, true)));
        document.put("profile", projection);
        return document.toString();
    }

    private static JSONObject entry(
            String id, String status, String category, int order, boolean enabled)
            throws JSONException {
        JSONObject value = new JSONObject();
        value.put("id", id);
        value.put("status", status);
        value.put("category", category);
        value.put("order", order);
        value.put("applicability", "supported");
        value.put("title", title("Voboost " + id + " ru", "Voboost " + id + " en"));
        value.put("description", title("Описание " + id, "Description " + id));
        value.put("activation", new JSONObject().put("type", "checkbox").put("default", enabled));
        value.put("disables", new JSONArray());
        value.put("options", new JSONArray());
        value.put("values", new JSONObject().put("enabled", enabled));
        return value;
    }

    private static JSONObject title(String ru, String en) throws JSONException {
        return new JSONObject().put("ru", ru).put("en", en);
    }
}
