package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/** Keeps the paired operator documents as exact projections of agent metadata. */
class AgentMetadataDocumentationTest {
    private static final List<String> EXPECTED_AGENT_IDS =
            Arrays.asList(
                    "font-cyrillic",
                    "i18n-en",
                    "i18n-ru",
                    "keyboard-en",
                    "keyboard-ru",
                    "launcher",
                    "login-activation-skip",
                    "media-apps",
                    "media-popup-external-apps",
                    "phone",
                    "settings",
                    "settings-engineering-menu",
                    "steering-media-app-switcher",
                    "steering-media-session",
                    "vehicle-display-auto-lift",
                    "vehicle-drive-forced-ev",
                    "vehicle-drive-outing",
                    "vehicle-drive-pedestrian-warning",
                    "vehicle-restore-drive",
                    "vehicle-restore-seats");
    private static final String[] AXES = {"chip", "vehicle", "android", "powertrain", "market"};

    @Test
    void everyMetadataDocumentHasMatchingEnglishAndRussianContractFields() throws Exception {
        Path source = sourceRoot();
        List<Path> metadataFiles = new ArrayList<>();
        collectMetadata(source.toFile(), metadataFiles);
        Collections.sort(metadataFiles);
        assertMetadataInventory(metadataFiles);
        for (Path jsonPath : metadataFiles) {
            JSONObject metadata = readJson(jsonPath);
            Path stem =
                    jsonPath.resolveSibling(jsonPath.getFileName().toString().replace(".json", ""));
            assertDocument(metadata, Paths.get(stem + ".md"), false);
            assertDocument(metadata, Paths.get(stem + ".ru.md"), true);
        }
    }

    @Test
    void everyMetadataDocumentUsesCanonicalFourSpaceJsonIndentation() throws Exception {
        List<Path> metadataFiles = new ArrayList<>();
        collectMetadata(sourceRoot().toFile(), metadataFiles);
        assertMetadataInventory(metadataFiles);
        for (Path path : metadataFiles) {
            String raw = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            assertTrue(raw.endsWith("\n"), path + " must end with a newline");
            int depth = 0;
            int lineCount = 0;
            for (String line : raw.split("\n", -1)) {
                if (line.isEmpty()) continue;
                lineCount++;
                assertEquals(line.stripTrailing(), line, path + " has trailing whitespace");
                assertTrue(line.indexOf('\t') < 0, path + " contains a tab");
                String content = line.stripLeading();
                int expectedDepth = depth;
                if (content.startsWith("}") || content.startsWith("]")) expectedDepth--;
                assertEquals(
                        expectedDepth * 4,
                        line.length() - content.length(),
                        path + " line " + lineCount + " must use four spaces per JSON level");
                depth += structuralDepthDelta(content);
                assertTrue(depth >= 0, path + " closes JSON before it opens");
            }
            assertTrue(lineCount > 10, path + " must use canonical multiline JSON");
            assertEquals(0, depth, path + " has unbalanced JSON structure");
        }
    }

    @Test
    void everyAgentHasExactlyOneAdjacentDocumentationPair() throws Exception {
        List<Path> metadataFiles = new ArrayList<>();
        collectMetadata(sourceRoot().toFile(), metadataFiles);
        assertMetadataInventory(metadataFiles);
        List<Path> expected = new ArrayList<>();
        for (Path metadata : metadataFiles) {
            String stem = metadata.toString().replaceFirst("\\.json$", "");
            expected.add(Paths.get(stem + ".md"));
            expected.add(Paths.get(stem + ".ru.md"));
        }
        List<Path> actual = new ArrayList<>();
        collectDocumentation(sourceRoot().toFile(), actual);
        Collections.sort(expected);
        Collections.sort(actual);
        assertEquals(expected, actual, "agent documentation must match metadata beside its code");
    }

