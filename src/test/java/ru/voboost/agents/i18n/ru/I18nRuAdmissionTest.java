package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class I18nRuAdmissionTest {
    private static final String HASH = new String(new char[64]).replace('\0', 'a');

    static JSONObject observation() throws Exception {
        return new JSONObject()
                .put("schema", 1)
                .put("profile", "setting-a9")
                .put("generation", HASH)
                .put("observedGeneration", HASH)
                .put("targetPackage", "com.qinggan.app.setting")
                .put("overlayPackage", "ru.voboost.translation.setting")
                .put("scope", "complete-ui-owner")
                .put("enabled", true)
                .put("omsEnabled", true)
                .put("expectedReadback", new JSONObject().put("language", "Язык"));
    }

    @Test
    void preflightIsInertAndDoesNotRequireEnabledOms() throws Exception {
        JSONObject probe =
                observation()
                        .put("phase", "preflight")
                        .put("probeRevision", 3L)
                        .put("omsEnabled", false);
        probe.remove("enabled");
        I18nRuAdmission request = I18nRuAdmission.parseProbe(probe);
        assertFalse(request.mayPublishRussian());
        JSONObject event =
                I18nRuAgent.probeEvent(request, 1670, new JSONObject(), request.generation, 7L);
        assertEquals("compatible", event.getString("outcome"));
        assertEquals("en", event.getJSONArray("contextKinds").getString(0));
        assertEquals(1670, event.getInt("checkedResourceCount"));
        assertEquals(7L, event.getLong("documentGeneration"));
        final JSONObject wrong = new JSONObject(probe.toString()).put("omsEnabled", true);
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        I18nRuAdmission.parseProbe(wrong);
                    }
                });
    }

    @Test
    void readbackRequiresEnabledOmsAndCarriesActualReadValues() throws Exception {
        JSONObject probe = observation().put("phase", "readback").put("probeRevision", 4L);
        probe.remove("enabled");
        I18nRuAdmission request = I18nRuAdmission.parseProbe(probe);
        assertFalse(request.mayPublishRussian());
        JSONObject values = new JSONObject().put("language", "Язык");
        JSONObject event = I18nRuAgent.probeEvent(request, 1, values, request.generation, 8L);
        assertEquals("applied", event.getString("outcome"));
        assertEquals("ru", event.getJSONArray("contextKinds").getString(0));
        assertEquals("Язык", event.getJSONObject("observedReadback").getString("language"));
    }

    @Test
    void currentOwnerProbeIsDistinctFromManufacturedRussianContext() throws Exception {
        JSONObject probe = observation().put("phase", "current").put("probeRevision", 5L);
        probe.remove("enabled");
        I18nRuAdmission request = I18nRuAdmission.parseProbe(probe);
        JSONObject event =
                I18nRuAgent.probeEvent(
                        request,
                        1,
                        new JSONObject().put("language", "Язык"),
                        request.generation,
                        8L);
        assertEquals("current", event.getString("phase"));
        assertEquals("current", event.getJSONArray("contextKinds").getString(0));
        assertFalse(request.mayPublishRussian());
    }

    @Test
    void liveProbeMustMatchAdmittedOwnerAndExpectedResources() throws Exception {
        I18nRuAdmission admitted = I18nRuAdmission.parse(observation());
        JSONObject request = observation().put("phase", "current").put("probeRevision", 9L);
        request.remove("enabled");
        assertEquals(9L, I18nRuAdmission.currentProbe(admitted, request).probeRevision);
        JSONObject mismatch =
                new JSONObject(request.toString())
                        .put("expectedReadback", new JSONObject().put("language", "wrong"));
        assertThrows(
                IllegalArgumentException.class,
                () -> I18nRuAdmission.currentProbe(admitted, mismatch));
        JSONObject oldPhase = new JSONObject(request.toString()).put("phase", "readback");
        assertThrows(
                IllegalArgumentException.class,
                () -> I18nRuAdmission.currentProbe(admitted, oldPhase));
    }

    @Test
    void liveEnglishAndChineseEventsKeepDistinctLocaleAndReferenceEvidence() throws Exception {
        for (String locale : new String[] {"en", "zh"}) {
            JSONObject request =
                    observation().put("phase", "current-" + locale).put("probeRevision", 8L);
            request.remove("enabled");
            I18nRuAdmission probe =
                    I18nRuAdmission.currentProbe(I18nRuAdmission.parse(observation()), request);
            JSONObject value =
                    new JSONObject().put("language", locale.equals("en") ? "Language" : "语言");
            JSONObject input =
                    locale.equals("zh")
                            ? new JSONObject()
                                    .put("values", value)
                                    .put("reference", new JSONObject(value.toString()))
                            : value;
            JSONObject event = I18nRuAgent.probeEvent(probe, 1, input, probe.generation, 7L);
            assertEquals("current-" + locale, event.getJSONArray("contextKinds").getString(0));
            assertEquals(
                    value.getString("language"),
                    event.getJSONObject("observedReadback").getString("language"));
            assertEquals(locale.equals("zh"), event.has("referenceReadback"));
            I18nRuAgent.stampCurrent(probe, event, 12345);
            assertEquals(12345L, event.getLong("observedAtBootMs"));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> I18nRuAgent.stampCurrent(probe, event, 0));
        }
    }

    @Test
    void resourceAdmissionRequiresCapabilitiesWithoutArtifactFingerprints() throws Exception {
        assertTrue(I18nRuAdmission.parse(observation()).mayPublishRussian());
        reject(observation().put("overlaySha256", HASH));
        reject(observation().put("ledgerSha256", HASH));
    }

    @Test
    void firmwareDigestIsNotAnAdmissionField() throws Exception {
        assertTrue(I18nRuAdmission.parse(observation()).mayPublishRussian());
        reject(observation().put("targetApkSha256", "informational-only"));
    }

    @Test
    void aDeliveryProbeCannotPublishRussian() throws Exception {
        assertTrue(I18nRuAdmission.parse(observation()).mayPublishRussian());
        assertFalse(
                I18nRuAdmission.parse(observation().put("scope", "admission-subset"))
                        .mayPublishRussian());
    }

    @Test
    void staleAndUnconfirmedObservationsAreRejected() throws Exception {
        reject(
                observation()
                        .put("observedGeneration", new String(new char[64]).replace('\0', 'b')));
        reject(observation().put("enabled", false));
        reject(observation().put("omsEnabled", false));
        reject(observation().put("expectedReadback", new JSONObject()));
    }

    @Test
    void coercibleTypesUnknownFieldsAndWrongOwnersAreRejected() throws Exception {
        for (JSONObject bad :
                new JSONObject[] {
                    observation().put("schema", "1"),
                    observation().put("enabled", "true"),
                    observation().put("overlaySha256", "bad"),
                    observation().put("targetPackage", "other.owner"),
                    observation().put("overlayPackage", "other.overlay"),
                    observation().put("unknown", true),
                    observation().put("schema,generation", true),
                    observation().put("expectedReadback", new JSONObject().put("language", true))
                }) reject(bad);
    }

    private static void reject(final JSONObject value) {
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuAdmission.parse(value);
                    }
                });
    }

    @Test
    void selfConsistentObservationCannotAdmitAnotherCodeGeneration() throws Exception {
        final I18nRuAdmission value = I18nRuAdmission.parse(observation());
        value.verifyCodeGeneration(HASH);
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        value.verifyCodeGeneration(new String(new char[64]).replace('\0', 'b'));
                    }
                });
    }

    @Test
    void readbackCannotBeChangedAfterAdmission() throws Exception {
        JSONObject input = observation();
        I18nRuAdmission admitted = I18nRuAdmission.parse(input);
        input.getJSONObject("expectedReadback").put("language", "changed");
        assertEquals("Язык", admitted.expectedReadback.get("language"));
        assertThrows(
                UnsupportedOperationException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Exception {
                        admitted.expectedReadback.put("language", "changed");
                    }
                });
    }

    static JSONObject preflight(String profile) throws Exception {
        JSONObject value =
                observation()
                        .put("phase", "preflight")
                        .put("probeRevision", 3L)
                        .put("omsEnabled", false)
                        .put("profile", profile);
        if ("setting-a11".equals(profile))
            value.put("overlayPackage", "ru.voboost.translation.setting.a11");
        value.remove("enabled");
        return value;
    }

    @Test
    void boundedBatchRequiresSameBindingAndDistinctTypedProfiles() throws Exception {
        org.json.JSONArray batch =
                new org.json.JSONArray().put(preflight("setting-a9")).put(preflight("setting-a11"));
        assertEquals(2, I18nRuAdmission.parseBatch(batch).length);
        for (int mode = 0; mode < 5; mode++) {
            final org.json.JSONArray invalid = new org.json.JSONArray(batch.toString());
            if (mode == 0) invalid.put(preflight("setting-a9"));
            if (mode == 1) invalid.put(1, preflight("setting-a9"));
            if (mode == 2) invalid.getJSONObject(1).put("probeRevision", 4L);
            if (mode == 3)
                invalid.getJSONObject(1)
                        .put("generation", new String(new char[64]).replace('\0', 'b'))
                        .put("observedGeneration", new String(new char[64]).replace('\0', 'b'));
            if (mode == 4)
                invalid.getJSONObject(1).put("overlayPackage", "ru.voboost.translation.setting");
            assertThrows(
                    Exception.class,
                    new org.junit.jupiter.api.function.Executable() {
                        public void execute() throws Exception {
                            I18nRuAdmission.parseBatch(invalid);
                        }
                    });
        }
        I18nRuAdmission request = I18nRuAdmission.parseBatch(batch)[1];
        JSONObject event =
                I18nRuAgent.probeEvent(request, 0, new JSONObject(), request.generation, 4L, false);
        assertEquals("incompatible", event.getString("outcome"));
        assertEquals(0, event.getInt("checkedResourceCount"));
    }

    static JSONObject launcher(String profile) throws Exception {
        return preflight(profile)
                .put("targetPackage", "com.qinggan.app.launcher")
                .put(
                        "overlayPackage",
                        "launcher-a9".equals(profile)
                                ? "ru.voboost.translation.launcher"
                                : "ru.voboost.translation.launcher.a11");
    }

    @Test
    void launcherVariantsStayInTheirOwnBoundedBatch() throws Exception {
        I18nRuAdmission[] values =
                I18nRuAdmission.parseBatch(
                        new org.json.JSONArray()
                                .put(launcher("launcher-a9"))
                                .put(launcher("launcher-a11")));
        assertEquals(2, values.length);
        for (I18nRuAdmission value : values) {
            assertFalse(value.isSettingOwner());
            value.verifyTargetProcess("com.qinggan.app.launcher");
            final I18nRuAdmission captured = value;
            assertThrows(
                    IllegalArgumentException.class,
                    new org.junit.jupiter.api.function.Executable() {
                        public void execute() {
                            captured.verifyTargetProcess("com.qinggan.app.setting");
                        }
                    });
        }
        assertTrue(I18nRuAdmission.parseProbe(preflight("setting-a9")).isSettingOwner());
    }

    @Test
    void mixedOwnersAndCrossedVariantTuplesFailBeforeExecution() throws Exception {
        final org.json.JSONArray mixed =
                new org.json.JSONArray().put(preflight("setting-a9")).put(launcher("launcher-a9"));
        assertThrows(
                Exception.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAdmission.parseBatch(mixed);
                    }
                });
        for (final JSONObject wrong :
                new JSONObject[] {
                    launcher("launcher-a9")
                            .put("overlayPackage", "ru.voboost.translation.launcher.a11"),
                    launcher("launcher-a9").put("targetPackage", "com.qinggan.app.launcher:remote"),
                    launcher("launcher-a9").put("profile", "launcher-any")
                }) {
            assertThrows(
                    IllegalArgumentException.class,
                    new org.junit.jupiter.api.function.Executable() {
                        public void execute() {
                            I18nRuAdmission.parseProbe(wrong);
                        }
                    });
        }
    }

    @Test
    void launcherReadbackKeepsGenerationAndRevisionAuthority() throws Exception {
        JSONObject raw = launcher("launcher-a9").put("phase", "readback").put("omsEnabled", true);
        final I18nRuAdmission value = I18nRuAdmission.parseProbe(raw);
        JSONObject event =
                I18nRuAgent.probeEvent(
                        value, 1, new JSONObject().put("language", "Russian"), HASH, 9L);
        assertEquals("com.qinggan.app.launcher", event.getString("targetPackage"));
        assertEquals(9L, event.getLong("documentGeneration"));
        assertFalse(value.mayPublishRussian());
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() {
                        value.verifyCodeGeneration(new String(new char[64]).replace('\0', 'b'));
                    }
                });
    }

    @Test
    void mixedOwnerProbeArrayMakesNoResourceCalls() throws Exception {
        final I18nRuAdmission[] requests =
                new I18nRuAdmission[] {
                    I18nRuAdmission.parseProbe(preflight("setting-a9")),
                    I18nRuAdmission.parseProbe(launcher("launcher-a9"))
                };
        final int[] calls = {0};
        final I18nRuResourceProbe.BatchAccess access =
                new I18nRuResourceProbe.BatchAccess() {
                    public void validate(I18nRuAdmission request) {
                        calls[0]++;
                    }

                    public int probe(I18nRuAdmission request) {
                        calls[0]++;
                        return 1;
                    }
                };
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.batch(requests, access);
                    }
                });
        assertEquals(0, calls[0]);
    }

    @Test
    void launcherRoleNeverResolvesSettingLanguageControls() throws Exception {
        final java.util.List<String> names = new java.util.ArrayList<String>();
        final ClassLoader loader =
                new ClassLoader(null) {
                    @Override
                    protected Class<?> loadClass(String name, boolean resolve)
                            throws ClassNotFoundException {
                        names.add(name);
                        throw new ClassNotFoundException(name);
                    }
                };
        assertThrows(
                ClassNotFoundException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAgent.verifyOwnerCapabilities("com.qinggan.app.launcher", loader);
                    }
                });
        assertEquals(
                java.util.Collections.singletonList(
                        "com.qinggan.app.launcher.activity.MainActivity"),
                names);
        names.clear();
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() throws Exception {
                        I18nRuAgent.verifyOwnerCapabilities("foreign.process", loader);
                    }
                });
        assertTrue(names.isEmpty());
    }
}
