package ru.voboost.agents.i18n.ru;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONObject;

/** Typed root-owned observation; presence of an enabled agent is not admission. */
public final class I18nRuAdmission {
    private static final String FIELDS =
            ",schema,generation,observedGeneration,targetPackage,overlayPackage,scope,enabled,omsEnabled,expectedReadback,profile,";
    public final String agentId;
    public final String language;
    public final String phase;
    public final String profile;
    public final long probeRevision;
    public final String generation;
    public final String targetPackage;
    public final String overlayPackage;
    public final Map<String, String> expectedReadback;
    public final boolean complete;

    private I18nRuAdmission(JSONObject input) {
        this(input, false);
    }

    private I18nRuAdmission(JSONObject input, boolean probe) {
        this("i18n-ru", input, probe);
    }

    private I18nRuAdmission(String owner, JSONObject input, boolean probe) {
        if (!"i18n-ru".equals(owner) && !"i18n-en".equals(owner)) reject("unsupported-agent");
        agentId = owner;
        language = "i18n-en".equals(owner) ? "en" : "ru";
        for (Iterator<String> keys = input.keys(); keys.hasNext(); ) {
            String key = keys.next();
            if (!key.matches("[A-Za-z][A-Za-z0-9]*")
                    || !(FIELDS + (probe ? "phase,profile,probeRevision," : ""))
                            .contains("," + key + ",")) reject("unknown-field");
        }
        if (!(input.opt("schema") instanceof Integer) || input.optInt("schema") != 1)
            reject("schema");
        phase = probe ? text(input, "phase") : null;
        if ("en".equals(language) && ("current".equals(phase) || "current-zh".equals(phase)))
            reject("probe-input-invalid");
        profile = text(input, "profile");
        if (!profile.matches("[a-z0-9][a-z0-9-]{0,63}")) reject("profile-invalid");
        Object revision = input.opt("probeRevision");
        probeRevision =
                probe && (revision instanceof Long || revision instanceof Integer)
                        ? ((Number) revision).longValue()
                        : -1;
        if (probe
                && (!("preflight".equals(phase)
                                || "readback".equals(phase)
                                || "current".equals(phase)
                                || "current-en".equals(phase)
                                || "current-zh".equals(phase))
                        || probeRevision < 0)) reject("probe-input-invalid");
        generation = digest(input, "generation");
        if (!generation.equals(digest(input, "observedGeneration"))) reject("stale-generation");
        targetPackage = text(input, "targetPackage");
        overlayPackage = text(input, "overlayPackage");
        boolean supported = false;
        String baseProfile =
                "en".equals(language) && profile.startsWith("en-") ? profile.substring(3) : profile;
        for (String[] tuple :
                new String[][] {
                    {"com.qinggan.app.setting", "setting-a9", "ru.voboost.translation.setting"},
                    {
                        "com.qinggan.app.setting",
                        "setting-a11",
                        "ru.voboost.translation.setting.a11"
                    },
                    {"com.qinggan.app.launcher", "launcher-a9", "ru.voboost.translation.launcher"},
                    {
                        "com.qinggan.app.launcher",
                        "launcher-a11",
                        "ru.voboost.translation.launcher.a11"
                    },
                    {
                        "com.qinggan.app.vehiclesetting",
                        "vehiclesetting-a9",
                        "ru.voboost.translation.vehiclesetting"
                    },
                    {
                        "com.qinggan.app.vehiclesetting",
                        "vehiclesetting-a11",
                        "ru.voboost.translation.vehiclesetting.a11"
                    },
                    {
                        "com.qinggan.app.settingnewwork",
                        "settingnetwork-a9",
                        "ru.voboost.translation.settingnetwork"
                    },
                    {
                        "com.qinggan.app.settingnewwork",
                        "settingnetwork-a11",
                        "ru.voboost.translation.settingnetwork.a11"
                    },
                    {"com.qinggan.systemui", "systemui-a9", "ru.voboost.translation.systemui"},
                    {"com.qinggan.systemui", "systemui-a11", "ru.voboost.translation.systemui.a11"},
                    {
                        "com.qinggan.bluetoothphone",
                        "bluetoothphone-a9",
                        "ru.voboost.translation.bluetoothphone"
                    },
                    {
                        "com.qinggan.bluetoothphone",
                        "bluetoothphone-a11",
                        "ru.voboost.translation.bluetoothphone.a11"
                    },
                    {"com.qinggan.media", "media-a9", "ru.voboost.translation.media"},
                    {"com.qinggan.media", "media-a11", "ru.voboost.translation.media.a11"}
                }) {
            if (tuple[0].equals(targetPackage)
                    && tuple[1].equals(baseProfile)
                    && ("en".equals(language) ? "en-" + baseProfile : baseProfile).equals(profile)
                    && (tuple[2] + ("en".equals(language) ? ".en" : "")).equals(overlayPackage))
                supported = true;
        }
        if (!supported) reject("unsupported-owner");
        if ("en".equals(language)
                && !("en-setting-a11".equals(profile)
                        || "en-launcher-a9".equals(profile)
                        || "en-launcher-a11".equals(profile)
                        || "en-systemui-a9".equals(profile)
                        || "en-media-a9".equals(profile)
                        || "en-media-a11".equals(profile))) reject("unsupported-owner");
        if (!probe && !Boolean.TRUE.equals(input.opt("enabled"))) reject("overlay-not-enabled");
        if (probe) {
            if (!Boolean.valueOf(!"preflight".equals(phase)).equals(input.opt("omsEnabled")))
                reject("probe-oms-phase");
        } else if (!Boolean.TRUE.equals(input.opt("omsEnabled"))) reject("oms-not-enabled");
        String scope = text(input, "scope");
        if ("en".equals(language)
                ? !"english-delta".equals(scope)
                : !"complete-ui-owner".equals(scope) && !"admission-subset".equals(scope))
            reject("scope");
        complete = "complete-ui-owner".equals(scope) || "english-delta".equals(scope);
        Object raw = input.opt("expectedReadback");
        if (!(raw instanceof JSONObject)) reject("readback-required");
        JSONObject values = (JSONObject) raw;
        if (values.length() == 0 || values.length() > 64) reject("readback-size");
        Map<String, String> copy = new LinkedHashMap<String, String>();
        for (Iterator<String> names = values.keys(); names.hasNext(); ) {
            String name = names.next();
            if (!name.matches(
                    "en".equals(language)
                            ? "(?:string|array|plurals)/[A-Za-z_][A-Za-z0-9_.]*"
                            : "[A-Za-z_][A-Za-z0-9_.]*")) reject("readback-name");
            Object value = values.opt(name);
            if (!(value instanceof String)
                    || ((String) value).isEmpty()
                    || ((String) value).length() > 16384) reject("readback-value");
            copy.put(name, (String) value);
        }
        expectedReadback = Collections.unmodifiableMap(copy);
    }

