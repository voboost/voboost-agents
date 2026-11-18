package ru.voboost.i18n;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

import org.json.JSONArray;
import org.json.JSONObject;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** Source candidate selection; Android Resources decides actual target admission. */
public final class I18nEnglishDelta {
    private I18nEnglishDelta() {}

    static final class Selection {
        final SortedMap<String, Element> replacements = new TreeMap<>();
        final SortedMap<String, Element> nativeValues = new TreeMap<>();
        final SortedMap<String, String> excluded = new TreeMap<>();
        int preservedEnglish;

        JSONObject report() {
            JSONObject types = new JSONObject().put("string", 0).put("array", 0).put("plurals", 0);
            for (String key : replacements.keySet()) {
                String type = key.substring(0, key.indexOf('/'));
                types.put(type, types.getInt(type) + 1);
            }
            return new JSONObject().put("scope", "native-english-correction-candidates")
                    .put("replacementResources", replacements.size()).put("replacementTypes", types)
                    .put("replacementKeys", new JSONArray(replacements.keySet()))
                    .put("preservedNativeEnglishResources", preservedEnglish).put("excluded", new JSONObject(excluded));
        }
    }

    static Selection select(SortedMap<String, Element> nativeEnglish, SortedMap<String, Element> prepared,
            Set<String> qualified) {
        Selection result = new Selection();
        for (String key : prepared.keySet()) {
            try {
                Set<String> dependencies = new HashSet<>();
                Element nativeValue = englishForms(resolve(nativeEnglish, key, new HashSet<String>(), dependencies));
                I18nResources.require(!nativeValue.getTextContent().contains("\\u"), "native-escape-resolution-unverified");
                if (!hasHan(nativeValue.getTextContent())) { result.preservedEnglish++; continue; }
                if (dependencies.stream().anyMatch(qualified::contains)) throw new IllegalArgumentException("additional-native-qualifier-unverified");
                Element correction = resolve(prepared, key, new HashSet<String>(), new HashSet<String>());
                Element replacement = merge(nativeValue, correction, key);
                I18nResources.validate(nativeValue, replacement, key);
                result.nativeValues.put(key, nativeValue);
                result.replacements.put(key, replacement);
            } catch (IllegalArgumentException unsupported) {
                result.excluded.put(key, unsupported.getMessage());
            }
        }
        return result;
    }

    private static Element merge(Element nativeValue, Element prepared, String key) {
        String type = I18nResources.type(nativeValue);
        I18nResources.require(type.equals(I18nResources.type(prepared)), "resource-type-mismatch:" + key);
        if ("string".equals(type)) {
            I18nResources.require(!hasHan(prepared.getTextContent()), "prepared-English-still-Han");
            return (Element) prepared.cloneNode(true);
        }
        Element output = (Element) nativeValue.cloneNode(true);
        List<Element> nativeItems = I18nResources.children(nativeValue), translations = I18nResources.children(prepared);
        if ("array".equals(type)) {
            I18nResources.require(nativeItems.size() == translations.size(), "array-length-mismatch:" + key);
            List<Element> outputItems = I18nResources.children(output);
            for (int i = 0; i < nativeItems.size(); i++) {
                String text = nativeItems.get(i).getTextContent();
                if ("array".equals(nativeValue.getTagName()) && text.trim().matches("[-+]?[0-9]+(?:[.][0-9]+)?"))
                    throw new IllegalArgumentException("typed-array-unverified");
                if (hasHan(text)) {
                    I18nResources.require(!hasHan(translations.get(i).getTextContent()), "prepared-English-still-Han");
                    body(outputItems.get(i), translations.get(i));
                }
            }
            return output;
        }
        I18nResources.require("plurals".equals(type), "native-resource-type-unsupported");
        Map<String, Element> nativeQuantities = quantities(nativeItems), preparedQuantities = quantities(translations);
        I18nResources.require(nativeQuantities.containsKey("other") && preparedQuantities.containsKey("other"), "plural-other-required");
        while (output.hasChildNodes()) output.removeChild(output.getFirstChild());
        // English selects one for 1 and other for 0/2; unsupported categories are not guessed.
        for (String quantity : List.of("one", "other")) {
            Element original = nativeQuantities.getOrDefault(quantity, nativeQuantities.get("other"));
            Element chosen = original;
            if (hasHan(original.getTextContent())) chosen = preparedQuantities.getOrDefault(quantity, preparedQuantities.get("other"));
            I18nResources.require(!hasHan(chosen.getTextContent()), "prepared-English-still-Han");
            Element item = (Element) output.getOwnerDocument().importNode(chosen, true);
            item.setAttribute("quantity", quantity);
            output.appendChild(item);
        }
        return output;
    }

    private static Map<String, Element> quantities(List<Element> items) {
        Map<String, Element> values = new TreeMap<>();
        for (Element item : items) I18nResources.require(values.putIfAbsent(item.getAttribute("quantity"), item) == null, "duplicate-plural-quantity");
        return values;
    }

