package ru.voboost.agents.i18n.en;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.i18n.ru.I18nRuAdmission;

class I18nEnAdmissionTestUnit {
    private static JSONObject admission() throws Exception {
        String generation = new String(new char[64]).replace('\0', 'a');
        return new JSONObject()
                .put("schema", 1)
                .put("generation", generation)
                .put("observedGeneration", generation)
                .put("targetPackage", "com.qinggan.app.setting")
                .put("profile", "en-setting-a11")
                .put("overlayPackage", "ru.voboost.translation.setting.a11.en")
                .put("scope", "english-delta")
                .put("enabled", true)
                .put("omsEnabled", true)
                .put("expectedReadback", new JSONObject().put("string/language", "Language"));
    }

    @Test
    void englishAdmitsItsOwnTupleWithoutPublishingRussianCapability() throws Exception {
        I18nRuAdmission english = I18nRuAdmission.parseFor("i18n-en", admission(), false);
        assertTrue(english.isComplete());
        assertFalse(english.mayPublishRussian());
        assertEquals("en", english.language);
        assertEquals("i18n-en", english.agentId);
        assertThrows(IllegalArgumentException.class, () -> I18nRuAdmission.parse(admission()));
    }

    @Test
    void crossingRussianOrEnglishResourceIdentitiesIsRejected() throws Exception {
        JSONObject wrongPackage =
                admission().put("overlayPackage", "ru.voboost.translation.setting");
        assertThrows(
                IllegalArgumentException.class,
                () -> I18nRuAdmission.parseFor("i18n-en", wrongPackage, false));
        JSONObject wrongProfile = admission().put("profile", "setting-a9");
        assertThrows(
                IllegalArgumentException.class,
                () -> I18nRuAdmission.parseFor("i18n-en", wrongProfile, false));
        JSONObject wrongOwner = admission().put("targetPackage", "com.qinggan.app.vehiclesetting");
        assertThrows(
                IllegalArgumentException.class,
                () -> I18nRuAdmission.parseFor("i18n-en", wrongOwner, false));
    }

    @Test
    void emptyProfileAndFullEnglishScopeCannotBecomeDeltaAdmission() throws Exception {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        I18nRuAdmission.parseFor(
                                "i18n-en", admission().put("scope", "complete-ui-owner"), false));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        I18nRuAdmission.parseFor(
                                "i18n-en",
                                admission()
                                        .put("profile", "en-setting-a9")
                                        .put("overlayPackage", "ru.voboost.translation.setting.en"),
                                false));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        I18nRuAdmission.parseFor(
                                "i18n-en",
                                admission()
                                        .put(
                                                "expectedReadback",
                                                new JSONObject().put("language", "Language")),
                                false));
    }
}
