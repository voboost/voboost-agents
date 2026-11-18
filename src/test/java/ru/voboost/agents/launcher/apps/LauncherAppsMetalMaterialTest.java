package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

final class LauncherAppsMetalMaterialTest {
    @Test
    void restoresIntermediateBodyTonesWithoutTouchingAlphaOrRim() {
        int width = 64;
        int[] pixels = new int[width * width];
        for (int y = 4; y < 60; y++)
            for (int x = 4; x < 60; x++) {
                int value = 120 - (y / 6) * 4;
                pixels[y * width + x] =
                        (130 << 24) | (value << 16) | ((value + 12) << 8) | (value + 28);
            }
        int[] original = pixels.clone();
        int[] material = LauncherAppsMetalMaterial.prepare(pixels, width, width);
        int oldSteps = 0, newSteps = 0;
        for (int y = 15; y < 49; y++) {
            if (pixels[y * width + 32] != pixels[(y - 1) * width + 32]) oldSteps++;
            if (material[y * width + 32] != material[(y - 1) * width + 32]) newSteps++;
        }
        assertTrue(newSteps > oldSteps * 2, "six-pixel plateaus gain intermediate tones");
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                assertEquals(pixels[index] >>> 24, material[index] >>> 24);
                if (x < 8 || x >= 56 || y < 8 || y >= 56)
                    assertEquals(pixels[index], material[index], "native rim remains exact");
                assertTrue(
                        Math.abs(((pixels[index] >>> 16) & 255) - ((material[index] >>> 16) & 255))
                                <= 2);
            }
        assertArrayEquals(original, pixels, "immutable native snapshot is not edited");
    }

    @Test
    void calibratesTheWholeUpperFieldWithoutCopyingTheNativeSymbolOrChangingTheRim() {
        int width = 64;
        int[] frame = new int[width * width], surface = new int[width * width];
        java.util.Arrays.fill(frame, 0xff8c9aac);
        java.util.Arrays.fill(surface, 0xff6e7c8e);
        for (int y = 32; y < 40; y++)
            for (int x = 16; x < 48; x++) surface[y * width + x] = 0xfff0f4f8;
        int[] result = LauncherAppsMetalMaterial.prepare(frame, surface, width, width);
        for (int y = 10; y < 24; y++)
            for (int x = 10; x < 54; x++)
                assertEquals(surface[y * width + x], result[y * width + x]);
        assertEquals(frame[35 * width + 32], result[35 * width + 32], "native glyph is not copied");
        assertEquals(frame[2 * width + 32], result[2 * width + 32], "native rim stays exact");
        java.util.Arrays.fill(surface, 0xff6e7c8e);
        assertArrayEquals(
                frame,
                LauncherAppsMetalMaterial.prepare(frame, surface, width, width),
                "unproven glyph-free reference does not calibrate the material");
    }

    @Test
    void strongInternalContrastIsNotSmearedAcrossTheBoundary() {
        int width = 48;
        int[] pixels = new int[width * width];
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++)
                pixels[y * width + x] = x < 24 ? 0xff101820 : 0xffd0d8e0;
        assertArrayEquals(pixels, LauncherAppsMetalMaterial.prepare(pixels, width, width));
    }
}
