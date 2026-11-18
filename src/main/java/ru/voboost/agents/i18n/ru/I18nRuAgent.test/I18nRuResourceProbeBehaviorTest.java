package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Behavioral host tests for resource/format compatibility probes. Compatibility is decided
 * only by probing actual resource APIs (methods, types, shapes, format signatures) — never by
 * digests or any target APK identity. Missing and incompatible resources must yield explicit
 * incompatible verdicts; a compatible verdict requires every probe to pass; structural faults
 * (owner mismatch, coverage gaps, batch shape) stay fail-closed.
 */
class I18nRuResourceProbeBehaviorTest {
    private static final String OWNER = "com.qinggan.app.setting";

    /**
     * Deterministic actual-resource API fixture: ids are assigned per resolved name on
     * lookup, and value accessors answer for the most recently resolved name.
     */
    private static final class Actual implements I18nRuResourceProbe.ResourceAccess {
        final Map<String, Integer> ids = new LinkedHashMap<String, Integer>();
        final Map<String, String> kinds = new LinkedHashMap<String, String>();
        final Map<String, String> texts = new LinkedHashMap<String, String>();
        final Map<String, String[]> arrays = new LinkedHashMap<String, String[]>();
        String reportedTypeOverride;
        int calls;
        String current;

        Actual string(String name, String value) {
            kinds.put(name, "string");
            texts.put(name, value);
            return this;
        }

        Actual array(String name, String[] values) {
            kinds.put(name, "array");
            arrays.put(name, values);
            return this;
        }

        @Override
        public int id(String name, String type, String owner) {
            calls++;
            assertEquals(OWNER, owner, "probes must stay on the admitted target owner");
            if (!kinds.containsKey(name) || !type.equals(kinds.get(name))) return 0;
            if (!ids.containsKey(name)) ids.put(name, ids.size() + 1);
            current = name;
            return ids.get(name);
        }

        @Override
        public String type(int id) {
            return reportedTypeOverride != null ? reportedTypeOverride : kinds.get(current);
        }

        @Override
        public String string(int id) {
            return texts.get(current);
        }

        @Override
        public String[] array(int id) {
            String[] values = arrays.get(current);
            return values != null ? values : new String[0];
        }

        @Override
        public String plural(int id, int count) {
            return texts.get(current);
        }
    }

