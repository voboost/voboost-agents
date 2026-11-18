package ru.voboost.i18n;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.json.*;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/** Build-only resource tools. Compatibility is structural, never APK/firmware hashes. */
public final class I18nResources {
    public static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_.]*");
    private static final Pattern PACKAGE = Pattern.compile("[a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*)+");
    private static final Pattern FORMAT = Pattern.compile("%(?:(\\d+)\\$)?([-#+ 0,(<]*)(\\d+)?(?:\\.(\\d+))?([tT][a-zA-Z]|[a-zA-Z%])");
    private I18nResources() {}

    public static Document parse(Path path) throws Exception {
        return factory().newDocumentBuilder().parse(path.toFile());
    }
    public static Document parse(String text) throws Exception {
        return factory().newDocumentBuilder().parse(new InputSource(new StringReader(text)));
    }
    private static DocumentBuilderFactory factory() throws Exception {
        DocumentBuilderFactory value = DocumentBuilderFactory.newInstance();
        value.setNamespaceAware(true);
        value.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        value.setFeature("http://xml.org/sax/features/external-general-entities", false);
        value.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        value.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        value.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return value;
    }
    public static List<Element> children(Element value) {
        List<Element> result = new ArrayList<>();
        for (Node item = value.getFirstChild(); item != null; item = item.getNextSibling())
            if (item instanceof Element) result.add((Element) item);
        return result;
    }
    public static String type(Element value) {
        return "string-array".equals(value.getTagName()) ? "array" : value.getTagName();
    }
    public static SortedMap<String, Element> inventory(List<Path> paths) throws Exception {
        SortedMap<String, Element> result = new TreeMap<>();
        for (Path path : paths) {
            Element root = parse(path).getDocumentElement();
            require("resources".equals(root.getTagName()), "resources-root-required");
            for (Element item : children(root)) {
                if (!Set.of("string", "string-array", "array", "plurals").contains(item.getTagName())
                        || "false".equals(item.getAttribute("translatable"))) continue;
                String name = item.getAttribute("name");
                require(NAME.matcher(name).matches(), "invalid-resource-name:" + name);
                String key = type(item) + "/" + name;
                require(result.putIfAbsent(key, item) == null, "duplicate-resource:" + key);
            }
        }
        return result;
    }
    /** Inventory silently skips unsupported and non-translatable rows, so compiled payloads need an explicit admission against hidden top-level content. */
    public static void admitResources(Path path) throws Exception {
        Element root = parse(path).getDocumentElement();
        require("resources".equals(root.getTagName()), "resources-root-required");
        for (Element item : children(root)) {
            require(Set.of("string", "string-array", "array", "plurals").contains(item.getTagName()),
                "unsupported-resource-row:" + item.getTagName());
            require(!"false".equals(item.getAttribute("translatable")),
                "non-translatable-resource:" + item.getAttribute("name"));
        }
    }
    public static List<String> placeholders(Element item) {
        if ("false".equals(item.getAttribute("formatted"))) return List.of();
        List<String> result = new ArrayList<>();
        Matcher matches = FORMAT.matcher(item.getTextContent());
        int sequential = 0, previous = -1;
        while (matches.find()) {
            String kind = matches.group(5);
            if ("%".equals(kind) || "n".equals(kind)) continue;
            int index;
            if (matches.group(2).contains("<")) {
                require(previous > 0 && matches.group(1) == null, "invalid-relative-placeholder");
                index = previous;
            } else index = matches.group(1) == null ? ++sequential : Integer.parseInt(matches.group(1));
            require(index > 0, "invalid-placeholder-index");
            previous = index;
            result.add(index + ":" + kind);
        }
        Collections.sort(result);
        return result;
    }
    public static void validate(Element original, Element translation, String key) {
        require(type(original).equals(type(translation)), "resource-type-mismatch:" + key);
        if ("string".equals(type(original))) {
            require(placeholders(original).equals(placeholders(translation)), "placeholder-mismatch:" + key);
            return;
        }
        List<Element> source = children(original), translated = children(translation);
        if ("array".equals(type(original))) {
            require(source.size() == translated.size(), "array-length-mismatch:" + key);
            for (int i = 0; i < source.size(); i++) validateItem(source.get(i), translated.get(i), key, original, translation);
        } else {
            Map<String, Element> left = quantities(source, key), right = quantities(translated, key);
            require(right.containsKey("other") && Set.of("zero", "one", "two", "few", "many", "other").containsAll(right.keySet()), "invalid-plural-quantities:" + key);
            for (Map.Entry<String, Element> row : right.entrySet())
                validateItem(left.getOrDefault(row.getKey(), left.get("other")), row.getValue(), key, original, translation);
        }
    }
    private static Map<String, Element> quantities(List<Element> items, String key) {
        Map<String, Element> result = new TreeMap<>();
        for (Element item : items) require(result.putIfAbsent(item.getAttribute("quantity"), item) == null, "duplicate-plural-quantity:" + key);
        return result;
    }
    private static void validateItem(Element left, Element right, String key, Element source, Element translation) {
        require(left != null && "item".equals(right.getTagName()), "item-placeholder-mismatch:" + key);
        List<String> a="false".equals(source.getAttribute("formatted"))?List.of():placeholders(left);
        List<String> b="false".equals(translation.getAttribute("formatted"))?List.of():placeholders(right);
        require(a.equals(b),"item-placeholder-mismatch:"+key);
    }
    public static String xml(Element root) {
        StringBuilder out = new StringBuilder();
        appendXml(root, out);
        return out.toString();
    }
    private static void appendXml(Node node, StringBuilder out) {
        if (node instanceof Element) {
            Element item = (Element) node;
            out.append('<').append(item.getTagName());
            SortedMap<String, String> attributes = new TreeMap<>();
            NamedNodeMap attrs = item.getAttributes();
            for (int i = 0; i < attrs.getLength(); i++) attributes.put(attrs.item(i).getNodeName(), attrs.item(i).getNodeValue());
            if (item.getPrefix() != null && item.getNamespaceURI() != null)
                attributes.putIfAbsent("xmlns:"+item.getPrefix(),item.getNamespaceURI());
            for (int i=0;i<attrs.getLength();i++) {
                Node attr=attrs.item(i);
                if (attr.getPrefix()!=null && !"xmlns".equals(attr.getPrefix()) && attr.getNamespaceURI()!=null)
                    attributes.putIfAbsent("xmlns:"+attr.getPrefix(),attr.getNamespaceURI());
            }
            for (Map.Entry<String, String> attr : attributes.entrySet()) out.append(' ').append(attr.getKey()).append("=\"").append(escape(attr.getValue(), true)).append('"');
            if (!item.hasChildNodes()) { out.append(" />"); return; }
            out.append('>');
            for (Node child = item.getFirstChild(); child != null; child = child.getNextSibling()) appendXml(child, out);
            out.append("</").append(item.getTagName()).append('>');
        } else if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE)
            out.append(escape(node.getNodeValue(), false));
    }
    private static String escape(String value, boolean attribute) {
        String result = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return attribute ? result.replace("\"", "&quot;").replace("\t", "&#9;").replace("\n", "&#10;").replace("\r", "&#13;") : result;
    }
    public static String meaning(Element original) {
        Element item = (Element) original.cloneNode(true);
        item.removeAttribute("name"); item.removeAttribute("translatable");
        return xml(item);
    }
    public static void writeXml(Path path, Collection<Element> values) throws Exception {
        StringBuilder text = new StringBuilder("<?xml version='1.0' encoding='utf-8'?>\n<resources>");
        for (Element item : values) text.append(xml(item));
        text.append("</resources>");
        Files.createDirectories(path.getParent());
        Files.writeString(path, text.toString(), StandardCharsets.UTF_8);
    }
    public static JSONObject generate(List<Path> basePaths, List<Path> enPaths, List<Path> ruPaths,
            String targetPackage, String overlayPackage, Path output, Set<String> selected, JSONObject completion) throws Exception {
        require(PACKAGE.matcher(targetPackage).matches() && PACKAGE.matcher(overlayPackage).matches(), "invalid-package");
        require(!targetPackage.equals(overlayPackage), "overlay-package-must-differ");
        SortedMap<String, Element> base = inventory(basePaths), en = inventory(enPaths), ru = inventory(ruPaths);
        Set<String> keys = new TreeSet<>(selected == null ? base.keySet() : selected);
        JSONArray preserved = new JSONArray();
        if (completion != null) {
            require(selected == null, "completion-and-selection-conflict");
            require("complete-ui-owner".equals(completion.optString("scope")), "invalid-completion-scope");
            keys.clear();
            for (Object row : completion.getJSONArray("resources")) require(keys.add(((JSONObject) row).getString("resource")), "duplicate-completion-resource");
            preserved = completion.getJSONArray("preservedResources");
            Set<String> all = new TreeSet<>(keys);
            for (Object row : preserved) {
                JSONObject entry = (JSONObject) row;
                String key = entry.getString("resource");
                require(all.add(key) && base.containsKey(key) && "preserve-oem".equals(entry.getString("action")), "completion-base-coverage-mismatch");
                if (entry.has("expectedSource")) require(xml(base.get(key)).equals(entry.getString("expectedSource")), "preserved-grammar-changed");
            }
            require(all.equals(base.keySet()), "completion-base-coverage-mismatch");
        }
        require(!keys.isEmpty(), "empty-or-duplicate-selection");
        for (String key : keys) require(base.containsKey(key) && en.containsKey(key), "verified-english-required:" + key);
        require(base.keySet().containsAll(ru.keySet()), "unknown-russian-resource");
        require(!Files.exists(output), "output-already-exists");
        List<Element> values = new ArrayList<>(); JSONArray rows = new JSONArray(); JSONObject readback = new JSONObject();
        for (String key : keys) {
            Element translated = ru.get(key);
            if (translated != null) validate(en.get(key), translated, key);
            Element chosen = (Element) (translated == null ? en.get(key) : translated).cloneNode(true);
            chosen.removeAttribute("translatable");
            checkReferences(chosen, keys, key);
            values.add(chosen);
            rows.put(new JSONObject().put("resource", key).put("source", translated == null ? "en" : "ru"));
            String name = chosen.getAttribute("name"), text = chosen.getTextContent();
            if ("string".equals(chosen.getTagName()) && children(chosen).isEmpty() && Set.of("language", "display", "network", "system_version_x37", "factory_reset").contains(name)
                    && !text.isEmpty() && !text.contains("%") && !text.startsWith("@")) readback.put(name, text);
        }
        Files.createDirectories(output.resolve("res/values-ru"));
        writeXml(output.resolve("res/values-ru/strings.xml"), values);
        Files.writeString(output.resolve("AndroidManifest.xml"), "<?xml version='1.0' encoding='utf-8'?>\n<manifest xmlns:android=\""+ANDROID+"\" package=\""+overlayPackage+"\" android:versionCode=\"1\"><overlay android:targetPackage=\""+targetPackage+"\" android:isStatic=\"false\" android:priority=\"1\" /><application android:hasCode=\"false\" /></manifest>");
        int russian = 0;
        for (Object row : rows) if ("ru".equals(((JSONObject) row).getString("source"))) russian++;
        JSONObject ledger = new JSONObject().put("schema", 1).put("targetPackage", targetPackage).put("overlayPackage", overlayPackage).put("versionCode", 1)
            .put("scope", completion == null ? (selected == null ? "complete" : "admission-subset") : "complete-ui-owner")
            .put("resources", rows).put("preservedResources", preserved).put("russianResources", russian).put("englishFallbackResources", rows.length()-russian)
            .put("expectedReadback", readback).put("admission", "unverified").put("runtimeApplied", false)
            .put("compatibility",I18nBuild.compatibility(inventory(List.of(output.resolve("res/values-ru/strings.xml"))),targetPackage));
        writeJson(output.resolve("ledger.json"), ledger);
        return ledger;
    }
    private static void checkReferences(Element item, Set<String> keys, String key) {
        for (Node node = item.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element) checkReferences((Element) node, keys, key);
            else if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE) {
                String text = node.getNodeValue().strip();
                if (text.startsWith("@")) require(keys.contains(text.substring(1)), "uncompleted-resource-reference:"+key+":"+text);
            }
        }
    }
    public static JSONObject readJson(Path path) throws Exception { return new JSONObject(Files.readString(path)); }
    public static void writeJson(Path path, JSONObject value) throws Exception { Files.writeString(path, canonicalJson(value)+"\n", StandardCharsets.UTF_8); }
    public static String canonicalJson(Object value) {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value; List<String> keys = new ArrayList<>(object.keySet()); Collections.sort(keys);
            List<String> rows = new ArrayList<>(); for (String key : keys) rows.add(canonicalString(key)+":"+canonicalJson(object.get(key)));
            return "{"+String.join(",", rows)+"}";
        }
        if (value instanceof JSONArray) { List<String> rows = new ArrayList<>(); for (Object item : (JSONArray)value) rows.add(canonicalJson(item)); return "["+String.join(",",rows)+"]"; }
        if (value instanceof String) return canonicalString((String) value);
        return JSONObject.valueToString(value);
    }
    /** serde_json-compatible string escaping: non-ASCII stays raw UTF-8 (org.json quote() would emit backslash-u escapes). */
    private static String canonicalString(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20 || (c >= 0x7f && c < 0xa0)) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        return out.append('"').toString();
    }
    public static void require(boolean condition, String reason) { if (!condition) throw new IllegalArgumentException(reason); }
}
