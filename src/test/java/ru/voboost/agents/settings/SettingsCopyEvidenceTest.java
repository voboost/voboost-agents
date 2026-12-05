package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Map;
import java.util.TreeMap;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.GeneratedAgentCatalog;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.UninstallCopy;

/** Build-only copy expectations from production APIs, bound to exact current source and DEX bytes. */
final class SettingsCopyEvidenceTest {
    @Test
    void authoritativePublicCopyApisEmitAllThreeLocaleExpectations() throws Exception {
        JSONObject root =
                new JSONObject()
                        .put("schemaVersion", 4)
                        .put(
                                "authority",
                                "SettingsMenuPolicy, SettingsPanelSpec and UninstallCopy production"
                                        + " APIs");
        Map<String, String> sources = new TreeMap<>();
        try (java.util.stream.Stream<Path> paths = Files.walk(Paths.get("src/main/java"))) {
            java.util.Iterator<Path> iterator = paths.iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                if (!Files.isRegularFile(path)
                        || !(path.toString().endsWith(".java")
                                || path.toString().endsWith(".json"))) continue;
                sources.put(path.toString().replace('\\', '/'), sha(Files.readAllBytes(path)));
            }
        }
        StringBuilder material = new StringBuilder();
        for (Map.Entry<String, String> source : sources.entrySet())
            material.append(source.getKey()).append('\0').append(source.getValue()).append('\n');
        root.put(
                "productionSourceSha256",
                sha(material.toString().getBytes(StandardCharsets.UTF_8)));
        root.put("sourceFilesSha256", new JSONObject(sources));
        root.put("agentsManifestSha256", sha(Files.readAllBytes(Paths.get("build/agents.json"))));
        Map<String, String> dex = new TreeMap<>();
        try (java.nio.file.DirectoryStream<Path> paths =
                Files.newDirectoryStream(Paths.get("build/agents-dex"), "*.dex")) {
            for (Path path : paths)
                dex.put(path.getFileName().toString(), sha(Files.readAllBytes(path)));
        }
        assertTrue(dex.containsKey("agent-common.dex"));
        assertTrue(dex.containsKey("agent-ui-qinggan.dex"));
        assertTrue(dex.containsKey("agent-settings.dex"));
        root.put("dexSha256", new JSONObject(dex));
        JSONObject geometry = new JSONObject();
        Class<?> spacing = Class.forName("ru.voboost.ui.qinggan.ComponentSpacing");
        for (java.lang.reflect.Field field : spacing.getDeclaredFields()) {
            field.setAccessible(true);
            if (field.getType() == int.class && Modifier.isStatic(field.getModifiers()))
                geometry.put(field.getName(), field.getInt(null));
            if ("SOURCE_SHA256".equals(field.getName()))
                root.put("componentSpacingSha256", field.get(null));
        }
        java.util.Set<String> expectedGeometry =
                new java.util.TreeSet<>(
                        java.util.Arrays.asList(
                                "SECTION_TOP",
                                "SECTION_BOTTOM",
                                "SECTION_HEADER",
                                "SECTION_GAP",
                                "RADIO_TITLE_START",
                                "PANEL_BOTTOM",
                                "CHECKBOX_TOP",
                                "RADIO_TOP",
                                "RADIO_BOTTOM",
                                "BUTTON_TOP",
                                "BUTTON_BOTTOM",
                                "RADIO_DESCRIBED_BOTTOM",
                                "CHECKBOX_DESCRIPTION_BOTTOM",
                                "CHECKBOX_BOTTOM",
                                "RADIO_TITLE_GAP",
                                "RADIO_DESCRIPTION_TOP",
                                "RADIO_DESCRIPTION_BOTTOM",
                                "RADIO_DESCRIPTION_ABOVE_BOTTOM",
                                "RADIO_TITLE_TEXT",
                                "RADIO_TITLELESS_DESCRIPTION_TOP",
                                "RADIO_HEIGHT",
                                "RADIO_TEXT",
                                "RADIO_ITEM_PADDING",
                                "RADIO_ITEM_MIN_WIDTH",
                                "RADIO_DESCRIPTION_TEXT",
                                "BUTTON_DESCRIPTION_TEXT",
                                "BUTTON_DESCRIPTION_GAP",
                                "CHECKBOX_DESCRIPTION_GAP",
                                "CHECKBOX_CONTENT_TOP",
                                "CHECKBOX_HEIGHT",
                                "BUTTON_HEIGHT",
                                "BUTTON_HORIZONTAL_PADDING",
                                "BUTTON_DESCRIPTION_TOP",
                                "BUTTON_DESCRIPTION_BOTTOM"));
        java.util.Set<String> actualGeometry = new java.util.TreeSet<>();
        java.util.Iterator<String> geometryKeys = geometry.keys();
        while (geometryKeys.hasNext()) actualGeometry.add(geometryKeys.next());
        assertEquals(
                expectedGeometry,
                actualGeometry,
                "copy evidence must bind the complete known component geometry contract");
        assertEquals(
                0,
                geometry.getInt("RADIO_TITLELESS_DESCRIPTION_TOP"),
                "a description without a title must not add a second title gap to the section"
                        + " inset");
        assertEquals(
                37,
                geometry.getInt("RADIO_TITLE_GAP"),
                "a real title retains the component title-to-description gap");
        assertEquals(0, geometry.getInt("RADIO_DESCRIBED_BOTTOM"));
        assertEquals(42, geometry.getInt("RADIO_BOTTOM"));
        assertEquals(47, geometry.getInt("RADIO_DESCRIPTION_BOTTOM"));
        root.put("geometry", geometry);
        JSONObject languages = new JSONObject();
        for (String locale : new String[] {"en", "ru", "zh"}) {
            JSONArray catalogEntries = new JSONArray();
            for (GeneratedAgentCatalog.Entry source : GeneratedAgentCatalog.CHECKBOXES) {
                catalogEntries.put(
                        new JSONObject()
                                .put("id", source.id)
                                .put("status", source.status)
                                .put("category", source.category)
                                .put("order", catalogEntries.length())
                                .put("applicability", "supported")
                                .put("title", new JSONObject(source.title))
                                .put("description", new JSONObject(source.description))
                                .put(
                                        "activation",
                                        new JSONObject()
                                                .put("type", "checkbox")
                                                .put("default", true))
                                .put("disables", new JSONArray())
                                .put("options", new JSONArray())
                                .put("values", new JSONObject().put("enabled", true)));
            }
            AgentProfile profile =
                    AgentProfile.fromConfirmedSnapshot(
                            new JSONObject()
                                    .put("documentGeneration", 1)
                                    .put(
                                            "profile",
                                            new JSONObject()
                                                    .put("startup", "interface")
                                                    .put("entries", catalogEntries))
                                    .toString());
            assertNotNull(profile);
            Panel panel =
                    SettingsPanelSpec.panelFor(
                            SettingsPanelModel.fromProjection(profile), new SettingsUninstall());
            assertEquals(1, panel.sections().get(0).fields().size());
            RadioSpec startup = (RadioSpec) panel.sections().get(0).fields().get(0);
            assertNotNull(
                    startup.description(), "startup must retain its selected mode explanation");
            JSONObject copy =
                    new JSONObject()
                            .put("commonTitle", panel.sections().get(0).title().resolve(locale))
                            .put(
                                    "startupTitle",
                                    startup.title() == null ? "" : startup.title().resolve(locale))
                            .put("startup", options(startup, locale))
                            .put("interfaceGroup", SettingsMenuPolicy.interfaceGroup(locale))
                            .put("vehicleGroup", SettingsMenuPolicy.vehicleGroup(locale))
                            .put("unstableGroup", SettingsMenuPolicy.unstableGroup(locale));
            assertFalse(copy.has("language"));
            assertFalse(copy.has("languageTitle"));
            copy.put(
                    "errors",
                    new JSONObject()
                            .put(
                                    "unknownApplicabilityWarning",
                                    SettingsMenuPolicy.unknownApplicabilityWarning(locale))
                            .put(
                                    "mutationFailure",
                                    SettingsMutationFailure.message(
                                            locale,
                                            "radio/voboost-startup:none",
                                            SettingsMutationFailure.Reason.TRANSPORT_UNAVAILABLE)));
            JSONArray checkboxes = new JSONArray();
            for (int index = 0; index < SettingsMenuPolicy.checkboxRowCount(); index++) {
                checkboxes.put(
                        new JSONObject()
                                .put("id", SettingsMenuPolicy.checkboxRowId(index))
                                .put("title", SettingsMenuPolicy.checkboxTitle(index, locale))
                                .put(
                                        "description",
                                        SettingsMenuPolicy.checkboxDescription(index, locale)));
            }
            assertEquals(GeneratedAgentCatalog.CHECKBOXES.length, checkboxes.length());
            copy.put("checkboxes", checkboxes);
            copy.put("layoutTopology", topology(panel));
            Map<String, String> removal = new TreeMap<>();
            for (Method method : UninstallCopy.class.getDeclaredMethods()) {
                if (!Modifier.isPublic(method.getModifiers())
                        || !Modifier.isStatic(method.getModifiers())
                        || method.getReturnType() != String.class
                        || !java.util.Arrays.equals(
                                method.getParameterTypes(), new Class<?>[] {String.class}))
                    continue;
                removal.put(method.getName(), (String) method.invoke(null, locale));
            }
            assertEquals(8, removal.size());
            for (String value : removal.values()) assertFalse(value.isEmpty());
            copy.put("uninstall", new JSONObject(removal));
            languages.put(locale, copy);
        }
        assertEquals(3, languages.length());
        root.put("languages", languages);
        Path destination = Paths.get("build/evidence/settings-copy.json");
        Files.createDirectories(destination.getParent());
        Files.write(destination, (root.toString(2) + "\n").getBytes(StandardCharsets.UTF_8));
        assertEquals(
                3,
                new JSONObject(new String(Files.readAllBytes(destination), StandardCharsets.UTF_8))
                        .getJSONObject("languages")
                        .length());
    }

    private static JSONObject topology(Panel panel) throws Exception {
        JSONArray targets = new JSONArray();
        JSONArray sections = new JSONArray();
        JSONArray bodies = new JSONArray();
        JSONArray switches = new JSONArray();
        for (ru.voboost.ui.SectionSpec section : panel.sections()) {
            bodies.put(new JSONObject().put("key", section.key()).put("index", sections.length()));
            sections.put(section.key());
            if (section.title() != null)
                target(
                        targets,
                        "section." + section.key() + ".title",
                        section.key(),
                        "android.widget.TextView");
            if (section.description() != null)
                target(
                        targets,
                        "section." + section.key() + ".description",
                        section.key(),
                        "android.widget.TextView");
            for (ru.voboost.ui.Field field : section.fields()) {
                if (field instanceof RadioSpec) {
                    RadioSpec radio = (RadioSpec) field;
                    if (radio.title() != null)
                        target(
                                targets,
                                radio.key() + ".title",
                                radio.key(),
                                "android.widget.TextView");
                    if (radio.descriptionAbove() != null)
                        target(
                                targets,
                                radio.key() + ".descriptionAbove",
                                radio.key(),
                                "android.widget.TextView");
                    for (String option : radio.options())
                        target(
                                targets,
                                radio.key(),
                                option,
                                "com.pateo.material.widgets.BoldRadioButton");
                    if (radio.description() != null)
                        target(
                                targets,
                                radio.key() + ".description",
                                radio.key(),
                                "android.widget.TextView");
                } else if (field instanceof ru.voboost.ui.CheckboxSpec) {
                    ru.voboost.ui.CheckboxSpec box = (ru.voboost.ui.CheckboxSpec) field;
                    switches.put(
                            new JSONObject().put("key", box.key()).put("section", section.key()));
                    target(
                            targets,
                            "checkbox." + box.key() + ".title",
                            box.key(),
                            "android.widget.TextView");
                    if (box.description() != null)
                        target(
                                targets,
                                "checkbox." + box.key() + ".description",
                                box.key(),
                                "android.widget.TextView");
                } else if (field instanceof ru.voboost.ui.ButtonSpec) {
                    ru.voboost.ui.ButtonSpec button = (ru.voboost.ui.ButtonSpec) field;
                    target(
                            targets,
                            button.key() + ".action",
                            button.key(),
                            "android.widget.Button");
                    if (button.description() != null)
                        target(
                                targets,
                                button.key() + ".status",
                                "status",
                                "android.widget.TextView");
                }
            }
        }
        JSONArray dialog = new JSONArray();
        target(dialog, "dialog.confirm", "confirm", "com.pateo.material.widgets.BoldTextView");
        target(dialog, "dialog.cancel", "cancel", "com.pateo.material.widgets.BoldTextView");
        assertTrue(targets.length() > 8);
        return new JSONObject()
                .put("sections", sections)
                .put("panelTargets", targets)
                .put("dialogTargets", dialog)
                .put("sectionBodies", bodies)
                .put("checkboxSwitches", switches);
    }

    private static void target(JSONArray targets, String role, String value, String viewClass)
            throws Exception {
        targets.put(new JSONObject().put("role", role).put("value", value).put("class", viewClass));
    }

    private static JSONArray options(RadioSpec radio, String locale) throws Exception {
        JSONArray values = new JSONArray();
        String original = radio.selected();
        for (String value : radio.options()) {
            JSONObject option =
                    new JSONObject()
                            .put("value", value)
                            .put("label", radio.label(value).resolve(locale));
            if ("startup".equals(radio.key())) {
                radio.selected(value);
                option.put("description", radio.description().resolve(locale));
            }
            values.put(option);
        }
        radio.selected(original);
        return values;
    }

    private static String sha(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder hex = new StringBuilder();
        for (byte value : digest)
            hex.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        return hex.toString();
    }
}
