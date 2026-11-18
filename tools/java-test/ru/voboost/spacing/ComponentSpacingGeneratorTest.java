package ru.voboost.spacing;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** Verify source-derived spacing generation without requiring the external components repository. */
class ComponentSpacingGeneratorTest {
    private static final Path PROJECT = Paths.get(System.getProperty("spacing.projectDirectory", ".")).toAbsolutePath();

    private Map<String, String> readSources() throws IOException { return ComponentSpacingGenerator.readSources(null, PROJECT); }
    private Map<String, Integer> values(Map<String, String> sources) { return ComponentSpacingGenerator.values(sources); }
    private String generate() throws IOException { return ComponentSpacingGenerator.generate(PROJECT); }
    private Map<String, Integer> valuesWith(String key, String replacement, String marker) throws IOException {
        Map<String, String> sources = readSources();
        sources.put(key, sources.get(key).replace(marker, replacement));
        return values(sources);
    }

    @Test void verifiedSourceDefaultsGenerateCompleteAccessor() throws Exception {
        Map<String, Integer> values = values(readSources());
        String generated = generate();
        assertEquals(Set.of("SECTION_TOP", "SECTION_BOTTOM", "SECTION_HEADER", "SECTION_GAP", "RADIO_TITLE_START",
            "PANEL_BOTTOM", "CHECKBOX_TOP", "RADIO_TOP", "RADIO_BOTTOM", "BUTTON_TOP", "BUTTON_BOTTOM",
            "CHECKBOX_DESCRIPTION_BOTTOM", "CHECKBOX_BOTTOM", "RADIO_TITLE_GAP", "RADIO_DESCRIPTION_TOP",
            "RADIO_DESCRIPTION_BOTTOM", "RADIO_DESCRIPTION_ABOVE_BOTTOM", "RADIO_TITLE_TEXT", "RADIO_HEIGHT",
            "RADIO_TEXT", "RADIO_ITEM_PADDING", "RADIO_ITEM_MIN_WIDTH", "RADIO_DESCRIPTION_TEXT",
            "RADIO_DESCRIBED_BOTTOM", "RADIO_TITLELESS_DESCRIPTION_TOP", "BUTTON_DESCRIPTION_TEXT",
            "BUTTON_DESCRIPTION_GAP", "CHECKBOX_DESCRIPTION_GAP", "CHECKBOX_CONTENT_TOP", "CHECKBOX_HEIGHT",
            "BUTTON_HEIGHT", "BUTTON_HORIZONTAL_PADDING", "BUTTON_DESCRIPTION_TOP", "BUTTON_DESCRIPTION_BOTTOM"),
            values.keySet());
        assertEquals(38, values.get("BUTTON_HORIZONTAL_PADDING"));
        assertEquals(0, values.get("RADIO_DESCRIBED_BOTTOM"));
        for (Map.Entry<String, Integer> row : values.entrySet())
            assertTrue(generated.contains("static final int " + row.getKey() + " = " + row.getValue() + ";"), row.getKey());
        assertTrue(generated.contains("hasDescription ? CHECKBOX_DESCRIPTION_BOTTOM : CHECKBOX_BOTTOM"));
        assertFalse(generated.contains("android."));
        assertFalse(generated.contains("ru.voboost.components."));
    }

    @Test void describedRadioRoleIsExactSourceOwnedAndRejectsAmbiguousContext() throws Exception {
        Map<String, String> sources = readSources();
        final String original = "Radio.create(this, theme, LANGUAGE, powerModeButtons, \"electric\")";
        final String marker = ".margin(0, 0, 0, 0)";
        String demo = sources.get("radio_demo");
        int start = demo.indexOf(original), margin = demo.indexOf(marker, start);
        Map<String, String> updated = new HashMap<>(sources);
        updated.put("radio_demo", demo.substring(0, margin) + demo.substring(margin).replace(marker, ".margin(0, 0, 0, 7)"));
        assertEquals(7, values(updated).get("RADIO_DESCRIBED_BOTTOM"));
        for (String candidate : new String[] {demo.replace(original, original.replace("\"electric\"", "\"unknown\"")), demo + demo.substring(start)}) {
            updated.put("radio_demo", candidate);
            assertThrows(IllegalArgumentException.class, () -> values(updated));
        }
    }