    private static void assertMetadataInventory(List<Path> metadataFiles) throws Exception {
        List<String> actual = new ArrayList<>();
        for (Path path : metadataFiles) {
            JSONObject metadata = readJson(path);
            actual.add(metadata.getString("id"));
            String stem = path.getFileName().toString().replaceFirst("\\.json$", "");
            assertTrue(metadata.getString("class").endsWith("." + stem), path.toString());
        }
        Collections.sort(actual);
        assertEquals(EXPECTED_AGENT_IDS, actual, "audit the exact finite metadata catalog");
    }

    private static void collectDocumentation(File directory, List<Path> destination) {
        File[] children = directory.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) collectDocumentation(child, destination);
            else if (child.getName().endsWith("Agent.md")
                    || child.getName().endsWith("Agent.ru.md")) destination.add(child.toPath());
        }
    }

    private static int structuralDepthDelta(String line) {
        int delta = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int index = 0; index < line.length(); index++) {
            char current = line.charAt(index);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == '"') {
                    inString = false;
                }
            } else if (current == '"') {
                inString = true;
            } else if (current == '{' || current == '[') {
                delta++;
            } else if (current == '}' || current == ']') {
                delta--;
            }
        }
        return delta;
    }

    private static void collectMetadata(File directory, List<Path> destination) {
        File[] children = directory.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                collectMetadata(child, destination);
            } else if (child.getName().endsWith("Agent.json")) {
                destination.add(child.toPath());
            }
        }
    }

    private static void assertDocument(JSONObject metadata, Path path, boolean russian)
            throws Exception {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        assertEquals(
                metadata.getString("id"),
                unquote(value(lines, russian ? "Агент: " : "Agent: ")),
                path.toString());
        assertEquals(
                metadata.getString("status"),
                unquote(value(lines, russian ? "Статус: " : "Status: ")),
                path.toString());
        Object target = metadata.get("target");
        String targetValue =
                optionalValue(lines, russian ? "Целевые процессы: " : "Target processes: ");
        if (targetValue == null) {
            targetValue = optionalValue(lines, russian ? "Целевой процесс: " : "Target process: ");
        }
        if (targetValue == null) {
            targetValue =
                    value(
                            lines,
                            russian ? "Целевой пакет и процесс: " : "Target package and process: ");
        }
        assertEquals(
                render(values(target)),
                render(splitTargets(unquote(targetValue))),
                path.toString());
        JSONObject applicability = metadata.getJSONObject("applicability");
        for (String axis : AXES) {
            assertEquals(
                    render(values(applicability.getJSONArray(axis))),
                    render(split(value(lines, axis + " = "))),
                    path + " axis " + axis);
        }
    }

    private static String value(List<String> lines, String prefix) {
        String result = optionalValue(lines, prefix);
        if (result != null) return result;
        assertNotNull(null, "missing document field: " + prefix);
        return "";
    }

    private static String optionalValue(List<String> lines, String prefix) {
        for (String line : lines) {
            if (line.startsWith(prefix)) return line.substring(prefix.length()).trim();
        }
        return null;
    }

    private static List<String> values(Object raw) throws Exception {
        if (raw instanceof JSONArray) {
            JSONArray array = (JSONArray) raw;
            List<String> values = new ArrayList<>();
            for (int index = 0; index < array.length(); index++) {
                values.add(String.valueOf(array.get(index)));
            }
            return values;
        }
        return Collections.singletonList(String.valueOf(raw));
    }

    private static List<String> split(String rendered) {
        List<String> values = new ArrayList<>();
        for (String value : rendered.split("\\s*(?:\\||,)\\s*")) values.add(value);
        return values;
    }

    private static List<String> splitTargets(String rendered) {
        List<String> values = new ArrayList<>();
        for (String value : rendered.split("\\s*(?:\\||,)\\s*")) values.add(value);
        return values;
    }

    private static String render(List<String> values) {
        return String.join(" | ", values);
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("`") && value.endsWith("`")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static JSONObject readJson(Path path) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
    }

    private static Path sourceRoot() {
        Path direct = Paths.get("src/main/java");
        assertTrue(Files.isDirectory(direct), "missing root Java source tree");
        return direct;
    }
}
