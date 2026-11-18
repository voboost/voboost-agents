package ru.voboost.i18n;

import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.w3c.dom.Element;

/** Resource meaning/format selection; no firmware identity enumeration. */
public final class I18nInventory {
    private I18nInventory() {}
    public static JSONObject build(List<Path> basePaths, List<Path> englishPaths, List<Path> sourceEnglishPaths,
            List<Path> sourceRussianPaths, JSONObject policy, List<Path> correctionsPaths, Path output) throws Exception {
        SortedMap<String, Element> base = I18nResources.inventory(basePaths), en = I18nResources.inventory(englishPaths),
            sourceEn = I18nResources.inventory(sourceEnglishPaths), sourceRu = I18nResources.inventory(sourceRussianPaths),
            corrections = I18nResources.inventory(correctionsPaths), completed = new TreeMap<>();
        JSONArray preserved = new JSONArray();
        JSONObject nonUi = policy.optJSONObject("preserveResources"); if (nonUi == null) nonUi = new JSONObject();
        for (String key : new TreeSet<>(nonUi.keySet())) {
            I18nResources.require(base.containsKey(key), "preserved-resource-missing:"+key);
            JSONObject rule = nonUi.getJSONObject(key); checkExpected(base.get(key), rule, "preserved-resource-changed:"+key);
            preserved.put(preserved(key, base.get(key), rule.getString("kind")));
        }
        for (String key : en.keySet()) if (base.containsKey(key) && !nonUi.has(key)) completed.put(key, en.get(key));
        JSONObject rules = policy.optJSONObject("englishCorrections"); if (rules == null) rules = new JSONObject();
        I18nResources.require(corrections.keySet().equals(rules.keySet()), "english-correction-key-set-changed");
        for (String key : corrections.keySet()) {
            I18nResources.require(completed.containsKey(key), "english-correction-source-missing:"+key);
            checkExpected(completed.get(key), rules.getJSONObject(key), "english-correction-source-changed:"+key);
            I18nResources.validate(base.get(key), corrections.get(key), key);
            completed.put(key, corrections.get(key));
        }
        Set<String> missing = new TreeSet<>(base.keySet()); missing.removeAll(completed.keySet()); missing.removeAll(nonUi.keySet());
        JSONObject missingRules = policy.getJSONObject("missingEnglish");
        I18nResources.require(missing.equals(missingRules.keySet()), "source-policy-missing-key-set-changed");
        for (String key : missing) {
            JSONObject rule = missingRules.getJSONObject(key); checkExpected(base.get(key), rule, "source-policy-resource-changed:"+key);
            switch (rule.getString("kind")) {
                case "verified-base-english": completed.put(key, base.get(key)); break;
                case "machine-grammar": preserved.put(preserved(key, base.get(key), "machine-grammar")); break;
                default: throw new IllegalArgumentException("unknown-source-policy:"+key);
            }
        }
        SortedMap<String, Element> russian = new TreeMap<>(); JSONArray choices = new JSONArray();
        JSONObject exclusions = policy.optJSONObject("russianExclusions"); if (exclusions == null) exclusions = new JSONObject();
        for (String key : completed.keySet()) {
            Element candidate = sourceRu.get(key), english = completed.get(key), donorEnglish = sourceEn.get(key);
            String reason = null;
            if (exclusions.has(key)) {
                I18nResources.require(candidate != null, "russian-exclusion-source-missing:"+key);
                checkExpected(candidate, exclusions.getJSONObject(key), "russian-exclusion-source-changed:"+key);
                reason = exclusions.getJSONObject(key).getString("reason");
            } else if (candidate == null || donorEnglish == null) reason = "source-locale-missing";
            else if (!I18nResources.meaning(english).equals(I18nResources.meaning(donorEnglish))) reason = "english-meaning-differs";
            else {
                try { I18nResources.validate(english, candidate, key); }
                catch (IllegalArgumentException invalid) { reason = "format-contract-differs"; }
            }
            if (reason == null) russian.put(key, candidate);
            choices.put(new JSONObject().put("resource", key).put("source", reason == null ? "ru" : "en")
                .put("reason", reason == null ? "matching-oem-english-and-resource-name" : reason));
        }
        I18nResources.require(!Files.exists(output), "output-already-exists"); Files.createDirectories(output);
        I18nResources.writeXml(output.resolve("english.xml"), completed.values()); I18nResources.writeXml(output.resolve("russian.xml"), russian.values());
        JSONObject result = new JSONObject().put("schema",1).put("scope","complete-ui-owner").put("baseResources",base.size()).put("uiResources",completed.size())
            .put("russianResources",russian.size()).put("englishFallbackResources",completed.size()-russian.size()).put("preservedResources",preserved).put("resources",choices);
        I18nResources.writeJson(output.resolve("inventory.json"), result); return result;
    }
    private static void checkExpected(Element value, JSONObject rule, String reason) {
        I18nResources.require(rule.has("expectedSource") && I18nResources.xml(value).equals(rule.getString("expectedSource")), reason);
    }
    private static JSONObject preserved(String key, Element element, String kind) {
        return new JSONObject().put("resource",key).put("action","preserve-oem").put("kind",kind).put("expectedSource",I18nResources.xml(element));
    }

    /** One-time schema conversion using concrete retained resource bodies, never identity digests. */
    public static JSONObject structuralPolicy(JSONObject old, List<Path> basePaths, List<Path> enPaths, List<Path> ruPaths) throws Exception {
        SortedMap<String,Element> base = I18nResources.inventory(basePaths), en = I18nResources.inventory(enPaths), ru = I18nResources.inventory(ruPaths);
        JSONObject out = new JSONObject().put("schemaVersion",1);
        for (String group : List.of("missingEnglish","preserveResources","englishCorrections","russianExclusions")) {
            JSONObject input = old.optJSONObject(group), values = new JSONObject();
            if (input == null) input = new JSONObject();
            for (String key : new TreeSet<>(input.keySet())) {
                JSONObject original = input.getJSONObject(key), value = new JSONObject();
                for (String attr : List.of("kind","reason")) if (original.has(attr)) value.put(attr,original.get(attr));
                Element element = (group.equals("englishCorrections") ? en : group.equals("russianExclusions") ? ru : base).get(key);
                I18nResources.require(element != null,"policy-resource-missing:"+key);
                value.put("expectedSource",I18nResources.xml(element)); values.put(key,value);
            }
            out.put(group,values);
        }
        return out;
    }
}
