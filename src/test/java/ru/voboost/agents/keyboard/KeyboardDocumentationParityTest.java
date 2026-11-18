package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class KeyboardDocumentationParityTest {
    @Test
    void keyboardDocumentsKeepTheSameRuntimeContractsInBothLanguages() throws Exception {
        assertStructuralPair("en/KeyboardEnAgent", 2);
        assertStructuralPair("ru/KeyboardRuAgent", 4);
    }

    @Test
    void authoredRussianLayoutIsCanonicalFourSpaceJson() throws Exception {
        byte[] bytes = Files.readAllBytes(source("ru/KeyboardRuLayout.json"));
        String raw = new String(bytes, StandardCharsets.UTF_8);
        assertTrue(
                java.util.Arrays.equals(bytes, raw.getBytes(StandardCharsets.UTF_8)),
                "layout must be valid UTF-8");
        new CanonicalJsonValidator(raw).validate();
    }

    @Test
    void canonicalValidatorRejectsNonAsciiHexAndNonCanonicalStructures() {
        String fullwidthHex = "{\n    \"x\": \"\\" + "uＦ９Ｆ９\"\n}\n";
        assertInvalid(fullwidthHex);
        assertInvalid("{\n    \"a\": 1, \"b\": 2\n}\n");
        assertInvalid("{\"a\": [1, 2]}\n");
        assertInvalid("{\n    \"a\": 1 \n}\n");
        assertInvalid("{\n    \"a\": 1,\n    \"a\": 2\n}\n");
    }

    private static void assertInvalid(String candidate) {
        try {
            new CanonicalJsonValidator(candidate).validate();
        } catch (AssertionError expected) {
            return;
        }
        throw new AssertionError("validator accepted non-canonical JSON: " + candidate);
    }

    private static void assertStructuralPair(String stem, int expectedIconCount) throws Exception {
        String en = read(stem + ".md");
        String ru = read(stem + ".ru.md");
        String metadata = read(stem + ".json");
        new CanonicalJsonValidator(metadata).validate();

        String id = stringField(metadata, "id");
        String status = stringField(metadata, "status");
        String targets = String.join(" | ", arrayField(metadata, "target"));
        String matrix =
                "chip = "
                        + String.join(" | ", arrayField(metadata, "chip"))
                        + "\n"
                        + "vehicle = "
                        + String.join(" | ", arrayField(metadata, "vehicle"))
                        + "\n"
                        + "android = "
                        + String.join(" | ", arrayField(metadata, "android"))
                        + "\n"
                        + "powertrain = "
                        + String.join(" | ", arrayField(metadata, "powertrain"))
                        + "\n"
                        + "market = "
                        + String.join(" | ", arrayField(metadata, "market"));

        assertDocumentStructure(
                en,
                "Agent: " + id,
                "Status: " + status,
                "Target processes: " + targets,
                new String[] {
                    "## Compatibility",
                    "## Purpose",
                    "## Functionality",
                    "## Implementation details"
                });
        assertDocumentStructure(
                ru,
                "Агент: " + id,
                "Статус: " + status,
                "Целевые процессы: " + targets,
                new String[] {
                    "## Совместимость",
                    "## Назначение",
                    "## Функциональность",
                    "## Детали реализации"
                });
        assertTrue(en.contains(matrix), "English compatibility must match agent metadata");
        assertTrue(ru.contains(matrix), "Russian compatibility must match agent metadata");

        Path directory = source(stem + ".json").getParent();
        int iconCount = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.png")) {
            for (Path ignored : files) iconCount++;
        }
        assertTrue(iconCount == expectedIconCount, "keyboard icon inventory changed");
        assertTrue(
                Files.isRegularFile(source("KeyboardContracts.json")),
                "contract source is required");
        assertTrue(
                Files.isRegularFile(source("KeyboardConstants.java")),
                "shared constants are required");
        if ("keyboard-ru".equals(id)) {
            assertTrue(
                    Files.isRegularFile(source("ru/KeyboardRuLayout.json")),
                    "Russian layout is required");
        }
    }

    private static void assertDocumentStructure(
            String document, String identity, String status, String target, String[] headings) {
        assertTrue(document.startsWith("# "), "document title is required");
        assertTrue(
                document.contains("\n" + identity + "\n" + status + "\n" + target + "\n"),
                "document identity must match agent metadata");
        int previous = -1;
        for (String heading : headings) {
            int current = document.indexOf(heading);
            assertTrue(current > previous, "required headings must appear once in canonical order");
            assertTrue(
                    document.indexOf(heading, current + heading.length()) < 0,
                    "required heading must not be duplicated");
            previous = current;
        }
    }

    private static String stringField(String json, String key) {
        Matcher matcher =
                Pattern.compile("\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"")
                        .matcher(json);
        assertTrue(matcher.find(), "missing JSON string field " + key);
        return matcher.group(1);
    }

    private static List<String> arrayField(String json, String key) {
        Matcher field =
                Pattern.compile(
                                "\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*\\[([^]]+)]",
                                Pattern.DOTALL)
                        .matcher(json);
        assertTrue(field.find(), "missing JSON array field " + key);
        Matcher value = Pattern.compile("\\\"([^\\\"]+)\\\"|(-?\\d+)").matcher(field.group(1));
        List<String> values = new ArrayList<String>();
        while (value.find()) values.add(value.group(1) != null ? value.group(1) : value.group(2));
        assertFalse(values.isEmpty(), "JSON array field must not be empty: " + key);
        return values;
    }

    private static String read(String relative) throws Exception {
        return new String(Files.readAllBytes(source(relative)), StandardCharsets.UTF_8);
    }

    private static Path source(String relative) {
        Path path = Paths.get("src/main/java/ru/voboost/agents/keyboard").resolve(relative);
        if (Files.isRegularFile(path)) return path;
        Path projectPath = Paths.get("agents").resolve(path);
        if (Files.isRegularFile(projectPath)) return projectPath;
        Path shared = Paths.get("src/main/java/ru/voboost/agents/keyboard").resolve(relative);
        if (Files.isRegularFile(shared)) return shared;
        return Paths.get("agents").resolve(shared);
    }

    /** Strict JSON grammar plus the repository's canonical four-space rendering. */
    private static final class CanonicalJsonValidator {
        private final String text;
        private int offset;

        CanonicalJsonValidator(String text) {
            this.text = text;
        }

        void validate() {
            assertFalse(text.indexOf('\t') >= 0, "JSON must not contain tabs");
            assertFalse(
                    text.contains(" \n") || text.contains("\r"),
                    "JSON must not contain trailing whitespace or CR");
            value(0);
            expect('\n');
            assertTrue(offset == text.length(), "exactly one final newline is required");
        }

        private void value(int depth) {
            char current = peek();
            if (current == '{') object(depth);
            else if (current == '[') array(depth);
            else if (current == '"') string();
            else if (current == 't') literal("true");
            else if (current == 'f') literal("false");
            else if (current == 'n') literal("null");
            else number();
        }

        private void object(int depth) {
            expect('{');
            if (peek() == '}') throw failure("empty objects must be expanded");
            expect('\n');
            Set<String> keys = new HashSet<>();
            while (true) {
                indent(depth + 1);
                String key = string();
                assertTrue(keys.add(key), "duplicate JSON object member: " + key);
                literal(": ");
                value(depth + 1);
                if (peek() == ',') {
                    expect(',');
                    expect('\n');
                } else {
                    expect('\n');
                    indent(depth);
                    expect('}');
                    return;
                }
            }
        }

        private void array(int depth) {
            expect('[');
            if (peek() == ']') throw failure("empty arrays must be expanded");
            expect('\n');
            while (true) {
                indent(depth + 1);
                value(depth + 1);
                if (peek() == ',') {
                    expect(',');
                    expect('\n');
                } else {
                    expect('\n');
                    indent(depth);
                    expect(']');
                    return;
                }
            }
        }

        private String string() {
            expect('"');
            StringBuilder value = new StringBuilder();
            while (true) {
                char current = next();
                if (current == '"') return value.toString();
                if (current < 0x20) throw failure("unescaped control character");
                if (current == '\\') {
                    char escaped = next();
                    if ("\"\\/".indexOf(escaped) >= 0) {
                        value.append(escaped);
                        continue;
                    }
                    if ("bfnrt".indexOf(escaped) >= 0) {
                        if (escaped == 'b') value.append('\b');
                        else if (escaped == 'f') value.append('\f');
                        else if (escaped == 'n') value.append('\n');
                        else if (escaped == 'r') value.append('\r');
                        else value.append('\t');
                        continue;
                    }
                    if (escaped != 'u') throw failure("invalid string escape");
                    StringBuilder hex = new StringBuilder();
                    for (int index = 0; index < 4; index++) {
                        char digit = next();
                        if (!isAsciiHex(digit)) throw failure("invalid unicode escape");
                        hex.append(digit);
                    }
                    value.append((char) Integer.parseInt(hex.toString(), 16));
                } else {
                    value.append(current);
                }
            }
        }

        private void number() {
            int start = offset;
            if (peek() == '-') offset++;
            if (peek() == '0') offset++;
            else digits();
            if (peek() == '.') {
                offset++;
                digits();
            }
            if (peek() == 'e' || peek() == 'E') {
                offset++;
                if (peek() == '+' || peek() == '-') offset++;
                digits();
            }
            assertTrue(offset > start, "number expected at character " + start);
        }

        private void digits() {
            int start = offset;
            while (peek() >= '0' && peek() <= '9') offset++;
            assertTrue(offset > start, "digit expected at character " + start);
        }

        private boolean isAsciiHex(char value) {
            return (value >= '0' && value <= '9')
                    || (value >= 'A' && value <= 'F')
                    || (value >= 'a' && value <= 'f');
        }

        private void indent(int depth) {
            for (int count = 0; count < depth * 4; count++) expect(' ');
        }

        private void literal(String expected) {
            for (int index = 0; index < expected.length(); index++) expect(expected.charAt(index));
        }

        private void expect(char expected) {
            char actual = next();
            if (actual != expected)
                throw failure("expected '" + expected + "', got '" + actual + "'");
        }

        private char peek() {
            return offset < text.length() ? text.charAt(offset) : '\0';
        }

        private char next() {
            if (offset >= text.length()) throw failure("unexpected end of input");
            return text.charAt(offset++);
        }

        private AssertionError failure(String message) {
            return new AssertionError(message + " at character " + offset);
        }
    }
}
