package ru.voboost.i18n;

import java.nio.file.*;
import java.util.*;
import org.json.*;
import org.w3c.dom.Element;

/** Explicit resource-owner input audit. Source bodies are evidence, not firmware identity. */
public final class I18nOwnerInputs {
    private I18nOwnerInputs() {}
    public static List<Path> resources(Path root, String locale) {
        List<Path> paths = new ArrayList<>();
        for (String name : List.of("strings.xml", "arrays.xml", "plurals.xml")) {
            Path path = root.resolve(locale).resolve(name);
            if (Files.isRegularFile(path)) paths.add(path);
        }
        I18nResources.require(!paths.isEmpty(), "missing-owner-locale:" + locale);
        return paths;
    }
    public static JSONObject audit(Path root) throws Exception {
        SortedMap<String,Element> base = I18nResources.inventory(resources(root,"values"));
        SortedMap<String,Element> english = I18nResources.inventory(resources(root,"values-en"));
        SortedMap<String,Element> russian = I18nResources.inventory(resources(root,"values-ru"));
        JSONArray missing = new JSONArray(), nonLatin = new JSONArray(), arrays = new JSONArray();
        for (String key : base.keySet()) {
            Element value = base.get(key), en = english.get(key);
            if (en == null) missing.put(new JSONObject().put("resource",key).put("source",I18nResources.xml(value)));
            if (I18nResources.type(value).equals("array")) arrays.put(new JSONObject().put("resource",key).put("base",I18nResources.xml(value)).put("english",en == null ? JSONObject.NULL : I18nResources.xml(en)));
            if (en != null && en.getTextContent().codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.CYRILLIC || Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN))
                nonLatin.put(new JSONObject().put("resource",key).put("english",I18nResources.xml(en)));
        }
        return new JSONObject().put("baseResources",base.size()).put("englishResources",english.size()).put("russianResources",russian.size()).put("missingEnglish",missing).put("nonEnglishCandidates",nonLatin).put("arrays",arrays);
    }
    public static void main(String[] args) throws Exception {
        I18nResources.require(args.length == 3 && args[0].equals("audit"), "usage: audit <res-root> <output-json>");
        Path output = Path.of(args[2]);
        I18nResources.require(!Files.exists(output),"output-already-exists");
        I18nResources.writeJson(output,audit(Path.of(args[1])));
    }
}