    private static Element englishForms(Element source) {
        if (!"plurals".equals(I18nResources.type(source))) return source;
        Map<String, Element> values = quantities(I18nResources.children(source));
        I18nResources.require(values.containsKey("other"), "plural-other-required");
        Element result = (Element) source.cloneNode(true);
        while (result.hasChildNodes()) result.removeChild(result.getFirstChild());
        for (String quantity : List.of("one", "other")) {
            Element item = (Element) result.getOwnerDocument().importNode(values.getOrDefault(quantity, values.get("other")), true);
            item.setAttribute("quantity", quantity);
            result.appendChild(item);
        }
        return result;
    }

    private static void body(Element target, Element source) {
        while (target.hasChildNodes()) target.removeChild(target.getFirstChild());
        for (Node child = source.getFirstChild(); child != null; child = child.getNextSibling())
            target.appendChild(target.getOwnerDocument().importNode(child, true));
    }

    private static Element resolve(SortedMap<String, Element> values, String key, Set<String> path, Set<String> dependencies) {
        I18nResources.require(path.add(key), "native-alias-cycle");
        dependencies.add(key);
        Element source = values.get(key);
        I18nResources.require(source != null, "native-resource-missing");
        String reference = source.getTextContent().trim();
        Element result;
        if (I18nResources.children(source).isEmpty() && reference.startsWith("@")) {
            String target = reference.substring(1);
            I18nResources.require(target.matches("(?:string|array|plurals)/[A-Za-z_][A-Za-z0-9_.]*"), "native-external-alias-unverified");
            I18nResources.require(target.substring(0, target.indexOf('/')).equals(key.substring(0, key.indexOf('/'))), "native-alias-type-mismatch");
            result = resolve(values, target, path, dependencies);
            result.setAttribute("name", key.substring(key.indexOf('/') + 1));
        } else {
            result = (Element) source.cloneNode(true);
            for (Element child : I18nResources.children(result)) {
                String value = child.getTextContent().trim();
                if (I18nResources.children(child).isEmpty() && value.startsWith("@")) {
                    String target = value.substring(1);
                    I18nResources.require(target.matches("string/[A-Za-z_][A-Za-z0-9_.]*"), "native-item-alias-unverified");
                    body(child, resolve(values, target, path, dependencies));
                }
            }
        }
        path.remove(key);
        return result;
    }

    static boolean hasHan(String text) {
        return text.codePoints().anyMatch(code -> Character.UnicodeScript.of(code) == Character.UnicodeScript.HAN);
    }

    static void validateReadback(JSONObject nativeValues, JSONObject corrected) {
        I18nResources.require(!nativeValues.isEmpty() && nativeValues.length() <= 64 && nativeValues.keySet().equals(corrected.keySet()), "english-delta-readback-inventory");
        for (String key : nativeValues.keySet()) {
            String nativeValue = nativeValues.getString(key), correctedValue = corrected.getString(key);
            I18nResources.require(key.length() <= 256
                    && nativeValue.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 4096
                    && correctedValue.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 4096,
                    "english-delta-readback-bound");
            List<String> before = leaves(key, nativeValue), after = leaves(key, correctedValue);
            I18nResources.require(before.size() == after.size(), "english-delta-leaf-count");
            boolean changed = false;
            for (int i = 0; i < before.size(); i++) {
                if (hasHan(before.get(i))) {
                    I18nResources.require(!after.get(i).isBlank() && !hasHan(after.get(i)), "english-delta-correction-invalid");
                    changed = true;
                } else I18nResources.require(before.get(i).equals(after.get(i)), "english-delta-native-English-changed");
            }
            I18nResources.require(changed, "english-delta-no-Chinese-leaf");
        }
    }

    private static List<String> leaves(String key, String value) {
        I18nResources.require(key.matches("(?:string|array|plurals)/[A-Za-z_][A-Za-z0-9_.]*"), "english-delta-resource-key");
        if (key.startsWith("string/")) return List.of(value);
        List<String> result = new ArrayList<>();
        if (key.startsWith("array/")) {
            JSONArray items = new JSONArray(value);
            for (Object item : items) { I18nResources.require(item instanceof String, "english-delta-non-text-array"); result.add((String) item); }
        } else {
            JSONObject forms = new JSONObject(value);
            I18nResources.require(forms.keySet().equals(Set.of("one", "other")), "english-delta-plural-forms");
            result.add(forms.getString("one")); result.add(forms.getString("other"));
        }
        return result;
    }

    static SortedMap<String, Element> nativeEnglish(Path root) throws Exception {
        SortedMap<String, Element> values = resources(root.resolve("values"));
        values.putAll(resources(root.resolve("values-en")));
        return values;
    }

    private static SortedMap<String, Element> resources(Path directory) throws Exception {
        SortedMap<String, Element> result = new TreeMap<>();
        if (!Files.isDirectory(directory)) return result;
        List<Path> files;
        try (var paths = Files.list(directory)) { files = paths.filter(path -> path.toString().endsWith(".xml")).sorted().toList(); }
        result.putAll(I18nResources.inventory(files));
        for (Path file : files) for (Element value : I18nResources.children(I18nResources.parse(file).getDocumentElement())) {
            if ("item".equals(value.getTagName()) && Set.of("string", "array", "plurals").contains(value.getAttribute("type"))) {
                String key = value.getAttribute("type") + "/" + value.getAttribute("name");
                Element alias = value.getOwnerDocument().createElement(value.getAttribute("type"));
                alias.setAttribute("name", value.getAttribute("name"));
                body(alias, value);
                I18nResources.require(result.putIfAbsent(key, alias) == null, "duplicate-native-resource:" + key);
            }
        }
        return result;
    }

