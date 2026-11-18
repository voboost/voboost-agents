package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

public final class LauncherAppsMonochromeDetailsTest {
    @Test
    public void opaqueContrastingInnerDetailRejectsTheMatchingMonochromeHole() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xffffffff);
        triangle(foreground, 64, 0xffffffff);
        triangle(monochrome, 64, 0);
        assertTrue(lost(foreground, monochrome));
        assertEquals(0xffffffff, foreground[32 * 64 + 30], "the authored colour is retained");
        assertEquals(0, monochrome[32 * 64 + 30], "the mask is never filled or repainted");
    }

    @Test
    public void realTransparentCavityKeepsTheAuthorMonochrome() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xffffffff);
        triangle(foreground, 64, 0);
        triangle(monochrome, 64, 0);
        assertFalse(lost(foreground, monochrome));
    }

    @Test
    public void uniformOpaqueFillDoesNotProveAnAuthoredInnerDetail() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xffffffff);
        triangle(monochrome, 64, 0);
        assertFalse(lost(foreground, monochrome));
    }

    @Test
    public void openExteriorCutoutIsNotAnInnerDetail() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xffffffff);
        triangle(foreground, 64, 0xffffffff);
        triangle(monochrome, 64, 0);
        for (int y = 0; y <= 32; y++) for (int x = 29; x <= 31; x++) monochrome[y * 64 + x] = 0;
        assertFalse(lost(foreground, monochrome));
    }

    @Test
    public void diagonalExteriorOpeningIsAlsoNotAClosedHole() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xffffffff);
        triangle(foreground, 64, 0xffffffff);
        triangle(monochrome, 64, 0);
        for (int d = 0; d <= 30; d++) monochrome[d * 64 + d] = 0;
        assertFalse(lost(foreground, monochrome));
    }

    @Test
    public void monochromeRgbDoesNotChangeTheOpaqueDetailDecision() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xff000000);
        triangle(foreground, 64, 0xffffffff);
        triangle(monochrome, 64, 0);
        assertTrue(lost(foreground, monochrome));
    }

    @Test
    public void disconnectedOrOpaqueForegroundFieldCannotBorrowMaskValidation() {
        int[] foreground = new int[64 * 64], monochrome = body(64, 0xffffffff);
        java.util.Arrays.fill(foreground, 0xffff0033);
        triangle(foreground, 64, 0xffffffff);
        triangle(monochrome, 64, 0);
        assertFalse(lost(foreground, monochrome));
    }

    @Test
    public void differentOuterShapesCannotReplaceTheAuthorMonochrome() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xffffffff);
        triangle(foreground, 64, 0xffffffff);
        triangle(monochrome, 64, 0);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 16; x++) foreground[y * 64 + x] = 0;
        assertFalse(lost(foreground, monochrome));
    }

    @Test
    public void translucentInteriorDoesNotBecomeOpaqueCoverage() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xffffffff);
        triangle(foreground, 64, 0x80ffffff);
        triangle(monochrome, 64, 0);
        assertFalse(lost(foreground, monochrome));
    }

    @Test
    public void onePixelMaskNoiseDoesNotOverrideMonochromePreference() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xffffffff);
        foreground[32 * 64 + 32] = 0xffffffff;
        monochrome[32 * 64 + 32] = 0;
        assertFalse(lost(foreground, monochrome));
    }

    @Test
    public void preservingOneOpaqueDetailAlsoPreservesAnotherRealCavity() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(64, 0xffffffff);
        triangle(foreground, 64, 0xffffffff);
        triangle(monochrome, 64, 0);
        for (int y = 23; y < 29; y++)
            for (int x = 15; x < 20; x++) foreground[y * 64 + x] = monochrome[y * 64 + x] = 0;
        assertTrue(lost(foreground, monochrome));
        assertEquals(0, foreground[25 * 64 + 17]);
    }

    @Test
    public void equivalentLayersAtDifferentRasterResolutionsStillMatch() {
        int[] foreground = body(64, 0xffff0033), monochrome = body(128, 0xffffffff);
        triangle(foreground, 64, 0xffffffff);
        triangle(monochrome, 128, 0);
        assertTrue(LauncherAppsMonochromeDetails.lost(foreground, 64, 64, monochrome, 128, 128));
    }

    @Test
    public void aspectMismatchCannotBorrowAnUnrelatedMonochromeShape() {
        assertFalse(
                LauncherAppsMonochromeDetails.lost(
                        body(64, 0xffff0033), 64, 64, new int[64 * 48], 64, 48));
    }

    @Test
    public void opaqueWhiteDetailSurvivesShadowAndDifferentDetachedKeyLayout() {
        int[] foreground = decoratedParent(96, 112, 20, 8, 0xffff0033, 0xffffffff, true);
        int[] monochrome = decoratedParent(96, 96, 14, 2, 0xffffffff, 0, false);
        int[] original = foreground.clone();
        assertTrue(LauncherAppsMonochromeDetails.lost(foreground, 96, 112, monochrome, 96, 96));
        assertArrayEquals(original, foreground, "the author source is selected without painting");
    }

    @Test
    public void opaqueDarkDetailPreservesItsAuthoredPolarityToo() {
        int[] foreground = decoratedParent(96, 112, 20, 8, 0xffdddddd, 0xff101010, true);
        int[] monochrome = decoratedParent(96, 96, 14, 2, 0xffffffff, 0, false);
        assertTrue(LauncherAppsMonochromeDetails.lost(foreground, 96, 112, monochrome, 96, 96));
    }

    @Test
    public void shadowCannotTurnARealTransparentInnerCavityIntoOpaqueDetail() {
        int[] foreground = decoratedParent(96, 112, 20, 8, 0xffff0033, 0, true);
        int[] monochrome = decoratedParent(96, 96, 14, 2, 0xffffffff, 0, false);
        assertFalse(LauncherAppsMonochromeDetails.lost(foreground, 96, 112, monochrome, 96, 96));
    }

    @Test
    public void unrelatedParentShapeStillFailsDespiteOpaqueContrastingDetail() {
        int[] foreground = decoratedParent(96, 112, 20, 8, 0xffff0033, 0xffffffff, true);
        int[] monochrome = decoratedParent(96, 96, 14, 2, 0xffffffff, 0, false);
        for (int y = 0; y < 112; y++) for (int x = 0; x < 36; x++) foreground[y * 96 + x] = 0;
        assertFalse(LauncherAppsMonochromeDetails.lost(foreground, 96, 112, monochrome, 96, 96));
    }

    private static int[] decoratedParent(
            int width, int height, int left, int top, int color, int detail, boolean shadow) {
        int[] result = new int[width * height];
        if (shadow) {
            for (int y = 45; y < 108; y++)
                for (int x = 2; x < 94; x++) result[y * width + x] = 0x33aa3344;
        }
        // One grey key touches the parent; other keys and the glow stay outside it.
        for (int y = 69; y < 85; y++)
            for (int x = 12; x < 84; x++) if (x % 24 < 15) result[y * width + x] = 0xff8899aa;
        int[] parent = body(64, color);
        int[] shape = parent.clone();
        triangle(parent, 64, detail);
        for (int y = 0; y < 64; y++)
            for (int x = 0; x < 64; x++)
                if (shape[y * 64 + x] != 0)
                    result[(top + y) * width + left + x] = parent[y * 64 + x];
        return result;
    }

    private static boolean lost(int[] foreground, int[] monochrome) {
        return LauncherAppsMonochromeDetails.lost(foreground, 64, 64, monochrome, 64, 64);
    }

    private static int[] body(int size, int color) {
        int[] result = new int[size * size];
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                double dx = (x + 0.5) / size - 0.5, dy = (y + 0.5) / size - 0.5;
                if (dx * dx + dy * dy < 0.25) result[y * size + x] = color;
            }
        return result;
    }

    private static void triangle(int[] pixels, int size, int color) {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                double xx = (x + 0.5) / size, yy = (y + 0.5) / size;
                if (xx >= 0.36 && xx < 0.69 && Math.abs(yy - 0.5) < (0.69 - xx) * 0.7)
                    pixels[y * size + x] = color;
            }
    }
}
