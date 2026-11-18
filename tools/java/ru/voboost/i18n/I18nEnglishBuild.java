package ru.voboost.i18n;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;

import org.json.JSONArray;
import org.json.JSONObject;
import org.w3c.dom.Element;

/** Independent corrections to Chinese leftovers, preserving native English wording. */
public final class I18nEnglishBuild {
    private I18nEnglishBuild() {}

    public static void main(String[] args) throws Exception {
        List<Path> sources = new ArrayList<>();
        Path output = null, russian = null, compiler = null, framework = null;
        for (int i = 0; i < args.length; i += 2) {
            I18nResources.require(i + 1 < args.length, "english-build-argument-pair");
            switch (args[i]) {
                case "--source": sources.add(Path.of(args[i + 1])); break;
                case "--output": output = Path.of(args[i + 1]); break;
                case "--russian-output": russian = Path.of(args[i + 1]); break;
                case "--aapt2": compiler = Path.of(args[i + 1]); break;
                case "--android-jar": framework = Path.of(args[i + 1]); break;
                default: throw new IllegalArgumentException("english-build-argument");
            }
        }
        I18nResources.require(output != null && russian != null && compiler != null && framework != null, "english-build-inputs");
        buildAll(sources, russian, output, compiler, framework);
    }

    public static void buildAll(List<Path> sources, Path russian, Path output, Path compiler, Path framework) throws Exception {
        List<String> names = I18nBuild.profileNames(sources);
        JSONObject original = I18nResources.readJson(russian.resolve("resource-artifacts.json"));
        I18nResources.require(original.optInt("schemaVersion") == 1 && "i18n-ru".equals(original.optString("owner")), "english-build-russian-index");
        JSONArray pairs = original.getJSONArray("artifacts");
        Set<String> actual = new java.util.HashSet<>();
        JSONArray combined = new JSONArray();
        for (Object value : pairs) {
            JSONObject pair = (JSONObject) value;
            String apk = pair.getString("apk");
            I18nResources.require(pair.keySet().equals(Set.of("apk", "ledger"))
                    && apk.endsWith(".apk") && pair.getString("ledger").equals(apk.substring(0, apk.length() - 4) + ".json")
                    && actual.add(apk), "english-build-russian-pair");
            combined.put(new JSONObject(pair.toString()).put("owner", "i18n-ru"));
        }
        I18nResources.require(actual.equals(new java.util.HashSet<>(names.stream().map(name -> name + ".apk").toList())), "english-build-russian-inventory");
        Files.createDirectories(output);
        Path work = Files.createTempDirectory(output, "english-");
        try {
            List<String> published = new ArrayList<>();
            for (int i = 0; i < sources.size(); i++) {
                if (nativeInputs(sources.get(i)).getJSONArray("deltaKeys").isEmpty()) continue;
                String name = names.get(i).replace("resource-i18n-ru-", "resource-i18n-en-");
                build(sources.get(i), work, compiler, framework, name);
                published.add(name);
                combined.put(new JSONObject().put("owner", "i18n-en").put("apk", name + ".apk").put("ledger", name + ".json"));
            }
            // Empty deltas have no resource identity or dummy APK.
            try (var paths = Files.list(output)) {
                for (Path stale : paths.filter(path -> path.getFileName().toString().matches("resource-i18n-en-[a-z0-9-]+\\.(?:apk|json)")).toList()) {
                    String filename = stale.getFileName().toString();
                    String stem = filename.substring(0, filename.lastIndexOf('.'));
                    if (!published.contains(stem)) Files.delete(stale);
                }
            }
            for (String name : published) {
                for (String suffix : List.of(".apk", ".json")) Files.move(work.resolve(name + suffix), output.resolve(name + suffix), StandardCopyOption.REPLACE_EXISTING);
            }
            I18nResources.writeJson(output.resolve("resource-artifacts.json"), new JSONObject().put("schemaVersion", 2).put("artifacts", combined));
        } finally { I18nBuild.deleteOwnedTree(work); }
    }

