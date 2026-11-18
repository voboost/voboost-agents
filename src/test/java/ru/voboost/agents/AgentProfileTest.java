package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AgentProfileTest {
    @Test
    void systemLanguageIsNotPersistedInTheProjection() throws Exception {
        org.json.JSONObject root =
                new org.json.JSONObject(
                        "{\"documentGeneration\":1,\"profile\":{\"startup\":\"interface\",\"entries\":[]}}");
        assertNotNull(AgentProfile.fromConfirmedSnapshot(root.toString()));
        root.getJSONObject("profile").put("language", "en");
        assertNull(AgentProfile.fromConfirmedSnapshot(root.toString()));
    }

    @Test
    void nextBootSelectionIsSeparateFromCurrentSessionAndStrictlyValidated() throws Exception {
        org.json.JSONObject data =
                new org.json.JSONObject(
                        "{\"documentGeneration\":1,\"profile\":{\"startup\":\"interface\",\"configuredStartup\":\"none\",\"entries\":["
                                + fullEntry("forced-ev", 1, "supported", true)
                                + "]}}");
        AgentProfile current = AgentProfile.fromConfirmedSnapshot(data.toString());
        assertNotNull(current);
        assertEquals("interface", current.startup());
        assertEquals("none", current.configuredStartup());
        AgentProfile rebound = AgentProfile.withAuthority(current, 2L, "rebound-session");
        assertEquals("interface", rebound.startup());
        assertEquals("none", rebound.configuredStartup());
        data.getJSONObject("profile").put("configuredStartup", "invalid");
        assertNull(AgentProfile.fromConfirmedSnapshot(data.toString()));
        data.getJSONObject("profile").put("configuredStartup", org.json.JSONObject.NULL);
        assertNull(AgentProfile.fromConfirmedSnapshot(data.toString()));
        data.getJSONObject("profile").remove("configuredStartup");
        AgentProfile legacy = AgentProfile.fromConfirmedSnapshot(data.toString());
        assertNotNull(legacy);
        assertEquals("interface", legacy.configuredStartup());
    }

    @Test
    void chineseProfileAcceptsLegacyFallbackAndNewLocaleMapsButRejectsUnknownShapes()
            throws Exception {
        String snapshot =
                "{\"documentGeneration\":1,\"profile\":{\"startup\":\"interface\",\"entries\":["
                        + fullEntry("keyboard-ru", 1, "supported", true)
                        + "]}}";
        AgentProfile legacy = AgentProfile.fromConfirmedSnapshot(snapshot);
        assertNotNull(legacy);
        assertEquals(
                legacy.entry("keyboard-ru").title("en"), legacy.entry("keyboard-ru").title("zh"));
        org.json.JSONObject data = new org.json.JSONObject(snapshot);
        org.json.JSONObject entry =
                data.getJSONObject("profile").getJSONArray("entries").getJSONObject(0);
        entry.getJSONObject("title").put("zh", "俄语键盘");
        entry.getJSONObject("description").put("zh", "使用俄语布局");
        AgentProfile translated = AgentProfile.fromConfirmedSnapshot(data.toString());
        assertNotNull(translated);
        assertEquals("俄语键盘", translated.entry("keyboard-ru").title("zh"));
        char[] characters = new char[170];
        java.util.Arrays.fill(characters, '中');
        String boundary = new String(characters) + "ab";
        entry.getJSONObject("title").put("zh", boundary);
        assertNotNull(AgentProfile.fromConfirmedSnapshot(data.toString()));
        entry.getJSONObject("title").put("zh", boundary + "c");
        assertNull(AgentProfile.fromConfirmedSnapshot(data.toString()));
        entry.getJSONObject("title").put("zh", org.json.JSONObject.NULL);
        assertNull(AgentProfile.fromConfirmedSnapshot(data.toString()));
        entry.getJSONObject("title").put("zh", "");
        assertNull(AgentProfile.fromConfirmedSnapshot(data.toString()));
        data.getJSONObject("profile").put("language", "zh");
        assertNull(AgentProfile.fromConfirmedSnapshot(data.toString()));
    }

    @Test
    void parsesFullRowsFromProjectionInsteadOfProcessLocalAgents() {
        AgentProfile projection =
                AgentProfile.fromConfirmedSnapshot(
                        "{\"schemaVersion\":1,\"documentGeneration\":4,"
                                + "\"agents\":[{\"id\":\"settings\",\"enabled\":true,"
                                + "\"config\":{}}],"
                                + "\"profile\":{"
                                + "\"startup\":\"hidden\",\"entries\":["
                                + fullEntry("forced-ev", 1, "supported", true)
                                + ","
                                + fullEntry("keyboard-ru", 2, "supported", false)
                                + "]}}");
        assertNotNull(projection);
        assertEquals("hidden", projection.startup());
        assertTrue(projection.enabled("forced-ev"));
        assertTrue(!projection.enabled("settings"));
        assertTrue(!projection.enabled("keyboard-ru"));
        assertTrue(!projection.enabled("absent"));
    }

    @Test
    void processLocalAgentsCannotSubstituteForMissingProjection() {
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"agents\":[{\"id\":\"a\",\"enabled\":true}]}"));
    }

    @Test
    void hostileDocumentsReturnNull() {
        assertNull(AgentProfile.fromConfirmedSnapshot(null));
        assertNull(AgentProfile.fromConfirmedSnapshot(""));
        assertNull(AgentProfile.fromConfirmedSnapshot("not json"));
        assertNull(AgentProfile.fromConfirmedSnapshot("{}"));
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"profile\":{"
                                + "\"startup\":\"hidden\",\"entries\":["
                                + fullEntry("a", 1, "supported", true)
                                + ","
                                + fullEntry("a", 2, "supported", false)
                                + "]}}"));
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"profile\":{"
                                + "\"startup\":\"hidden\",\"entries\":["
                                + "{\"id\":\"a\",\"values\":{\"enabled\":true}}]}}"));
    }

    @Test
    void preservesResidentRowsOrderAndUnknownApplicability() {
        AgentProfile projection =
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":5,\"profile\":{\"startup\":\"none\","
                                + "\"entries\":["
                                + fullEntry("keyboard-ru", 3, "unknown", false)
                                + ","
                                + fullEntry("font-cyrillic", 7, "supported", true)
                                + "]}}");

        assertNotNull(projection);
        assertEquals("keyboard-ru", projection.entries().get(0).id());
        assertEquals("font-cyrillic", projection.entries().get(1).id());
        assertTrue(projection.entry("keyboard-ru").applicabilityUnknown());
        assertEquals("Русская клавиатура", projection.entry("keyboard-ru").title("ru"));
        assertNull(projection.entry("unsupported"));
        assertNull(projection.entry("settings"));
    }

    @Test
    void parsesCatalogedEnumDefaultsCurrentValuesConflictsAndLocalization() {
        AgentProfile projection =
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":6,\"profile\":{\"startup\":\"interface\","
                                + "\"entries\":["
                                + typedEntry("vehicle-drive-outing", "previous")
                                + "]}}");

        assertNotNull(projection);
        AgentProfile.Entry entry = projection.entry("vehicle-drive-outing");
        assertEquals(1, entry.disables().size());
        assertEquals("vehicle-drive-forced-ev", entry.disables().get(0));
        assertEquals(1, entry.options().size());
        assertEquals("comfort", entry.options().get(0).defaultValue());
        assertEquals("previous", entry.optionValue("exit-target"));
        assertEquals("Предыдущий режим", entry.options().get(0).values().get(1).title("ru"));
    }

    @Test
    void unknownOptionTypesAndInvalidCurrentOrDefaultValuesFailClosed() {
        assertNull(
                parseTyped(
                        typedEntry("vehicle-drive-outing", "previous")
                                .replace("\"type\":\"enum\"", "\"type\":\"string\"")));
        assertNull(parseTyped(typedEntry("vehicle-drive-outing", "invalid")));
        assertNull(
                parseTyped(
                        typedEntry("vehicle-drive-outing", "previous")
                                .replace("\"default\":\"comfort\"", "\"default\":\"invalid\"")));
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"profile\":{"
                                + "\"startup\":\"interface\",\"entries\":["
                                + fullEntry("later", 7, "supported", false)
                                + ","
                                + fullEntry("earlier", 3, "supported", false)
                                + "]}}"));
    }

    @Test
    void technicalActivationCanNeverEnterTheUserRoster() {
        // A technical dependency (family UI executor) is activated by catalog
        // type, not by a user checkbox; a projection row carrying it is
        // rejected fail-closed, so technical agents stay invisible in Settings.
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":8,\"profile\":{"
                                + "\"startup\":\"interface\",\"entries\":["
                                + fullEntry("forced-ev", 1, "supported", true)
                                        .replace(
                                                "\"activation\":{\"type\":\"checkbox\",\"default\":false}",
                                                "\"activation\":{\"type\":\"technical\"}")
                                + "]}}"));
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":9,\"profile\":{"
                                + "\"startup\":\"interface\",\"entries\":["
                                + fullEntry("forced-ev", 1, "supported", true)
                                        .replace(
                                                "\"activation\":{\"type\":\"checkbox\",\"default\":false}",
                                                "\"activation\":{\"type\":\"config\",\"key\":\"k\",\"value\":\"v\"}")
                                + "]}}"));
    }

    private static String fullEntry(String id, int order, String applicability, boolean enabled) {
        return "{\"id\":\""
                + id
                + "\",\"status\":\"stable\",\"category\":\"interface\",\"order\":"
                + order
                + ",\"applicability\":\""
                + applicability
                + "\",\"title\":{\"en\":\"Russian keyboard\",\"ru\":\"Русская клавиатура\"},"
                + "\"description\":{\"en\":\"Description\",\"ru\":\"Описание\"},"
                + "\"activation\":{\"type\":\"checkbox\",\"default\":false},"
                + "\"disables\":[],\"options\":[],"
                + "\"values\":{\"enabled\":"
                + enabled
                + "}}";
    }

    private static AgentProfile parseTyped(String entry) {
        return AgentProfile.fromConfirmedSnapshot(
                "{\"documentGeneration\":7,\"profile\":{\"startup\":\"interface\","
                        + "\"entries\":["
                        + entry
                        + "]}}");
    }

    private static String typedEntry(String id, String selected) {
        return "{\"id\":\""
                + id
                + "\",\"status\":\"unstable\",\"category\":\"vehicle\",\"order\":27,"
                + "\"applicability\":\"supported\",\"title\":{\"en\":\"Outing\",\"ru\":\"Режим"
                + " Outing\"},\"description\":{\"en\":\"Exit behavior\",\"ru\":\"Поведение"
                + " выхода\"},\"activation\":{\"type\":\"checkbox\",\"default\":false},"
                + "\"disables\":[\"vehicle-drive-forced-ev\"],"
                + "\"options\":[{\"key\":\"exit-target\",\"type\":\"enum\","
                + "\"default\":\"comfort\",\"values\":["
                + "{\"value\":\"comfort\",\"title\":{\"en\":\"Comfort\",\"ru\":\"Комфорт\"}},{\"value\":\"previous\",\"title\":{\"en\":\"Previous"
                + " mode\",\"ru\":\"Предыдущий режим\"}}]}],"
                + "\"values\":{\"enabled\":true,\"exit-target\":\""
                + selected
                + "\"}}";
    }
}
