package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * JVM tails of {@link AgentProfile}: the remaining fail-closed rejections of
 * hostile confirmation documents (bad projection shape, entry shape, option
 * shape) and the package-local projection surfaces used by the settings
 * panel (create/withAuthority, enabledById, accessors).
 */
class AgentProfileTailsTest {

    // ------------------------------------------------------------------
    // Projection-shape rejections after a valid documentGeneration
    // ------------------------------------------------------------------

    @Test
    void aDocumentWithoutTheProjectionBlockIsRejected() {
        assertNull(AgentProfile.fromConfirmedSnapshot("{\"documentGeneration\":2,\"agents\":[]}"));
    }

    @Test
    void aProjectionWithExtraKeysIsRejected() {
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":2,\"profile\":{"
                                + "\"startup\":\"none\",\"entries\":[],\"extra\":1}}"));
    }

    @Test
    void aProjectionWithAnUnknownLanguageOrStartupIsRejected() {
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":2,\"profile\":{\"language\":\"fr\","
                                + "\"startup\":\"none\",\"entries\":[]}}"));
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":2,\"profile\":{"
                                + "\"startup\":\"sometimes\",\"entries\":[]}}"));
    }

    @Test
    void aProjectionWithoutTheEntriesArrayIsRejected() {
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":2,\"profile\":{" + "\"startup\":\"none\"}}"));
    }

    @Test
    void aNonObjectEntryInsideEntriesIsRejected() {
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":2,\"profile\":{"
                                + "\"startup\":\"none\",\"entries\":[\"bad\"]}}"));
    }

    @Test
    void aDuplicateIdOrNonMonotonicOrderIsRejected() {
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":2,\"profile\":{"
                                + "\"startup\":\"none\",\"entries\":["
                                + fullEntry("vehicle-drive-forced-ev", 4, true)
                                + ","
                                + fullEntry("vehicle-drive-forced-ev", 5, false)
                                + "]}}"));
        assertNull(
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":2,\"profile\":{"
                                + "\"startup\":\"none\",\"entries\":["
                                + fullEntry("later", 9, true)
                                + ","
                                + fullEntry("earlier", 2, false)
                                + "]}}"));
    }

    @Test
    void aLargeDocumentGenerationStillResolves() {
        // The revision travels as a JSON long outside the int range.
        AgentProfile projection =
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":9876543210,\"profile\":{"
                                + "\"startup\":\"none\",\"entries\":["
                                + fullEntry("vehicle-drive-forced-ev", 1, true)
                                + "]}}");
        assertNotNull(projection);
        assertEquals(9876543210L, projection.desiredRevision());
    }

    // ------------------------------------------------------------------
    // Entry-shape rejections
    // ------------------------------------------------------------------

    @Test
    void anEntryWithAnUnsafeIdOrExtraKeyIsRejected() {
        assertNull(parseEntry(fullEntry("Uppercase-Id", 1, true)));
        assertNull(parseEntry(fullEntry("with_underscore", 1, true)));
        assertNull(parseEntry(fullEntry("with blank", 1, true)));
        assertNull(
                parseEntry(
                        "{\"id\":\"x\",\"status\":\"stable\",\"category\":\"c\",\"order\":1,"
                            + "\"applicability\":\"supported\",\"title\":{\"en\":\"t\",\"ru\":\"t\"},"
                            + "\"description\":{\"en\":\"d\",\"ru\":\"d\"},"
                            + "\"activation\":{\"type\":\"checkbox\",\"default\":false},"
                            + "\"disables\":[],\"options\":[],\"values\":{\"enabled\":true},"
                            + "\"extra\":1}"));
    }

    @Test
    void anEntryWithAnNonIntegerOrderIsRejected() {
        assertNull(
                parseEntry(
                        fullEntry("vehicle-drive-forced-ev", 1, true)
                                .replace("\"order\":1", "\"order\":\"first\"")));
    }

    @Test
    void anEntrySelfDisablingOrWithDuplicateDisablesIsRejected() {
        assertNull(
                parseEntry(
                        fullEntry("vehicle-drive-forced-ev", 1, true)
                                .replace(
                                        "\"disables\":[]",
                                        "\"disables\":[\"vehicle-drive-forced-ev\"]")));
        assertNull(
                parseEntry(
                        fullEntry("vehicle-drive-outing", 1, true)
                                .replace(
                                        "\"disables\":[]",
                                        "\"disables\":[\"vehicle-drive-forced-ev\",\"vehicle-drive-forced-ev\"]")));
    }

    @Test
    void anEntryWithMismatchedValuesKeysIsRejected() {
        // values carries a key no option declared -> the panel would render
        // a control the projection never cataloged.
        assertNull(
                parseEntry(
                        fullEntry("vehicle-drive-outing", 1, true)
                                .replace(
                                        "\"values\":{\"enabled\":true}",
                                        "\"values\":{\"enabled\":true,\"exit-target\":\"comfort\"}")));
    }

    // ------------------------------------------------------------------
    // Option-shape rejections
    // ------------------------------------------------------------------

    @Test
    void anOptionWithWrongKeysOrValueKeysOrTitlesIsRejected() {
        String base = typedEntry();
        assertNull(parseTyped(base.replace("\"type\":\"enum\",", "")));
        assertNull(
                parseTyped(
                        base.replace(
                                "\"values\":[{\"value\":\"comfort\",\"title\":{\"en\":\"Comfort\",\"ru\":\"Комфорт\"}}",
                                "\"values\":[{\"value\":\"comfort\",\"extra\":1,\"title\":{\"en\":\"Comfort\",\"ru\":\"Комфорт\"}}]")));
        assertNull(
                parseTyped(
                        base.replace(
                                "\"title\":{\"en\":\"Comfort\",\"ru\":\"Комфорт\"}",
                                "\"title\":{\"en\":\"Comfort\"}")));
        assertNull(
                parseTyped(
                        base.replace(
                                "\"values\":[{\"value\":\"comfort\",\"title\":{\"en\":\"Comfort\",\"ru\":\"Комфорт\"}}",
                                "\"values\":[{\"value\":\"comfort\",\"title\":{\"en\":\"Comfort\",\"ru\":\"Комфорт\"}},{\"value\":\"comfort\",\"title\":{\"en\":\"C\",\"ru\":\"К\"}}]")));
    }

    // ------------------------------------------------------------------
    // Package-local projection surfaces used by the settings panel
    // ------------------------------------------------------------------

    @Test
    void createBuildsMinimalRowsForTheResidentRosterAndWithAuthorityStampsThem() {
        Map<String, Boolean> ids = new LinkedHashMap<>();
        ids.put("settings", Boolean.TRUE);
        ids.put("logs", Boolean.FALSE);
        AgentProfile local = AgentProfile.create("hidden", ids);
        assertNotNull(local);
        // Minimal rows carry no user-facing text: the panel renders them from
        // its own catalog, not from the projection.
        assertEquals("", local.entries().get(0).title("en"));
        assertEquals("", local.entries().get(0).description("en"));
        assertTrue(local.entries().get(0).applicability().equals("supported"));
        assertTrue(!local.entries().get(0).activationDefault());
        AgentProfile stamped = AgentProfile.withAuthority(local, 11L, "identity");
        assertEquals(11L, stamped.desiredRevision());
        assertEquals("identity", stamped.snapshotIdentity());
        assertNull(AgentProfile.withAuthority(null, 11L, "identity"));
        // enabledById maps the resident roster for the checkbox pref model.
        assertEquals(Boolean.TRUE, local.enabledById().get("settings"));
        assertEquals(Boolean.FALSE, local.enabledById().get("logs"));
    }

    @Test
    void titleFallsBackToEnglishThenEmptyForUnknownLanguages() {
        AgentProfile projection =
                AgentProfile.fromConfirmedSnapshot(
                        "{\"documentGeneration\":2,\"profile\":{"
                                + "\"startup\":\"none\",\"entries\":["
                                + fullEntry("vehicle-drive-forced-ev", 1, true)
                                + "]}}");
        assertEquals("Russian keyboard", projection.entries().get(0).title("de"));
    }

    // ------------------------------------------------------------------
    // Fixture
    // ------------------------------------------------------------------

    private static AgentProfile parseEntry(String entry) {
        return AgentProfile.fromConfirmedSnapshot(
                "{\"documentGeneration\":2,\"profile\":{"
                        + "\"startup\":\"none\",\"entries\":["
                        + entry
                        + "]}}");
    }

    private static AgentProfile parseTyped(String entry) {
        return parseEntry(entry);
    }

    private static String fullEntry(String id, int order, boolean enabled) {
        return "{\"id\":\""
                + id
                + "\",\"status\":\"stable\",\"category\":\"interface\",\"order\":"
                + order
                + ",\"applicability\":\"supported\",\"title\":{\"en\":\"Russian"
                + " keyboard\",\"ru\":\"Русская"
                + " клавиатура\"},\"description\":{\"en\":\"Description\",\"ru\":\"Описание\"},"
                + "\"activation\":{\"type\":\"checkbox\",\"default\":false},"
                + "\"disables\":[],\"options\":[],\"values\":{\"enabled\":"
                + enabled
                + "}}";
    }

    private static String typedEntry() {
        return "{\"id\":\"vehicle-drive-outing\",\"status\":\"unstable\",\"category\":\"vehicle\","
                + "\"order\":4,\"applicability\":\"supported\","
                + "\"title\":{\"en\":\"Outing\",\"ru\":\"Режим Outing\"},"
                + "\"description\":{\"en\":\"Exit\",\"ru\":\"Выход\"},"
                + "\"activation\":{\"type\":\"checkbox\",\"default\":false},"
                + "\"disables\":[\"vehicle-drive-forced-ev\"],"
                + "\"options\":[{\"key\":\"exit-target\",\"type\":\"enum\","
                + "\"default\":\"comfort\",\"values\":["
                + "{\"value\":\"comfort\",\"title\":{\"en\":\"Comfort\",\"ru\":\"Комфорт\"}}]}],"
                + "\"values\":{\"enabled\":true,\"exit-target\":\"comfort\"}}";
    }
}