    public static I18nRuAdmission parse(JSONObject input) {
        if (input == null) reject("observation-required");
        return new I18nRuAdmission(input);
    }

    public static I18nRuAdmission parseProbe(JSONObject input) {
        if (input == null) reject("observation-required");
        return new I18nRuAdmission(input, true);
    }

    /** A live read-only request cannot replace or expand the admitted resource authority. */
    public static I18nRuAdmission currentProbe(I18nRuAdmission admitted, JSONObject value) {
        I18nRuAdmission probe =
                parseFor(admitted == null ? "i18n-ru" : admitted.agentId, value, true);
        if (admitted == null
                || !admitted.isComplete()
                || !probe.complete
                || !probe.isCurrent()
                || probe.probeRevision <= 0
                || !admitted.generation.equals(probe.generation)
                || !admitted.agentId.equals(probe.agentId)
                || !admitted.profile.equals(probe.profile)
                || !admitted.targetPackage.equals(probe.targetPackage)
                || !admitted.overlayPackage.equals(probe.overlayPackage)
                || !admitted.expectedReadback.equals(probe.expectedReadback))
            reject("current-probe-authority");
        return probe;
    }

    public static I18nRuAdmission[] parseBatch(org.json.JSONArray input) throws Exception {
        return parseBatchFor("i18n-ru", input);
    }

    public static I18nRuAdmission parseFor(String owner, JSONObject input, boolean probe) {
        if (input == null) reject("observation-required");
        return new I18nRuAdmission(owner, input, probe);
    }

    public static I18nRuAdmission[] parseBatchFor(String owner, org.json.JSONArray input)
            throws Exception {
        if (input == null || input.length() < 1 || input.length() > 2) reject("batch-size");
        I18nRuAdmission[] result = new I18nRuAdmission[input.length()];
        java.util.Set<String> profiles = new java.util.HashSet<String>();
        for (int i = 0; i < result.length; i++) {
            result[i] = parseFor(owner, input.getJSONObject(i), true);
            if (!"preflight".equals(result[i].phase)
                    || !result[i].complete
                    || !profiles.add(result[i].profile)
                    || i > 0
                            && (!result[0].targetPackage.equals(result[i].targetPackage)
                                    || !result[0].generation.equals(result[i].generation)
                                    || result[0].probeRevision != result[i].probeRevision))
                reject("batch-binding");
        }
        return result;
    }

    public boolean isCurrent() {
        return "current".equals(phase) || "current-en".equals(phase) || "current-zh".equals(phase);
    }

    public boolean isSettingOwner() {
        return "com.qinggan.app.setting".equals(targetPackage);
    }

    public void verifyTargetProcess(String actualPackage) {
        if (!targetPackage.equals(actualPackage)) reject("resource-process-mismatch");
    }

    public void verifyCodeGeneration(String actual) {
        if (actual == null || !actual.matches("[0-9a-f]{64}") || !generation.equals(actual))
            reject("code-generation-mismatch");
    }

    /** A five-key admission probe cannot authorize publishing a system RU option. */
    public boolean mayPublishRussian() {
        return "ru".equals(language) && isComplete();
    }

    public boolean isComplete() {
        return complete && phase == null;
    }

    private static String digest(JSONObject input, String key) {
        String value = text(input, key);
        if (!value.matches("[0-9a-f]{64}")) reject("invalid-digest");
        return value;
    }

    private static String text(JSONObject input, String key) {
        Object raw = input.opt(key);
        if (!(raw instanceof String)) reject("string-required");
        String value = (String) raw;
        if (value.isEmpty() || value.length() > 4096) reject("string-size");
        return value;
    }

    private static void reject(String reason) {
        throw new IllegalArgumentException("i18n-resource-admission-" + reason);
    }
}