    @Test
    void enabledRussianOverlayRebindStillRequiresNativeResourceCapabilities() throws Exception {
        JSONObject contract =
                ledger(stringRow("language", "1:s"), arrayRow("weeks"))
                        .put("expectedReadback", new JSONObject().put("language", "Русский %s"));
        Actual russian = new Actual().string("language", "Русский %s");
        assertThrows(
                I18nRuResourceProbe.Incompatible.class,
                () -> I18nRuResourceProbe.russianReadback(new Actual(), russian, OWNER, contract));
        Actual english =
                new Actual()
                        .string("language", "Language %s")
                        .array("weeks", new String[] {"Monday"});
        assertEquals(
                "Русский %s",
                I18nRuResourceProbe.russianReadback(english, russian, OWNER, contract)
                        .getString("language"));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.russianReadback(
                                english,
                                new Actual().string("language", "Wrong"),
                                OWNER,
                                contract));
    }

    @Test
    void actualOwnerReadbackRejectsEnglishEvenWhenForcedRussianWouldPass() throws Exception {
        JSONObject expected = new JSONObject().put("language", "Русский");
        Actual forcedRussian = new Actual().string("language", "Русский");
        Actual currentEnglish = new Actual().string("language", "English");
        assertEquals(
                "Русский",
                I18nRuResourceProbe.currentReadback(forcedRussian, OWNER, expected)
                        .getString("language"));
        assertThrows(
                IllegalStateException.class,
                () -> I18nRuResourceProbe.currentReadback(currentEnglish, OWNER, expected));
    }

    @Test
    void chineseCurrentOwnerMustMatchActualOemReferenceAndNotEnglishOrRussian() throws Exception {
        JSONObject names = new JSONObject().put("language", "Язык");
        JSONObject english = new JSONObject().put("language", "Language");
        Actual chinese = new Actual().string("language", "语言");
        Actual reference = new Actual().string("language", "语言");
        JSONObject proof =
                I18nRuResourceProbe.chineseWitness(OWNER, "zh", chinese, reference, names, english);
        assertEquals("语言", proof.getJSONObject("values").getString("language"));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.chineseWitness(
                                OWNER, "en", chinese, reference, names, english));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.chineseWitness(
                                OWNER,
                                "zh",
                                new Actual().string("language", "Language"),
                                reference,
                                names,
                                english));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.chineseWitness(
                                OWNER,
                                "zh",
                                new Actual().string("language", "Язык"),
                                reference,
                                names,
                                english));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.chineseWitness(
                                OWNER,
                                "zh",
                                chinese,
                                new Actual().string("language", "其他"),
                                names,
                                english));
    }

    @Test
    void missingResourceIsExplicitIncompatibleNeverSilentPass() throws Exception {
        final JSONObject contract = ledger(stringRow("language", "1:s"), arrayRow("weeks"));
        // Nothing declared in the contract resolves in the target → incompatible, probed for real.
        final Actual empty = new Actual();
        assertThrows(
                I18nRuResourceProbe.Incompatible.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyCapabilities(empty, OWNER, contract);
                    }
                });
        assertTrue(empty.calls > 0, "incompatible verdict must come from an actual probe");
    }

    @Test
    void wrongTypeAndFormatSignatureMismatchesAreIncompatible() throws Exception {
        final Actual wrongType = new Actual().string("language", "%s");
        wrongType.reportedTypeOverride = "drawable";
        assertThrows(
                I18nRuResourceProbe.Incompatible.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyCapabilities(
                                wrongType,
                                OWNER,
                                ledger(stringRow("language", "1:s"), arrayRow("weeks")));
                    }
                });
        final Actual wrongFormat = new Actual().string("language", "%d");
        assertThrows(
                I18nRuResourceProbe.Incompatible.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyCapabilities(
                                wrongFormat,
                                OWNER,
                                ledger(stringRow("language", "1:s"), arrayRow("weeks")));
                    }
                });
        final Actual wrongArraySize =
                new Actual().string("language", "%s").array("weeks", new String[0]);
        assertThrows(
                I18nRuResourceProbe.Incompatible.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyCapabilities(
                                wrongArraySize,
                                OWNER,
                                ledger(stringRow("language", "1:s"), arrayRow("weeks")));
                    }
                });
    }

    @Test
    void compatibleVerdictRequiresRealProbeCallsPerContractRow() throws Exception {
        final Actual actual =
                new Actual().string("language", "%s").array("weeks", new String[] {"Monday"});
        assertEquals(
                2,
                I18nRuResourceProbe.verifyCapabilities(
                        actual, OWNER, ledger(stringRow("language", "1:s"), arrayRow("weeks"))));
        assertTrue(actual.calls >= 2, "each contract row must have been probed for real");
    }

    @Test
    void foreignOwnerAndCoverageGapsAreFailClosedBeforeAnyVerdict() throws Exception {
        final Actual actual =
                new Actual().string("language", "%s").array("weeks", new String[] {"M"});
        final JSONObject contract = ledger(stringRow("language", "1:s"), arrayRow("weeks"));
        assertEquals(OWNER, contract.getJSONObject("compatibility").getString("targetPackage"));
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyCapabilities(actual, "com.other.owner", contract);
                    }
                });
        final JSONObject uncovered = ledger(stringRow("language", "1:s"), arrayRow("weeks"));
        uncovered.getJSONArray("resources").remove(0);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyCapabilities(actual, OWNER, uncovered);
                    }
                });
    }

    @Test
    void malformedContractIsFatalEvenWhenActualResourcesLookCompatible() throws Exception {
        final JSONObject malformed = ledger(stringRow("language", "1:s"), arrayRow("weeks"));
        malformed
                .getJSONObject("compatibility")
                .getJSONArray("resources")
                .getJSONObject(0)
                .put("format", new JSONArray().put("garbage"));
        final Actual actual =
                new Actual().string("language", "%s").array("weeks", new String[] {"M"});
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyCapabilities(actual, OWNER, malformed);
                    }
                });
    }

    // --- complement probes (other owners' resources must stay absent) ---

    @Test
    void complementProbeRejectsForeignResourceThatBecamePresent() throws Exception {
        final Actual actual =
                new Actual()
                        .string("mine_a", "%s")
                        .string("mine_b", "%s")
                        .string("foreign_resource", "%s");
        final JSONObject own = complementLedger("string/mine_a", "string/mine_b");
        final JSONObject foreign = complementLedger("string/foreign_resource");
        assertThrows(
                I18nRuResourceProbe.Incompatible.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyComplement(
                                actual, OWNER, own, new JSONObject[] {own, foreign});
                    }
                });
    }

    @Test
    void complementProbePassesOnlyWhenForeignResourcesAreAbsent() throws Exception {
        final Actual actual = new Actual().string("mine_a", "%s").string("mine_b", "%s");
        final JSONObject own = complementLedger("string/mine_a", "string/mine_b");
        final JSONObject foreign = complementLedger("string/foreign_resource");
        I18nRuResourceProbe.verifyComplement(actual, OWNER, own, new JSONObject[] {own, foreign});
        assertTrue(actual.calls > 0, "absence must be probed, not assumed");
    }

    @Test
    void complementBatchShapeAndOwnerMismatchesAreFailClosed() throws Exception {
        final Actual actual = new Actual().string("mine_a", "%s");
        final JSONObject own = complementLedger("string/mine_a");
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyComplement(actual, OWNER, own, new JSONObject[0]);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyComplement(
                                actual,
                                OWNER,
                                own,
                                new JSONObject[] {
                                    own,
                                    complementLedger("string/f1"),
                                    complementLedger("string/f2")
                                });
                    }
                });
        final JSONObject foreignOwner = complementLedger("string/foreign_resource");
        foreignOwner.getJSONObject("compatibility").put("targetPackage", "com.other.owner");
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyComplement(
                                actual, OWNER, own, new JSONObject[] {own, foreignOwner});
                    }
                });
    }

    // --- fixtures ---

    private static JSONObject stringRow(String name, String... format) throws Exception {
        JSONArray signature = new JSONArray();
        for (String value : format) signature.put(value);
        return new JSONObject()
                .put("resource", "string/" + name)
                .put("type", "string")
                .put("format", signature);
    }

    private static JSONObject arrayRow(String name) throws Exception {
        return new JSONObject()
                .put("resource", "array/" + name)
                .put("type", "array")
                .put("items", new JSONArray().put(new JSONObject().put("format", new JSONArray())));
    }

    /** Self-consistent full ledger: declared rows exactly cover the contract rows. */
    private static JSONObject ledger(JSONObject... contractRows) throws Exception {
        JSONArray declared = new JSONArray();
        for (JSONObject row : contractRows)
            declared.put(
                    new JSONObject()
                            .put("resource", row.getString("resource"))
                            .put("source", "ru"));
        return new JSONObject()
                .put("schema", 1)
                .put("scope", "complete-ui-owner")
                .put("targetPackage", OWNER)
                .put("overlayPackage", "ru.voboost.translation.setting")
                .put("russianResources", contractRows.length)
                .put("englishFallbackResources", 0)
                .put("resources", declared)
                .put(
                        "compatibility",
                        new JSONObject()
                                .put("schemaVersion", 1)
                                .put("targetPackage", OWNER)
                                .put("resources", new JSONArray(contractRows)));
    }

    private static JSONObject complementLedger(String... resources) throws Exception {
        JSONArray contractRows = new JSONArray();
        for (String name : resources)
            contractRows.put(stringRow(name.substring(name.indexOf('/') + 1), "1:s"));
        JSONArray declared = new JSONArray();
        for (String name : resources)
            declared.put(new JSONObject().put("resource", name).put("source", "ru"));
        return new JSONObject()
                .put("schema", 1)
                .put("scope", "complete-ui-owner")
                .put("targetPackage", OWNER)
                .put("overlayPackage", "ru.voboost.translation.setting")
                .put("russianResources", resources.length)
                .put("englishFallbackResources", 0)
                .put("resources", declared)
                .put(
                        "compatibility",
                        new JSONObject()
                                .put("schemaVersion", 1)
                                .put("targetPackage", OWNER)
                                .put("resources", contractRows));
    }
}
