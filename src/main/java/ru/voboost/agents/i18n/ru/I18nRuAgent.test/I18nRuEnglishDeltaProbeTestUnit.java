package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class I18nRuEnglishDeltaProbeTestUnit {
    private static JSONObject values(boolean corrected) throws Exception {
        return new JSONObject()
                .put("string/title", corrected ? "Settings" : "设置")
                .put(
                        "array/options",
                        new JSONArray()
                                .put("Stock wording")
                                .put(corrected ? "High" : "高")
                                .toString())
                .put(
                        "plurals/items",
                        new JSONObject()
                                .put("one", "One stock item")
                                .put("other", corrected ? "%d items" : "%d 项")
                                .toString());
    }

    private static final class Actual implements I18nRuResourceProbe.ResourceAccess {
        String title = "设置";
        String[] options = {"Stock wording", "高"};
        String other = "%d 项";
        int lookups;

        public int id(String name, String type, String owner) {
            lookups++;
            return "title".equals(name)
                    ? 1
                    : "options".equals(name) ? 2 : "items".equals(name) ? 3 : 0;
        }

        public String type(int id) {
            return id == 1 ? "string" : id == 2 ? "array" : "plurals";
        }

        public String string(int id) {
            return title;
        }

        public String[] array(int id) {
            return options;
        }

        public String plural(int id, int count) {
            return count == 1 ? "One stock item" : other;
        }
    }

    @Test
    void typedNativeReadbackIncludesActualChineseAndPreservedEnglishLeaves() throws Exception {
        Actual actual = new Actual();
        I18nRuResourceProbe.validateDelta(values(false), values(true));
        assertTrue(
                values(false)
                        .similar(
                                I18nRuResourceProbe.deltaReadback(actual, "owner", values(false))));
        actual.title = "Settings";
        actual.options[1] = "High";
        actual.other = "%d items";
        assertTrue(
                values(true)
                        .similar(I18nRuResourceProbe.deltaReadback(actual, "owner", values(true))));
    }

    @Test
    void existingEnglishWordingCannotBeChangedByMixedArrayOrPluralCorrections() throws Exception {
        JSONObject forged = values(true).put("array/options", "[\"Dictionary wording\",\"High\"]");
        assertThrows(
                IllegalStateException.class,
                () -> I18nRuResourceProbe.validateDelta(values(false), forged));
        JSONObject plural =
                values(true)
                        .put(
                                "plurals/items",
                                "{\"one\":\"Dictionary item\",\"other\":\"%d items\"}");
        assertThrows(
                IllegalStateException.class,
                () -> I18nRuResourceProbe.validateDelta(values(false), plural));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.validateDelta(
                                new JSONObject().put("string/title", "Stock English"),
                                new JSONObject().put("string/title", "Dictionary English")));
    }

    @Test
    void appliedDeltaAndPartialCacheConvergenceNeverBecomeNativeProof() throws Exception {
        JSONObject ledger =
                new JSONObject()
                        .put("nativeReadback", values(false))
                        .put("expectedReadback", values(true));
        Actual actual = new Actual();
        actual.title = "Settings";
        assertThrows(
                I18nRuResourceProbe.PendingNativeBaseline.class,
                () -> I18nRuResourceProbe.nativeEnglishReadback(actual, "owner", ledger));
        actual.options[1] = "High";
        actual.other = "%d items";
        assertThrows(
                I18nRuResourceProbe.PendingNativeBaseline.class,
                () -> I18nRuResourceProbe.nativeEnglishReadback(actual, "owner", ledger));
        actual.title = "设置";
        actual.options[1] = "高";
        actual.other = "%d 项";
        assertTrue(
                values(false)
                        .similar(
                                I18nRuResourceProbe.nativeEnglishReadback(
                                        actual, "owner", ledger)));
    }

    @Test
    void postEnableReadbackWaitsForKnownCacheConvergenceButRejectsForeignWording()
            throws Exception {
        JSONObject ledger =
                new JSONObject()
                        .put("nativeReadback", values(false))
                        .put("expectedReadback", values(true));
        Actual actual = new Actual();
        assertThrows(
                I18nRuResourceProbe.PendingDeltaReadback.class,
                () -> I18nRuResourceProbe.appliedEnglishReadback(actual, "owner", ledger));
        actual.title = "Settings";
        assertThrows(
                I18nRuResourceProbe.PendingDeltaReadback.class,
                () -> I18nRuResourceProbe.appliedEnglishReadback(actual, "owner", ledger));
        actual.options[1] = "High";
        actual.other = "%d items";
        assertTrue(
                values(true)
                        .similar(
                                I18nRuResourceProbe.appliedEnglishReadback(
                                        actual, "owner", ledger)));
        actual.options[0] = "Different stock wording";
        assertThrows(
                IllegalStateException.class,
                () -> I18nRuResourceProbe.appliedEnglishReadback(actual, "owner", ledger));
    }

    @Test
    void nativeEnglishMismatchRejectsOnlyThisProfileRatherThanAcceptingDictionaryText()
            throws Exception {
        Actual actual = new Actual();
        actual.options[0] = "Another stock wording";
        JSONObject ledger =
                new JSONObject()
                        .put("nativeReadback", values(false))
                        .put("expectedReadback", values(true));
        assertThrows(
                I18nRuResourceProbe.Incompatible.class,
                () -> I18nRuResourceProbe.nativeEnglishReadback(actual, "owner", ledger));
    }

    @Test
    void malformedTypedProofIsRejectedBeforeOwnerLookups() throws Exception {
        Actual actual = new Actual();
        assertThrows(
                Exception.class,
                () ->
                        I18nRuResourceProbe.deltaReadback(
                                actual, "owner", new JSONObject().put("array/options", "[1]")));
        assertEquals(0, actual.lookups);
        assertThrows(
                Exception.class,
                () ->
                        I18nRuResourceProbe.validateDelta(
                                values(false),
                                values(true).put("plurals/items", "{\"other\":\"%d items\"}")));
    }

    @Test
    void
            chineseReadbackUsesAnOverlappingNativeEnglishWitnessWithoutDemandingEqualSampleInventories()
                    throws Exception {
        Actual actual = new Actual();
        JSONObject russian = new JSONObject().put("title", "Настройки");
        JSONObject nativeEnglish =
                new JSONObject().put("title", "Settings").put("unrelated_native", "Stock wording");
        JSONObject result =
                I18nRuResourceProbe.chineseWitness(
                        "owner", "zh", actual, actual, russian, nativeEnglish);
        assertEquals("设置", result.getJSONObject("values").getString("title"));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.chineseWitness(
                                "owner",
                                "zh",
                                actual,
                                actual,
                                russian,
                                new JSONObject().put("disjoint", "English")));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.chineseWitness(
                                "owner",
                                "zh",
                                actual,
                                actual,
                                russian,
                                new JSONObject().put("title", "设置")));
    }

    @Test
    void signedDeltaLedgerRequiresExactNativePostInventoryAndItsOwnResourceIdentity()
            throws Exception {
        String generation = new String(new char[64]).replace('\0', 'a');
        JSONObject observation =
                new JSONObject()
                        .put("schema", 1)
                        .put("generation", generation)
                        .put("observedGeneration", generation)
                        .put("profile", "en-setting-a11")
                        .put("targetPackage", "com.qinggan.app.setting")
                        .put("overlayPackage", "ru.voboost.translation.setting.a11.en")
                        .put("scope", "english-delta")
                        .put("enabled", true)
                        .put("omsEnabled", true)
                        .put("expectedReadback", values(true));
        I18nRuAdmission request = I18nRuAdmission.parseFor("i18n-en", observation, false);
        JSONArray rows = new JSONArray();
        for (String key : new String[] {"string/title", "array/options", "plurals/items"})
            rows.put(new JSONObject().put("resource", key).put("source", "en"));
        JSONObject ledger =
                new JSONObject(observation.toString())
                        .put("resources", rows)
                        .put("russianResources", 0)
                        .put("englishFallbackResources", 3)
                        .put("nativeReadback", values(false))
                        .put("expectedEnglishReadback", values(true));
        I18nRuResourceProbe.verifyLedger(request, ledger);
        JSONObject missing = new JSONObject(ledger.toString());
        missing.getJSONObject("nativeReadback").remove("string/title");
        assertThrows(
                IllegalStateException.class,
                () -> I18nRuResourceProbe.verifyLedger(request, missing));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.verifyLedger(
                                request,
                                new JSONObject(ledger.toString())
                                        .put("scope", "complete-ui-owner")));
        assertThrows(
                IllegalStateException.class,
                () ->
                        I18nRuResourceProbe.verifyLedger(
                                request,
                                new JSONObject(ledger.toString())
                                        .put(
                                                "overlayPackage",
                                                "ru.voboost.translation.setting.a11")));
    }
}