    @Test void titlelessAboveGapFollowsComponentAndRejectsUnconditionalGap() throws Exception {
        Map<String, String> sources = readSources();
        assertEquals(0, values(sources).get("RADIO_TITLELESS_DESCRIPTION_TOP"));
        sources.put("radio", sources.get("radio").replace(
            "descAboveParams.topMargin = hasTitle ? RadioTextDimensions.TITLE_TO_DESCRIPTION_GAP_PX : 0;",
            "descAboveParams.topMargin = RadioTextDimensions.TITLE_TO_DESCRIPTION_GAP_PX;"));
        assertThrows(IllegalArgumentException.class, () -> values(sources));
    }

    @Test void snapshotByteDriftIsRejectedBeforeGeneration(@TempDir Path directory) throws Exception {
        Path copied = directory.resolve("snapshot");
        copy(ComponentSpacingGenerator.here(PROJECT), copied.resolve("tools/component-spacing"));
        Path source = copied.resolve("tools/component-spacing/sources/section_theme.java.txt");
        Files.write(source, concat(Files.readAllBytes(source), new byte[] {'\n'}));
        assertThrows(IllegalArgumentException.class, () -> ComponentSpacingGenerator.readSources(null, copied));
    }
    private static void copy(Path root, Path target) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.collect(Collectors.toList())) {
                Path destination = target.resolve(root.relativize(path).toString());
                if (Files.isDirectory(path)) Files.createDirectories(destination);
                else { Files.createDirectories(destination.getParent()); Files.write(destination, Files.readAllBytes(path)); }
            }
        }
    }
    private static byte[] concat(byte[] left, byte[] right) {
        byte[] result = Arrays.copyOf(left, left.length + right.length);
        System.arraycopy(right, 0, result, left.length, right.length);
        return result;
    }

    @Test void generationTracksTheSourceNotASecondNumericTable() throws Exception {
        Map<String, Integer> old = values(readSources());
        Map<String, String> sources = readSources();
        sources.put("section_theme", sources.get("section_theme").replace("CONTENT_PADDING_TOP = 40;", "CONTENT_PADDING_TOP = 41;"));
        sources.put("section", sources.get("section").replace("(checkbox.hasDescription() ? 35 : 42)", "(checkbox.hasDescription() ? 36 : 43)"));
        sources.put("button_theme", sources.get("button_theme").replace("PADDING_HORIZONTAL_PX = 38f;", "PADDING_HORIZONTAL_PX = 39f;"));
        Map<String, Integer> updated = values(sources);
        assertEquals(old.get("BUTTON_HORIZONTAL_PADDING") + 1, updated.get("BUTTON_HORIZONTAL_PADDING"));
        assertEquals(old.get("SECTION_TOP") + 1, updated.get("SECTION_TOP"));
        assertEquals(old.get("CHECKBOX_DESCRIPTION_BOTTOM") + 1, updated.get("CHECKBOX_DESCRIPTION_BOTTOM"));
        assertEquals(old.get("CHECKBOX_BOTTOM") + 1, updated.get("CHECKBOX_BOTTOM"));
    }

    @Test void horizontalPaddingDeclarationIsRequiredAndUnambiguous() throws Exception {
        for (String mutation : new String[] {"PADDING_HORIZONTAL_PX = unknown;", "PADDING_HORIZONTAL_PX = 38f; PADDING_HORIZONTAL_PX = 38f;"})
            assertThrows(IllegalArgumentException.class, () -> valuesWith("button_theme", mutation, "PADDING_HORIZONTAL_PX = 38f;"));
    }

    @Test void missingAndAmbiguousDefaultDeclarationsFailClosed() throws Exception {
        for (String mutation : new String[] {"CONTENT_PADDING_TOP = 40", "CONTENT_PADDING_TOP = 40; CONTENT_PADDING_TOP = 40"}) {
            assertThrows(IllegalArgumentException.class, () -> {
                Map<String, String> sources = readSources();
                sources.put("section_theme", sources.get("section_theme").replace("CONTENT_PADDING_TOP = 40", mutation));
                if ("CONTENT_PADDING_TOP = 40".equals(mutation))
                    sources.put("section_theme", sources.get("section_theme").replace("CONTENT_PADDING_TOP = 40;", "CONTENT_PADDING_TOP = unknown;"));
                values(sources);
            });
        }
    }
}