    public static void build(Path source, Path output, Path compiler, Path framework, String name) throws Exception {
        JSONObject inputs = nativeInputs(source);
        I18nResources.require(name.matches("resource-i18n-en-[a-z0-9]+(?:-[a-z0-9]+)*"), "english-build-artifact-name");
        JSONObject sourceLedger = I18nResources.readJson(source.resolve("completion-ledger.json"));
        Path englishFile = source.resolve("english.xml");
        I18nResources.require(Files.isRegularFile(englishFile), "resource-English-input-required");
        I18nResources.admitResources(englishFile);
        SortedMap<String, Element> english = I18nResources.inventory(List.of(englishFile));
        SortedMap<String, Element> russian = I18nResources.inventory(List.of(source.resolve("strings.xml")));
        I18nResources.require(!english.isEmpty() && english.keySet().equals(russian.keySet()), "resource-English-key-set-mismatch");
        for (String key : english.keySet()) I18nResources.validate(english.get(key), russian.get(key), key);
        I18nResources.require(sourceLedger.optInt("schema") == 1 && "complete-ui-owner".equals(sourceLedger.optString("scope")), "resource-completion-ledger-invalid");
        I18nResources.require(!sourceLedger.has("targetApkSha256") && sourceLedger.has("compatibility"), "resource-compatibility-probes-required");
        I18nResources.require(I18nResources.canonicalJson(sourceLedger.getJSONObject("compatibility")).equals(
                I18nResources.canonicalJson(I18nBuild.compatibility(russian, sourceLedger.getString("targetPackage")))), "resource-compatibility-contract-mismatch");
        Set<String> declared = new java.util.HashSet<>();
        int translated = 0, fallback = 0;
        for (Object value : sourceLedger.getJSONArray("resources")) {
            JSONObject row = (JSONObject) value;
            I18nResources.require(declared.add(row.getString("resource")), "resource-completion-duplicate");
            if ("ru".equals(row.getString("source"))) translated++;
            else if ("en".equals(row.getString("source"))) fallback++;
            else throw new IllegalArgumentException("resource-completion-language");
        }
        I18nResources.require(declared.equals(english.keySet()) && translated == sourceLedger.getInt("russianResources")
                && fallback == sourceLedger.getInt("englishFallbackResources"), "resource-completion-count-mismatch");
        SortedMap<String, Element> nativeValues = I18nResources.inventory(List.of(source.resolve("english-native.xml")));
        I18nEnglishDelta.Selection delta = I18nEnglishDelta.select(nativeValues, english, Set.of());
        Set<String> deltaKeys = new java.util.TreeSet<>();
        for (Object value : inputs.getJSONArray("deltaKeys")) I18nResources.require(value instanceof String && deltaKeys.add((String) value), "english-delta-source-key");
        I18nResources.require(!deltaKeys.isEmpty() && deltaKeys.equals(delta.replacements.keySet())
                && deltaKeys.equals(inputs.getJSONObject("nativeReadback").keySet()), "english-delta-source-inventory");
        String target = sourceLedger.getString("targetPackage");
        String overlay = sourceLedger.getString("overlayPackage") + ".en";
        Element manifest = I18nResources.parse(source.resolve("AndroidManifest.xml")).getDocumentElement();
        I18nResources.require("manifest".equals(manifest.getTagName()) && sourceLedger.getString("overlayPackage").equals(manifest.getAttribute("package")), "resource-manifest-package-mismatch");
        List<Element> overlays = new ArrayList<>(), applications = new ArrayList<>();
        for (Element child : I18nResources.children(manifest)) {
            if ("overlay".equals(child.getTagName())) overlays.add(child);
            else if ("application".equals(child.getTagName())) applications.add(child);
        }
        I18nResources.require(overlays.size() == 1 && target.equals(overlays.get(0).getAttributeNS(I18nResources.ANDROID, "targetPackage")) && "false".equals(overlays.get(0).getAttributeNS(I18nResources.ANDROID, "isStatic")), "resource-manifest-overlay-invalid");
        I18nResources.require(applications.size() == 1 && "false".equals(applications.get(0).getAttributeNS(I18nResources.ANDROID, "hasCode")), "resource-manifest-must-be-code-free");
        JSONArray rows = new JSONArray();
        for (String key : deltaKeys) rows.put(new JSONObject().put("resource", key).put("source", "en"));
        JSONObject ledger = new JSONObject().put("schema", 1).put("scope", "english-delta")
                .put("targetPackage", target).put("overlayPackage", overlay).put("resources", rows)
                .put("preservedResources", new JSONArray())
                .put("russianResources", 0).put("englishFallbackResources", deltaKeys.size())
                .put("compatibility", I18nBuild.compatibility(delta.replacements, target));
        Files.createDirectories(output);
        Path work = Files.createTempDirectory(output, "compile-en-");
        try {
            Files.createDirectories(work.resolve("res/values-en"));
            I18nResources.writeXml(work.resolve("res/values-en/strings.xml"), delta.nativeValues.values());
            manifest.setAttribute("package", overlay);
            javax.xml.transform.Transformer transformer = javax.xml.transform.TransformerFactory.newInstance().newTransformer();
            transformer.transform(new javax.xml.transform.dom.DOMSource(manifest.getOwnerDocument()), new javax.xml.transform.stream.StreamResult(work.resolve("AndroidManifest.xml").toFile()));
            JSONObject nativeReadback = I18nCompiledReadback.read(compiler, I18nBuild.compile(work, compiler, framework));
            I18nResources.require(nativeReadback.similar(inputs.getJSONObject("nativeReadback")), "english-delta-native-source-mismatch");
            I18nResources.writeXml(work.resolve("res/values-en/strings.xml"), delta.replacements.values());
            Path apk = I18nBuild.compile(work, compiler, framework);
            JSONObject expected = I18nCompiledReadback.read(compiler, apk);
            I18nEnglishDelta.validateReadback(nativeReadback, expected);
            ledger.put("nativeReadback", nativeReadback).put("expectedReadback", expected)
                    .put("expectedEnglishReadback", new JSONObject(expected.toString()));
            Files.copy(apk, output.resolve(name + ".apk"), StandardCopyOption.REPLACE_EXISTING);
            I18nResources.writeJson(output.resolve(name + ".json"), ledger);
        } finally { I18nBuild.deleteOwnedTree(work); }
    }

    static JSONObject nativeInputs(Path source) throws Exception {
        I18nResources.require(Files.isRegularFile(source.resolve("english-delta-ledger.json")), "english-delta-inventory-required");
        JSONObject inputs = I18nResources.readJson(source.resolve("english-delta-ledger.json"));
        I18nResources.require(inputs.optInt("schemaVersion") == 1
                && "native-english-correction-source".equals(inputs.optString("scope"))
                && Files.isRegularFile(source.resolve("english-native.xml")), "english-delta-source-invalid");
        return inputs;
    }
}
