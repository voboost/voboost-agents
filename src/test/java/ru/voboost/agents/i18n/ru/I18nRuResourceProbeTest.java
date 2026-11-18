package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class I18nRuResourceProbeTest {
    @Test
    void actualFormatProbeAcceptsReorderingAndRejectsChangedTypesOrArity() throws Exception {
        I18nRuResourceProbe.verifyFormat("%2$d %1$s %%", new JSONArray().put("1:s").put("2:d"));
        I18nRuResourceProbe.verifyFormat("%s %<s", new JSONArray().put("1:s").put("1:s"));
        assertThrows(
                Exception.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyFormat("%d", new JSONArray().put("1:s"));
                    }
                });
        assertThrows(
                Exception.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyFormat("%s %s", new JSONArray().put("1:s"));
                    }
                });
        assertThrows(
                Exception.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyFormat("%<s", new JSONArray().put("1:s"));
                    }
                });
    }

    private static JSONObject capabilityLedger() throws Exception {
        JSONObject value = ledger();
        value.put(
                "compatibility",
                new JSONObject()
                        .put("schemaVersion", 1)
                        .put("targetPackage", "com.qinggan.app.setting")
                        .put(
                                "resources",
                                new JSONArray()
                                        .put(
                                                new JSONObject()
                                                        .put("resource", "string/language")
                                                        .put("type", "string")
                                                        .put("format", new JSONArray().put("1:s")))
                                        .put(
                                                new JSONObject()
                                                        .put("resource", "array/weeks")
                                                        .put("type", "array")
                                                        .put(
                                                                "items",
                                                                new JSONArray()
                                                                        .put(
                                                                                new JSONObject()
                                                                                        .put(
                                                                                                "format",
                                                                                                new JSONArray()))))));
        return value;
    }

    private static final class ActualResources implements I18nRuResourceProbe.ResourceAccess {
        String kind = "string";
        String text = "%s";
        String[] values = new String[] {"Monday"};

        @Override
        public int id(String name, String type, String owner) {
            return "language".equals(name) ? 1 : "weeks".equals(name) ? 2 : 0;
        }

        @Override
        public String type(int id) {
            return id == 1 ? kind : "array";
        }

        @Override
        public String string(int id) {
            return text;
        }

        @Override
        public String[] array(int id) {
            return values;
        }

        @Override
        public String plural(int id, int count) {
            return "%d";
        }
    }

    @Test
    void actualCapabilitiesRequireKindsShapesAndFormatsBeforeAdmission() throws Exception {
        assertEquals(
                2,
                I18nRuResourceProbe.verifyCapabilities(
                        new ActualResources(), "com.qinggan.app.setting", capabilityLedger()));
        final ActualResources wrongKind = new ActualResources();
        wrongKind.kind = "drawable";
        final ActualResources wrongFormat = new ActualResources();
        wrongFormat.text = "%d";
        final ActualResources wrongArray = new ActualResources();
        wrongArray.values = new String[0];
        for (final ActualResources resources :
                new ActualResources[] {wrongKind, wrongFormat, wrongArray})
            assertThrows(
                    I18nRuResourceProbe.Incompatible.class,
                    new Executable() {
                        @Override
                        public void execute() throws Exception {
                            I18nRuResourceProbe.verifyCapabilities(
                                    resources, "com.qinggan.app.setting", capabilityLedger());
                        }
                    });
    }

    @Test
    void partialCapabilityInventoryCannotClaimCompleteLedger() throws Exception {
        final JSONObject partial = capabilityLedger();
        partial.getJSONObject("compatibility").getJSONArray("resources").remove(1);
        assertThrows(
                Exception.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyCapabilities(
                                new ActualResources(), "com.qinggan.app.setting", partial);
                    }
                });
    }

    private static JSONObject ledger() throws Exception {
        return new JSONObject()
                .put("schema", 1)
                .put("scope", "complete-ui-owner")
                .put("targetPackage", "com.qinggan.app.setting")
                .put("overlayPackage", "ru.voboost.translation.setting")
                .put("expectedReadback", new JSONObject().put("language", "Язык"))
                .put("russianResources", 1)
                .put("englishFallbackResources", 1)
                .put(
                        "resources",
                        new JSONArray()
                                .put(
                                        new JSONObject()
                                                .put("resource", "string/language")
                                                .put("source", "ru"))
                                .put(
                                        new JSONObject()
                                                .put("resource", "array/weeks")
                                                .put("source", "en")));
    }

    @Test
    void admittedLedgerBindsIdentityFallbackAndExpectedProbeKeys() throws Exception {
        I18nRuResourceProbe.verifyLedger(
                I18nRuAdmission.parse(I18nRuAdmissionTest.observation()), ledger());
    }

    @Test
    void labelsCountsDuplicateKeysAndMissingProbeCannotForgeCoverage() throws Exception {
        JSONObject duplicates = ledger();
        duplicates
                .getJSONArray("resources")
                .put(new JSONObject().put("resource", "array/weeks").put("source", "en"));
        JSONObject missing = ledger();
        missing.getJSONArray("resources").getJSONObject(0).put("resource", "string/another");
        for (final JSONObject bad :
                new JSONObject[] {
                    ledger().put("scope", "admission-subset"),
                    ledger().put("russianResources", 0),
                    ledger().put("expectedReadback", new JSONObject().put("language", "forged")),
                    ledger().put("expectedReadback", new JSONObject()),
                    duplicates,
                    missing,
                    ledger().put(
                                    "resources",
                                    new JSONArray()
                                            .put(
                                                    new JSONObject()
                                                            .put("resource", "string/language")
                                                            .put("source", "zh")))
                }) {
            assertThrows(
                    Exception.class,
                    new Executable() {
                        @Override
                        public void execute() throws Exception {
                            I18nRuResourceProbe.verifyLedger(
                                    I18nRuAdmission.parse(I18nRuAdmissionTest.observation()), bad);
                        }
                    });
        }
    }

    private static I18nRuAdmission[] batchRequests() throws Exception {
        return I18nRuAdmission.parseBatch(
                new JSONArray()
                        .put(I18nRuAdmissionTest.preflight("setting-a9"))
                        .put(I18nRuAdmissionTest.preflight("setting-a11")));
    }

    @Test
    void batchValidatesAllIntegrityBeforeAnyProbeAndKeepsNegativePerProfile() throws Exception {
        final StringBuilder order = new StringBuilder();
        I18nRuResourceProbe.Result[] result =
                I18nRuResourceProbe.batch(
                        batchRequests(),
                        new I18nRuResourceProbe.BatchAccess() {
                            public void validate(I18nRuAdmission a) {
                                order.append('V');
                            }

                            public int probe(I18nRuAdmission a) throws Exception {
                                order.append('P');
                                if (a.profile.equals("setting-a9"))
                                    throw new I18nRuResourceProbe.Incompatible(
                                            0, new Exception("missing resource"));
                                return 2;
                            }
                        });
        assertEquals("VVPP", order.toString());
        assertFalse(result[0].compatible);
        assertTrue(result[1].compatible);
        assertEquals(2, result[1].checked);
    }

    @Test
    void corruptSecondArtifactAndUnexpectedProbeFaultAbortWholeBatch() throws Exception {
        final int[] probes = {0};
        assertThrows(
                Exception.class,
                new Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.batch(
                                batchRequests(),
                                new I18nRuResourceProbe.BatchAccess() {
                                    public void validate(I18nRuAdmission a) throws Exception {
                                        if (a.profile.equals("setting-a11"))
                                            throw new java.io.IOException("ledger bytes changed");
                                    }

                                    public int probe(I18nRuAdmission a) {
                                        probes[0]++;
                                        return 1;
                                    }
                                });
                    }
                });
        assertEquals(0, probes[0]);
        assertThrows(
                Exception.class,
                new Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.batch(
                                batchRequests(),
                                new I18nRuResourceProbe.BatchAccess() {
                                    public void validate(I18nRuAdmission a) {}

                                    public int probe(I18nRuAdmission a) throws Exception {
                                        throw new java.io.IOException("unexpected transport");
                                    }
                                });
                    }
                });
    }

    @Test
    void malformedCapabilityContractIsFatalBeforeActualResourceAccess() throws Exception {
        final JSONObject malformed = capabilityLedger();
        malformed
                .getJSONObject("compatibility")
                .getJSONArray("resources")
                .getJSONObject(0)
                .put("format", new JSONArray().put("garbage"));
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyCapabilities(
                                new ActualResources(), "com.qinggan.app.setting", malformed);
                    }
                });
    }
}
