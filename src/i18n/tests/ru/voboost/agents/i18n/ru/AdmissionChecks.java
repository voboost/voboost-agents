package ru.voboost.agents.i18n.ru;

import org.json.JSONObject;

/** Dependency-light host checks until the candidate joins the agent quartet. */
public final class AdmissionChecks {
    private static final String HASH = new String(new char[64]).replace('\0', 'a');
    private static int passed;

    private static JSONObject input() throws Exception {
        return new JSONObject()
                .put("schema", 1)
                .put("generation", HASH)
                .put("observedGeneration", HASH)
                .put("targetPackage", "com.qinggan.app.setting")
                .put("targetApkSha256", RussianResourceAdmission.A9_SETTING_SHA256)
                .put("overlayPackage", "ru.voboost.translation.setting")
                .put("overlaySha256", HASH)
                .put("ledgerSha256", HASH)
                .put("scope", "complete-ui-owner")
                .put("enabled", true)
                .put("idmapVerified", true)
                .put("readback", new JSONObject().put("language", "Язык"));
    }

    private static void reject(JSONObject input) {
        try {
            RussianResourceAdmission.parse(input);
        } catch (IllegalArgumentException expected) {
            passed++;
            return;
        }
        throw new AssertionError("invalid admission accepted");
    }

    public static void main(String[] args) throws Exception {
        RussianResourceAdmission valid = RussianResourceAdmission.parse(input());
        if (!valid.mayPublishRussian() || !"Язык".equals(valid.readback.get("language")))
            throw new AssertionError("valid input changed");
        passed++;
        if (RussianResourceAdmission.parse(input().put("scope", "admission-subset"))
                .mayPublishRussian())
            throw new AssertionError("probe admitted as complete translation");
        passed++;
        reject(null);
        reject(input().put("schema", "1"));
        reject(input().put("enabled", "true"));
        reject(input().put("enabled", false));
        reject(input().put("idmapVerified", false));
        reject(input().put("observedGeneration", new String(new char[64]).replace('\0', 'b')));
        reject(input().put("overlaySha256", "bad"));
        reject(input().put("targetPackage", "another.owner"));
        reject(input().put("targetApkSha256", HASH));
        reject(input().put("overlayPackage", "another.overlay"));
        reject(input().put("scope", "full"));
        reject(input().put("readback", new JSONObject()));
        reject(input().put("readback", new JSONObject().put("language", true)));
        reject(input().put("readback", new JSONObject().put("bad/name", "value")));
        reject(input().put("unknown", true));
        reject(input().put("schema,generation", true));
        JSONObject missing = input();
        missing.remove("ledgerSha256");
        reject(missing);
        try {
            valid.readback.put("language", "changed");
            throw new AssertionError("mutable observation");
        } catch (UnsupportedOperationException expected) {
            passed++;
        }
        System.out.println("Admission checks passed: " + passed);
    }
}