    static Set<String> qualifiedKeys(Path root) throws Exception {
        Set<String> result = new HashSet<>(), languages = new HashSet<>(Arrays.asList(Locale.getISOLanguages()));
        List<Path> directories;
        try (var paths = Files.list(root)) { directories = paths.filter(Files::isDirectory).sorted().toList(); }
        for (Path directory : directories) {
            String name = directory.getFileName().toString();
            if (!name.startsWith("values-") || name.equals("values-en")) continue;
            String suffix = name.substring("values-".length());
            String language = suffix.split("-", 2)[0];
            if (!"en".equals(language) && languages.contains(language) && suffix.matches("[a-z]{2}(?:-r[A-Z]{2})?")) continue;
            result.addAll(resources(directory).keySet());
        }
        return result;
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 6 && "materialize".equals(args[0])) {
            materialize(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]), Path.of(args[4]), Path.of(args[5]));
            return;
        }
        I18nResources.require(args.length == 3, "usage: <native-res-root> <prepared-english.xml> <report.json>");
        Path root = Path.of(args[0]);
        Selection selected = select(nativeEnglish(root), I18nResources.inventory(List.of(Path.of(args[1]))), qualifiedKeys(root));
        I18nResources.writeJson(Path.of(args[2]), selected.report());
    }

    public static void materialize(Path nativeRoot, Path source, Path compiler, Path framework, Path temporary) throws Exception {
        SortedMap<String, Element> nativeValues = nativeEnglish(nativeRoot);
        SortedMap<String, Element> prepared = I18nResources.inventory(List.of(source.resolve("english.xml")));
        Set<String> qualified = qualifiedKeys(nativeRoot);
        Selection selection = select(nativeValues, prepared, qualified);
        JSONObject original = I18nResources.readJson(source.resolve("completion-ledger.json"));
        SortedMap<String, Element> witnesses = new TreeMap<>();
        List<String> preferred = new ArrayList<>();
        for (String key : original.getJSONObject("expectedEnglishReadback").keySet()) preferred.add("string/" + key);
        java.util.Collections.sort(preferred);
        preferred.addAll(prepared.keySet());
        for (String key : preferred) {
            if (witnesses.size() == 5) break;
            if (!key.startsWith("string/") || witnesses.containsKey(key)) continue;
            try {
                Set<String> dependencies = new HashSet<>();
                Element value = resolve(nativeValues, key, new HashSet<String>(), dependencies);
                if (!hasHan(value.getTextContent()) && !value.getTextContent().contains("\\u")
                        && dependencies.stream().noneMatch(qualified::contains)) witnesses.put(key, value);
            } catch (IllegalArgumentException unsupported) {
                // An unresolved source is not an English witness.
            }
        }
        I18nResources.require(!witnesses.isEmpty(), "native-English-witness-unavailable");
        SortedMap<String, Element> snapshot = new TreeMap<>(selection.nativeValues);
        snapshot.putAll(witnesses);
        Files.createDirectories(temporary);
        Path work = Files.createTempDirectory(temporary, "native-english-");
        JSONObject compiled;
        try {
            Files.createDirectories(work.resolve("res/values-en"));
            I18nResources.writeXml(work.resolve("res/values-en/strings.xml"), snapshot.values());
            Files.copy(source.resolve("AndroidManifest.xml"), work.resolve("AndroidManifest.xml"));
            compiled = I18nCompiledReadback.read(compiler, I18nBuild.compile(work, compiler, framework));
            I18nResources.require(compiled.keySet().equals(snapshot.keySet()), "native-compiled-inventory-mismatch");
        } finally { I18nBuild.deleteOwnedTree(work); }
        JSONObject nativeReadback = new JSONObject(), englishWitness = new JSONObject();
        for (String key : selection.replacements.keySet()) nativeReadback.put(key, compiled.getString(key));
        for (String key : witnesses.keySet()) englishWitness.put(key.substring("string/".length()), compiled.getString(key));
        JSONObject inputs = new JSONObject().put("schemaVersion", 1).put("scope", "native-english-correction-source")
                .put("sourceProject", nativeRoot.getParent().getParent().getParent().getParent().getFileName().toString())
                .put("deltaKeys", new JSONArray(selection.replacements.keySet())).put("nativeReadback", nativeReadback)
                .put("nativeEnglishReadback", englishWitness).put("preservedNativeEnglishResources", selection.preservedEnglish)
                .put("excluded", new JSONObject(selection.excluded));
        I18nResources.writeXml(source.resolve("english-native.xml"), snapshot.values());
        I18nResources.writeJson(source.resolve("english-delta-ledger.json"), inputs);
    }
}
