package ru.voboost.spacing;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * Build-only generator: extract the fixed Settings spacing constants from verified component
 * source snapshots and emit ru.voboost.ui.qinggan.ComponentSpacing.java. Java port of
 * tools/component-spacing.py; behavior is byte-equivalent, including fail-closed rejection
 * of missing, ambiguous or drifted source declarations.
 */
public final class ComponentSpacingGenerator {
    public static final String PROJECT_PROPERTY = "spacing.projectDirectory";
    private static final Map<String, String> SOURCES = new LinkedHashMap<>();
    static {
        Map<String, String> base = new LinkedHashMap<>();
        base.put("section", "src/main/java/ru/voboost/components/section/Section.java");
        base.put("section_theme", "src/main/java/ru/voboost/components/section/SectionTheme.java");
        base.put("panel_theme", "src/main/java/ru/voboost/components/panel/PanelTheme.java");
        base.put("radio_theme", "src/main/java/ru/voboost/components/radio/RadioTheme.java");
        base.put("radio", "src/main/java/ru/voboost/components/radio/Radio.java");
        base.put("checkbox_theme", "src/main/java/ru/voboost/components/checkbox/CheckboxTheme.java");
        base.put("button_theme", "src/main/java/ru/voboost/components/button/ButtonTheme.java");
        base.put("button", "src/main/java/ru/voboost/components/button/Button.java");
        SOURCES.putAll(base);
        SOURCES.put("radio_demo", "src/demo-pixel/java/ru/voboost/components/demo/pixel/MainActivity.java");
    }

    private ComponentSpacingGenerator() {}

    /** tools/component-spacing inside the passed or implied project directory; never the process cwd alone. */
    public static Path here(Path projectDirectory) {
        Path project = projectDirectory != null ? projectDirectory
            : Paths.get(System.getProperty(PROJECT_PROPERTY, System.getProperty("i18n.projectDirectory", ".")));
        return project.resolve("tools/component-spacing");
    }

    public static String digest(byte[] data) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder hex = new StringBuilder();
            for (byte item : hash) hex.append(String.format("%02x", item));
            return hex.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public static void refresh(Path root, Path projectDirectory) throws IOException {
        Path here = here(projectDirectory);
        Map<String, byte[]> originals = new LinkedHashMap<>();
        for (Map.Entry<String, String> row : SOURCES.entrySet()) originals.put(row.getKey(), Files.readAllBytes(root.resolve(row.getValue())));
        values(decodeAll(originals));
        StringBuilder manifest = new StringBuilder("{\n  \"schemaVersion\": 1,\n  \"authority\": \"User-reviewed current voboost-components working tree\",\n  \"sourceRoot\": ")
            .append(quote(root.toAbsolutePath().toString())).append(",\n  \"sources\": {");
        boolean first = true;
        for (Map.Entry<String, String> row : SOURCES.entrySet()) {
            byte[] data = originals.get(row.getKey());
            String filename = row.getKey() + ".java.txt";
            Files.write(here.resolve("sources").resolve(filename), data);
            manifest.append(first ? "\n    " : ",\n    ").append(quote(row.getKey())).append(": {\n      \"path\": ").append(quote(row.getValue()))
                .append(",\n      \"snapshot\": ").append(quote("sources/" + filename)).append(",\n      \"sha256\": ").append(quote(digest(data))).append("\n    }");
            first = false;
        }
        manifest.append("\n  }\n}\n");
        Files.writeString(here.resolve("provenance.json"), manifest.toString(), StandardCharsets.UTF_8);
    }

