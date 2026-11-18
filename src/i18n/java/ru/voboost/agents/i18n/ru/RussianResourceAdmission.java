package ru.voboost.agents.i18n.ru;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONObject;

/** Typed root-owned observation; presence of an enabled agent is not admission. */
public final class RussianResourceAdmission {
    public static final String A9_SETTING_SHA256 =
            "93ecb87389b62d8cdeb38c3ee19d41902addcbc36b79845c69981de26f6f30d3";
    private static final String FIELDS =
            ",schema,generation,observedGeneration,targetPackage,targetApkSha256,overlayPackage,overlaySha256,ledgerSha256,scope,enabled,idmapVerified,readback,";
    public final String generation;
    public final String targetPackage;
    public final String targetApkSha256;
    public final String overlayPackage;
    public final String overlaySha256;
    public final String ledgerSha256;
    public final Map<String, String> readback;
    public final boolean complete;

    private RussianResourceAdmission(JSONObject input) {
        for (Iterator<String> keys = input.keys(); keys.hasNext(); ) {
            String key = keys.next();
            if (!key.matches("[A-Za-z][A-Za-z0-9]*") || !FIELDS.contains("," + key + ","))
                reject("unknown-field");
        }
        if (!(input.opt("schema") instanceof Integer) || input.optInt("schema") != 1)
            reject("schema");
        generation = digest(input, "generation");
        if (!generation.equals(digest(input, "observedGeneration"))) reject("stale-generation");
        targetPackage = text(input, "targetPackage");
        targetApkSha256 = digest(input, "targetApkSha256");
        overlayPackage = text(input, "overlayPackage");
        overlaySha256 = digest(input, "overlaySha256");
        ledgerSha256 = digest(input, "ledgerSha256");
        if (!"com.qinggan.app.setting".equals(targetPackage)
                || !A9_SETTING_SHA256.equals(targetApkSha256)
                || !"ru.voboost.translation.setting".equals(overlayPackage))
            reject("unsupported-owner");
        if (!Boolean.TRUE.equals(input.opt("enabled"))) reject("overlay-not-enabled");
        if (!Boolean.TRUE.equals(input.opt("idmapVerified"))) reject("idmap-not-verified");
        String scope = text(input, "scope");
        if (!"complete-ui-owner".equals(scope) && !"admission-subset".equals(scope))
            reject("scope");
        complete = "complete-ui-owner".equals(scope);
        Object raw = input.opt("readback");
        if (!(raw instanceof JSONObject)) reject("readback-required");
        JSONObject values = (JSONObject) raw;
        if (values.length() == 0 || values.length() > 64) reject("readback-size");
        Map<String, String> copy = new LinkedHashMap<String, String>();
        for (Iterator<String> names = values.keys(); names.hasNext(); ) {
            String name = names.next();
            if (!name.matches("[A-Za-z_][A-Za-z0-9_.]*")) reject("readback-name");
            copy.put(name, text(values, name));
        }
        readback = Collections.unmodifiableMap(copy);
    }

    public static RussianResourceAdmission parse(JSONObject input) {
        if (input == null) reject("observation-required");
        return new RussianResourceAdmission(input);
    }

    /** A five-key admission probe cannot authorize publishing a system RU option. */
    public boolean mayPublishRussian() {
        return complete;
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
