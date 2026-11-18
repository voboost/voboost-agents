package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/** Exact OEM checks run by testOemFonts. Inputs are supplied locally and never committed as test resources. */
final class FontCyrillicOemIntegrationTest {
    @Test
    void exactSemiboldPlanAndStructuralPatcherProduceTheExternalCorrectedFont() throws Exception {
        byte[] source = fixture("semibold-defective.ttf");
        byte[] before = source.clone();
        byte[] expected = fixture("semibold-corrected.ttf");
        assertTrue(FontCyrillicPatchPlan.generated().matchesInput(source));
        assertTrue(FontCyrillicPatchPlan.generated().matchesOutput(expected));
        FontCyrillicTrueTypeAdvanceFix.Result structural =
                FontCyrillicTrueTypeAdvanceFix.patch(source);
        assertEquals(63, structural.glyphsPatched);
        assertArrayEquals(expected, structural.bytes);
        assertArrayEquals(expected, FontCyrillicPatchPlan.apply(source.clone()));
        assertFalse(FontCyrillicTrueTypeAdvanceFix.patch(expected).changed());
        assertArrayEquals(before, source);
    }

    @Test
    void compressedRegularFontProducesTheExternalPinnedCorrectedFont() throws Exception {
        byte[] source = fixture("regular-defective.ttf");
        byte[] before = source.clone();
        byte[] expected = fixture("regular-corrected.ttf");
        byte[] result = FontCyrillicRegularFix.patch(source);
        assertArrayEquals(expected, result);
        assertTrue(FontCyrillicRegularFix.patch(result) == null);
        byte[] drifted = source.clone();
        drifted[100] ^= 1;
        assertTrue(FontCyrillicRegularFix.patch(drifted) == null);
        assertArrayEquals(before, source);
    }

    private static byte[] fixture(String name) throws Exception {
        String directory = System.getProperty("oemFontFixturesDir", "");
        assertTrue(
                !directory.isEmpty(),
                "exact OEM tests require -PoemFontFixturesDir=<external-directory>");
        Path path = Paths.get(directory).resolve(name);
        assertTrue(Files.isRegularFile(path), "missing external OEM input: " + path);
        return Files.readAllBytes(path);
    }
}