    /** Snapshot texts keyed by component; verifies the provenance manifest and every snapshot digest. */
    public static Map<String, String> readSources(Path root, Path projectDirectory) throws IOException {
        Path here = here(projectDirectory);
        org.json.JSONObject manifest = new org.json.JSONObject(Files.readString(here.resolve("provenance.json"), StandardCharsets.UTF_8));
        org.json.JSONObject sources = manifest.getJSONObject("sources");
        require(manifest.getInt("schemaVersion") == 1 && sources.keySet().equals(new HashSet<>(SOURCES.keySet())), "component source inventory differs");
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> row : SOURCES.entrySet()) {
            String key = row.getKey();
            org.json.JSONObject entry = sources.getJSONObject(key);
            require(entry.getString("path").equals(row.getValue()) && entry.getString("snapshot").equals("sources/" + key + ".java.txt"),
                "component source path differs: " + key);
            byte[] data = Files.readAllBytes(here.resolve(entry.getString("snapshot")));
            require(digest(data).equals(entry.getString("sha256")), "component snapshot digest differs: " + key);
            if (root != null) require(digest(Files.readAllBytes(root.resolve(entry.getString("path")))).equals(entry.getString("sha256")),
                "component working tree differs: " + key);
            result.put(key, new String(data, StandardCharsets.UTF_8));
        }
        return result;
    }

    public static Map<String, Integer> values(Map<String, String> sources) {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (String[] row : new String[][] {{"SECTION_TOP", "CONTENT_PADDING_TOP"}, {"SECTION_BOTTOM", "CONTENT_PADDING_BOTTOM"},
                {"SECTION_HEADER", "TITLE_BAR_HEIGHT"}, {"SECTION_GAP", "BOTTOM_MARGIN"}})
            result.put(row[0], one(sources.get("section_theme"), "\\b" + row[1] + "\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        result.put("RADIO_TITLE_START", one(sources.get("section_theme"), "\\bCONTENT_PADDING_HORIZONTAL\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        result.put("PANEL_BOTTOM", one(sources.get("panel_theme"), "\\bPADDING_BOTTOM\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        for (String role : new String[] {"checkbox", "radio", "button"}) {
            result.put(role.toUpperCase(Locale.ROOT) + "_TOP", one(sources.get("section"),
                "int top = " + role + "\\.isMarginSet\\(\\) \\? " + role + "\\.getMarginTop\\(\\) : (\\d+);"));
            if (!role.equals("checkbox"))
                result.put(role.toUpperCase(Locale.ROOT) + "_BOTTOM", one(sources.get("section"),
                    "int bottom = " + role + "\\.isMarginSet\\(\\) \\? " + role + "\\.getMarginBottom\\(\\) : (\\d+);"));
        }
        // The described power-mode Radio explicitly delegates its trailing gap to its intrinsic
        // description, instead of stacking Section.addRadio's bottom.
        result.put("RADIO_DESCRIBED_BOTTOM", one(sources.get("radio_demo"),
            "Radio\\.create\\(this,\\s*theme,\\s*LANGUAGE,\\s*powerModeButtons,\\s*\"electric\"\\)\\s*\\.width\\(\\d+\\)"
                + "\\s*\\.margin\\(\\s*\\d+,\\s*\\d+,\\s*\\d+,\\s*(\\d+)\\s*\\)\\s*\\.on\\(\"electric\",\\s*radio\\s*->\\s*\\{\\s*radio\\.setDescription\\("));
        List<int[]> pairs = all(sources.get("section"),
            "int bottom = checkbox\\.isMarginSet\\(\\) \\? checkbox\\.getMarginBottom\\(\\) : \\(checkbox\\.hasDescription\\(\\) \\? (\\d+) : (\\d+)\\);");
        require(pairs.size() == 1, "checkbox description branch missing or ambiguous");
        result.put("CHECKBOX_DESCRIPTION_BOTTOM", pairs.get(0)[0]);
        result.put("CHECKBOX_BOTTOM", pairs.get(0)[1]);
        for (String[] row : new String[][] {{"RADIO_TITLE_GAP", "TITLE_TO_DESCRIPTION_GAP_PX"},
                {"RADIO_DESCRIPTION_TOP", "PRIMITIVE_TO_DESCRIPTION_GAP_PX"},
                {"RADIO_DESCRIPTION_BOTTOM", "DESCRIPTION_BELOW_BOTTOM_GAP_PX"},
                {"RADIO_DESCRIPTION_ABOVE_BOTTOM", "DESCRIPTION_ABOVE_TO_PRIMITIVE_GAP_PX"},
                {"RADIO_TITLE_TEXT", "TITLE_TEXT_SIZE_PX"}})
            result.put(row[0], one(sources.get("radio_theme"), "\\b" + row[1] + "\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        result.put("RADIO_TITLELESS_DESCRIPTION_TOP", one(sources.get("radio"),
            "descAboveParams\\.topMargin = hasTitle \\? RadioTextDimensions\\.TITLE_TO_DESCRIPTION_GAP_PX : (\\d+);"));
        result.put("RADIO_HEIGHT", one(sources.get("radio_theme"), "\\bHEIGHT_PX\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        classConstant(result, "RADIO_TEXT", sources, "radio_theme", "RadioDimensions", "TEXT_SIZE_PX");
        classConstant(result, "RADIO_ITEM_PADDING", sources, "radio_theme", "RadioDimensions", "ITEM_PADDING_HORIZONTAL_PX");
        classConstant(result, "RADIO_ITEM_MIN_WIDTH", sources, "radio_theme", "RadioDimensions", "ITEM_MIN_WIDTH_PX");
        result.put("RADIO_DESCRIPTION_TEXT", one(sources.get("radio_theme"), "\\bDESCRIPTION_TEXT_SIZE_PX\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        classConstant(result, "BUTTON_DESCRIPTION_TEXT", sources, "button_theme", "ButtonDescriptionDimensions", "TEXT_SIZE_PX");
        result.put("BUTTON_DESCRIPTION_GAP", one(sources.get("button_theme"), "\\bBUTTON_TO_TEXT_GAP_PX\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        result.put("CHECKBOX_DESCRIPTION_GAP", one(sources.get("checkbox_theme"), "\\bLABEL_TO_DESCRIPTION_GAP_PX\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        result.put("CHECKBOX_CONTENT_TOP", one(sources.get("checkbox_theme"), "\\bCHECKBOX_MARGIN_TOP_PX\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        result.put("CHECKBOX_HEIGHT", one(sources.get("checkbox_theme"), "\\bTRACK_HEIGHT_PX\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        result.put("BUTTON_HEIGHT", one(sources.get("button_theme"), "\\bHEIGHT_PX\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        result.put("BUTTON_HORIZONTAL_PADDING", one(sources.get("button_theme"), "\\bPADDING_HORIZONTAL_PX\\s*=\\s*(\\d+)(?:f)?\\s*;"));
        result.put("BUTTON_DESCRIPTION_TOP", one(sources.get("button"), "descAboveParams\\.topMargin = (\\d+);"));
        result.put("BUTTON_DESCRIPTION_BOTTOM", one(sources.get("button"), "descAboveParams\\.bottomMargin = (\\d+);"));
        return result;
    }

    /** Source text of the generated ComponentSpacing accessor; identical bytes to the Python implementation. */
    public static String generate(Path projectDirectory) throws IOException {
        Path here = here(projectDirectory);
        Map<String, Integer> extracted = values(readSources(null, projectDirectory));
        String sha = digest(Files.readAllBytes(here.resolve("provenance.json")));
        List<String> lines = new ArrayList<>(List.of("package ru.voboost.ui.qinggan;", "",
                "/** Generated from verified component source snapshots; do not edit. */",
                "final class ComponentSpacing {",
                "    static final String SOURCE_SHA256 = \"" + sha + "\";"));
        for (Map.Entry<String, Integer> row : extracted.entrySet())
            lines.add("    static final int " + row.getKey() + " = " + row.getValue() + ";");
        lines.addAll(List.of("", "    private ComponentSpacing() {}", "",
                "    static int checkboxBottom(boolean hasDescription) {",
                "        return hasDescription ? CHECKBOX_DESCRIPTION_BOTTOM : CHECKBOX_BOTTOM;",
                "    }", "}", ""));
        return String.join("\n", lines);
    }

    private static void classConstant(Map<String, Integer> result, String output, Map<String, String> sources, String owner, String cls, String name) {
        List<String> bodies = new ArrayList<>();
        java.util.regex.Matcher matches = java.util.regex.Pattern.compile("class " + cls + "\\s*\\{([^}]+)\\}", java.util.regex.Pattern.DOTALL)
            .matcher(sources.get(owner));
        while (matches.find()) bodies.add(matches.group(1));
        require(bodies.size() == 1, "component class missing or ambiguous: " + cls);
        result.put(output, one(bodies.get(0), "\\b" + name + "\\s*=\\s*(\\d+)(?:f)?\\s*;"));
    }

    public static void main(String[] arguments) throws Exception {
        Path project = null, refresh = null, verifySource = null, output = null;
        for (int index = 0; index < arguments.length; index++) {
            String argument = arguments[index];
            switch (argument) {
                case "--project": project = Paths.get(arguments[++index]); break;
                case "--refresh": refresh = Paths.get(arguments[++index]); break;
                case "--verify-source": verifySource = Paths.get(arguments[++index]); break;
                case "--output": output = Paths.get(arguments[++index]); break;
                default: if (project == null) project = Paths.get(argument); else throw new IllegalArgumentException("unknown argument: " + argument);
            }
        }
        if (refresh != null) refresh(refresh, project);
        readSources(verifySource, project);
        String text = generate(project);
        if (output != null) {
            Files.createDirectories(output.getParent());
            Files.writeString(output, text, StandardCharsets.UTF_8);
        } else {
            Map<String, Integer> extracted = values(readSources(verifySource, project));
            StringBuilder json = new StringBuilder("{");
            List<String> keys = new ArrayList<>(extracted.keySet());
            Collections.sort(keys);
            boolean first = true;
            for (String key : keys) {
                json.append(first ? "" : ", ").append(org.json.JSONObject.quote(key)).append(": ").append(extracted.get(key));
                first = false;
            }
            System.out.println(json.append("}"));
        }
    }

    private static Map<String, String> decodeAll(Map<String, byte[]> data) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> row : data.entrySet()) result.put(row.getKey(), new String(row.getValue(), StandardCharsets.UTF_8));
        return result;
    }

    private static String quote(String value) { return org.json.JSONObject.quote(value); }

    private static void require(boolean condition, String reason) { if (!condition) throw new IllegalArgumentException(reason); }

    static int one(String source, String pattern) {
        List<int[]> matches = all(source, pattern);
        require(matches.size() == 1, "component declaration missing or ambiguous: " + pattern);
        return matches.get(0)[0];
    }

    static List<int[]> all(String source, String pattern) {
        List<int[]> result = new ArrayList<>();
        java.util.regex.Matcher matches = java.util.regex.Pattern.compile(pattern).matcher(source);
        while (matches.find()) {
            int[] groups = new int[matches.groupCount()];
            for (int group = 0; group < groups.length; group++) groups[group] = Integer.parseInt(matches.group(group + 1));
            result.add(groups);
        }
        return result;
    }
}
