package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

public final class LauncherAppsMetalAccentsTest {
    @Test
    public void coloredAccentIsBrighterThanMetalAndRetainsItsGradient() {
        double shadow = LauncherAppsMetalAccents.emphasize(100, 1);
        double middle = LauncherAppsMetalAccents.emphasize(180, 1);
        double highlight = LauncherAppsMetalAccents.emphasize(240, 1);
        assertTrue(shadow > 150);
        assertTrue(middle > 210);
        assertTrue(highlight > middle);
        assertTrue(middle > shadow);
        assertTrue(highlight < 255);
        assertEquals(180, LauncherAppsMetalAccents.emphasize(180, 0), 0);
    }

    @Test
    public void broadStandaloneLightSurfaceRetainsBodyReflection() {
        int width = 100;
        int[] pixels = new int[width * width];
        rectangle(pixels, width, 15, 15, 85, 85, 0xffffffff);
        float[] mask = LauncherAppsMetalAccents.capture(pixels, width, width);
        assertEquals(
                0, mask[50 * width + 50], .001, "broad light fill retains the body reflection");
        rectangle(pixels, width, 25, 25, 75, 75, 0);
        mask = LauncherAppsMetalAccents.capture(pixels, width, width);
        assertEquals(0, mask[20 * width + 50], .001, "a thin outline remains metal body");
        rectangle(pixels, width, 15, 15, 85, 85, 0xffffffff);
        rectangle(pixels, width, 15, 15, 50, 85, 0xff808080);
        mask = LauncherAppsMetalAccents.capture(pixels, width, width);
        assertEquals(0, mask[50 * width + 70], .001, "authored planes remain intact");
        Arrays.fill(pixels, 0xffffffff);
        mask = LauncherAppsMetalAccents.capture(pixels, width, width);
        assertEquals(0, mask[50 * width + 50], .001, "an opaque full tile is not a cutout panel");
    }

    @Test
    public void detachedWhiteDetailsRetainReliefBesideBroadBody() {
        int width = 100;
        int[] pixels = new int[width * width];
        rectangle(pixels, width, 15, 25, 85, 85, 0xffffffff);
        rectangle(pixels, width, 45, 10, 59, 21, 0xffffffff);
        rectangle(pixels, width, 62, 10, 76, 21, 0xffffffff);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, width, width);
        assertEquals(0, selection.mask[50 * width + 50], .001);
        assertEquals(.85, selection.mask[15 * width + 50], .001);
        assertEquals(.85, selection.mask[15 * width + 67], .001);
        assertEquals(0, selection.flat[15 * width + 50], .001);
        assertEquals(0, selection.flat[15 * width + 67], .001);
    }

    @Test
    public void minorColoredLetterInNeutralWordmarkGetsRaisedAccent() {
        int width = 80;
        int[] pixels = new int[width * width];
        for (int row = 0; row < 2; row++)
            for (int column = 0; column < 3; column++)
                for (int y = 5 + row * 35; y < 30 + row * 35; y++)
                    for (int x = 4 + column * 16; x < 12 + column * 16; x++)
                        pixels[y * width + x] = 0xffffffff;
        for (int y = 13; y <= 21; y++)
            for (int x = 60; x <= 68; x++)
                if ((x - 64) * (x - 64) + (y - 17) * (y - 17) <= 16)
                    pixels[y * width + x] = 0xffffc000;
        float[] mask = LauncherAppsMetalAccents.select(pixels, width, width).bright;
        assertTrue(mask[17 * width + 64] > .8, "minor colored component is brighter metal");
        assertEquals(0, mask[10 * width + 7], .001, "neutral body remains metal");
        for (int i = 0; i < pixels.length; i++) if (pixels[i] == 0xffffffff) pixels[i] = 0xff20a0ff;
        mask = LauncherAppsMetalAccents.capture(pixels, width, width);
        assertEquals(0, mask[17 * width + 64], .001, "colored artwork is not all accented");
    }

    @Test
    public void stripedColoredDetailKeepsItsDrawingAndUsesBrighterMetal() {
        int width = 100;
        int[] pixels = new int[width * width];
        for (int row = 0; row < 2; row++)
            for (int column = 0; column < 3; column++)
                rectangle(
                        pixels,
                        width,
                        5 + column * 15,
                        5 + row * 35,
                        15 + column * 15,
                        25 + row * 35,
                        0xffffffff);
        for (int y = 10; y <= 30; y++)
            for (int x = 65; x <= 85; x++)
                if ((x - 75) * (x - 75) + (y - 20) * (y - 20) <= 100)
                    pixels[y * width + x] = x < 75 ? 0xffffc000 : 0xff101010;
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, width, width);
        assertEquals(
                0, selection.mask[20 * width + 70], .001, "colored detail is not a new sphere");
        assertEquals(
                0,
                selection.mask[20 * width + 80],
                .001,
                "the authored dark stripe retains the normal material");
        assertEquals(1, selection.bright[20 * width + 70], .001);
        assertEquals(1, selection.bright[20 * width + 80], .001);
        assertEquals(0, selection.bright[10 * width + 10], .001);
        assertEquals(0, selection.flat[20 * width + 70], .001);
        assertEquals(
                0,
                selection.mask[10 * width + 10],
                .001,
                "neutral wordmark strokes remain body material");
        for (int i = 0; i < pixels.length; i++) if (pixels[i] == 0xffffffff) pixels[i] = 0xff20a0ff;
        assertEquals(
                0,
                LauncherAppsMetalAccents.capture(pixels, width, width)[20 * width + 70],
                .001,
                "a broadly colored icon is not a neutral wordmark");
    }

    @Test
    public void circularAccentRetainsAnInteriorHighlightAndLowerShadow() {
        for (int radius : new int[] {6, 12, 30}) {
            int width = radius * 4;
            float[] mask = circle(width, radius);
            float[] before = mask.clone();
            float[] light = LauncherAppsMetalAccents.light(mask, width, width);
            int center = radius * 2;
            float lobe = light[(center - radius / 3) * width + center - radius / 3];
            float top = light[(center - radius / 2) * width + center];
            float lowerRight = light[(center + radius / 2) * width + center + radius / 2];
            assertTrue(lobe > 225 && lobe < 250, "the interior owns the curved highlight");
            assertTrue(top > 225 && top < 250, "the interior upper face stays bright");
            assertTrue(lobe - lowerRight > 65, "small spheres retain the full tonal range");
            assertEquals(0, light[0], 0);
            assertArrayEquals(before, mask, 0);
        }
    }

    @Test
    public void elongatedAccentHasARoundedCrossSection() {
        int width = 100;
        float[] mask = new float[width * width];
        for (int y = 40; y < 60; y++) for (int x = 10; x < 90; x++) mask[y * width + x] = .85f;
        float[] light = LauncherAppsMetalAccents.light(mask, width, width);
        float upperShoulder = light[44 * width + 50];
        float upperEdge = light[40 * width + 50];
        float center = light[50 * width + 50];
        float lowerShoulder = light[57 * width + 50];
        assertTrue(
                upperEdge > 225 && upperEdge < 250, "the whole figure shares a bright upper face");
        assertTrue(upperShoulder > center + 8, "the global cross-section has curvature");
        assertTrue(upperShoulder > lowerShoulder + 70, "the lower face is visibly dark");
        assertTrue(center > 170 && center < 225);
    }

    @Test
    public void surfaceLightingStaysBoundedDeterministicAndIndependentOfAccentStrength() {
        int width = 80;
        float[] full = circle(width, 17), partial = full.clone();
        for (int i = 0; i < partial.length; i++) partial[i] *= .70f;
        float[] light = LauncherAppsMetalAccents.light(full, width, width);
        assertArrayEquals(light, LauncherAppsMetalAccents.light(full, width, width), 0);
        assertArrayEquals(light, LauncherAppsMetalAccents.light(partial, width, width), .001f);
        for (int i = 0; i < light.length; i++) {
            assertTrue(Float.isFinite(light[i]));
            if (full[i] == 0) assertEquals(0, light[i], 0);
            else assertTrue(light[i] >= 40 && light[i] <= 254);
        }
    }

    @Test
    public void fullSphereIncludesTheAsymmetricOuterAnnulus() {
        int width = 68;
        float[] light = LauncherAppsMetalAccents.light(circle(width, 17), width, width);
        // OEM center (74.5, 74.5), radius 17: the entire footprint, not just its core.
        int[] x = {74, 74, 74, 74, 74, 59, 90, 58, 91, 63, 86, 63, 86, 60, 89, 66, 83};
        int[] y = {60, 66, 74, 82, 90, 74, 74, 74, 74, 63, 63, 86, 86, 82, 82, 89, 89};
        double[] reference = {
            241.366, 245.294, 215.452, 175.605, 112.461, 175.605, 169.320,
            137.256, 163.032, 206.193, 206.193, 107.452, 122.068, 123.533,
            136.064, 101.664, 110.781
        };
        for (int i = 0; i < x.length; i++) {
            double radius = Math.hypot(x[i] - 74.5, y[i] - 74.5);
            assertEquals(
                    reference[i], light[(y[i] - 41) * width + x[i] - 41], radius < 16 ? 8 : 30);
        }
        double sum = 0, asymmetry = 0;
        int count = 0;
        for (int py = 17; py < 51; py++)
            for (int px = 17; px < 51; px++) {
                double radius = Math.hypot(px - 33.5, py - 33.5);
                if (radius < 16 || radius >= 17) continue;
                sum += light[py * width + px];
                if (px < 33.5) asymmetry += light[py * width + px] - light[py * width + 67 - px];
                count++;
            }
        assertEquals(159.809, sum / count, 5, "the annulus retains only the lower-left rim shadow");
        assertEquals(
                -4.042,
                2 * asymmetry / count,
                5,
                "the annulus no longer receives a global dark rim");
        assertTrue(light[22 * width + 45] > light[45 * width + 22] + 60);
    }

    @Test
    public void holesAndLocalStrokeWidthsDoNotRelightTheWholeFigure() {
        int width = 80;
        float[] solid = new float[width * width];
        for (int y = 10; y < 70; y++) for (int x = 10; x < 70; x++) solid[y * width + x] = 1;
        float[] cut = solid.clone();
        for (int y = 25; y < 55; y++) for (int x = 25; x < 55; x++) cut[y * width + x] = 0;
        float[] a = LauncherAppsMetalAccents.light(solid, width, width);
        float[] b = LauncherAppsMetalAccents.light(cut, width, width);
        for (int i = 0; i < cut.length; i++)
            if (cut[i] != 0) assertEquals(a[i], b[i], 0, "inner cuts do not add reflections");
    }

    private static float[] circle(int width, int radius) {
        float[] mask = new float[width * width];
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++)
                if (Math.hypot(x + .5 - width / 2., y + .5 - width / 2.) <= radius)
                    mask[y * width + x] = 1;
        return mask;
    }

    @Test
    public void letterAndBarOnlyClipOneGlobalSurfaceWithoutRelightingTheirStrokes() {
        int width = 80;
        float[][] shapes = {letter(width), bar(width)};
        int[][] bounds = {{10, 10, 60, 70}, {10, 30, 70, 40}};
        for (int shape = 0; shape < shapes.length; shape++) {
            float[] before = shapes[shape].clone();
            float[] actual = LauncherAppsMetalAccents.light(shapes[shape], width, width);
            int[] b = bounds[shape];
            float[] solid = new float[width * width];
            for (int y = b[1]; y < b[3]; y++)
                for (int x = b[0]; x < b[2]; x++) solid[y * width + x] = 1;
            float[] whole = LauncherAppsMetalAccents.light(solid, width, width);
            for (int i = 0; i < actual.length; i++)
                if (shapes[shape][i] > 0)
                    assertEquals(whole[i], actual[i], 0, "contours only clip the whole field");
                else assertEquals(0, actual[i], 0, "holes and exterior stay empty");
            assertArrayEquals(before, shapes[shape], 0);
        }
    }

    @Test
    public void letterLowerLeftIsDarkestWhileItsRightLegReceivesDiagonalFill() {
        int width = 80;
        float[] light = LauncherAppsMetalAccents.light(letter(width), width, width);
        float lowerLeft = light[64 * width + 15];
        float rightLeg = light[64 * width + 50];
        assertTrue(lowerLeft < 110, "the lower left keeps the deep shadow");
        assertTrue(rightLeg > 140, "the right leg receives the continuous lower-right fill");
        assertTrue(rightLeg > lowerLeft + 45, "the two lower legs must not share a dark shade");
        assertTrue(
                light[15 * width + 15] > light[15 * width + 54] + 15,
                "the upper-left face owns the strongest directional key");
    }

    @Test
    public void thinBarKeepsTheSameDiagonalDirectionAcrossItsWholeSpan() {
        int width = 80;
        float[] light = LauncherAppsMetalAccents.light(bar(width), width, width);
        assertTrue(light[38 * width + 64] > light[38 * width + 15] + 45);
        assertTrue(light[31 * width + 15] > light[31 * width + 64] + 15);
        for (int x = 11; x < 70; x++)
            assertTrue(
                    light[39 * width + x] > light[39 * width + x - 1],
                    "the lower span has no isolated dark spot or flat clipped band");
    }

    @Test
    public void nonroundSurfaceChangesSmoothlyAcrossItsBounds() {
        int width = 100;
        float[] mask = new float[width * width];
        Arrays.fill(mask, 1);
        float[] light = LauncherAppsMetalAccents.light(mask, width, width);
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++) {
                float value = light[y * width + x];
                assertTrue(value > 80 && value < 246);
                if (x > 0) assertTrue(Math.abs(value - light[y * width + x - 1]) < 3);
                if (y > 0) assertTrue(Math.abs(value - light[(y - 1) * width + x]) < 5);
            }
    }

    private static float[] letter(int width) {
        float[] mask = new float[width * width];
        for (int y = 10; y < 70; y++) for (int x = 10; x < 20; x++) mask[y * width + x] = 1;
        for (int y = 10; y < 20; y++) for (int x = 10; x < 60; x++) mask[y * width + x] = 1;
        for (int y = 35; y < 45; y++) for (int x = 10; x < 60; x++) mask[y * width + x] = 1;
        for (int y = 10; y < 45; y++) for (int x = 50; x < 60; x++) mask[y * width + x] = 1;
        for (int y = 45; y < 70; y++)
            for (int x = 25 + y - 45; x < 35 + y - 45; x++) mask[y * width + x] = 1;
        return mask;
    }

    private static float[] bar(int width) {
        float[] mask = new float[width * width];
        for (int y = 30; y < 40; y++) for (int x = 10; x < 70; x++) mask[y * width + x] = 1;
        return mask;
    }

    @Test
    public void accentChromaRetainsBlueGrayCalibrationWithoutChangingAlphaOrY() {
        for (int source : new int[] {0x80d7e0e6, 0x80e6ecf0, 0x80c7d3dc, 0x80aabac5}) {
            double y =
                    .2126 * ((source >>> 16) & 255)
                            + .7152 * ((source >>> 8) & 255)
                            + .0722 * (source & 255);
            int value = (int) Math.round(y);
            int result =
                    LauncherAppsMetalAccents.tint(0x80000000 | value << 16 | value << 8 | value);
            assertEquals(0x80, result >>> 24);
            assertEquals(
                    1.20 * ((source & 255) - ((source >>> 16) & 255)),
                    (result & 255) - ((result >>> 16) & 255),
                    1);
            double resultY =
                    .2126 * ((result >>> 16) & 255)
                            + .7152 * ((result >>> 8) & 255)
                            + .0722 * (result & 255);
            assertEquals(value, resultY, .6);
        }
    }

    @Test
    public void detailedSphereKeepsTheIsolatedSourceGlintAboveTheOldCap() {
        int width = 68;
        float[] light = LauncherAppsMetalAccents.light(circle(width, 17), width, width);
        // Source Music pixel (74, 63) is RGB (252, 253, 254), encoded Y 252.86.
        assertEquals(252.86, light[22 * width + 33], 3);
        assertTrue(light[22 * width + 33] > 250);
        for (float value : light) assertTrue(value <= 254);
    }

    @Test
    public void accentChromaKeepsEncodedYAcrossTheUsedSurfaceRange() {
        for (int value = 40; value <= 254; value++) {
            int result =
                    LauncherAppsMetalAccents.tint(0x7f000000 | value << 16 | value << 8 | value);
            assertEquals(0x7f, result >>> 24);
            double y =
                    .2126 * ((result >>> 16) & 255)
                            + .7152 * ((result >>> 8) & 255)
                            + .0722 * (result & 255);
            assertEquals(value, y, .6);
        }
    }

    @Test
    public void authoredPlaneLightingIsSeparateFromTextOverABackground() {
        int[] planes = new int[96 * 96];
        Arrays.fill(planes, 0xffeba704);
        rectangle(planes, 96, 0, 0, 96, 32, 0xffffdc4f);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(planes, 96, 96);
        assertTrue(selection.planes);
        assertTrue(selection.mask[12 * 96 + 48] > 0);
        assertEquals(0, selection.mask[62 * 96 + 48], 0);
        int[] text = new int[96 * 96];
        Arrays.fill(text, 0xff4c80ff);
        rectangle(text, 96, 35, 35, 61, 41, 0xffffffff);
        assertFalse(LauncherAppsMetalAccents.select(text, 96, 96).planes);
    }

    @Test
    public void containedDetachedDetailIsFlatWithoutParentOrSourceMutation() {
        int width = 100, height = 100;
        int[] pixels = frame(width, height);
        rectangle(pixels, width, 40, 40, 60, 60, 0x80ffffff);
        int[] before = pixels.clone();
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, width, height);
        assertEquals(1, selection.flat[50 * width + 50], 0);
        assertEquals(0, count(selection.mask));
        assertEquals(0, selection.flat[12 * width + 50], 0);
        assertEquals(0, selection.flat[0], 0);
        assertArrayEquals(before, pixels);
        assertEquals(400, count(selection.flat));
    }

    @Test
    public void openParentKeepsItsDetachedDetailRaised() {
        int[] pixels = frame(100, 100);
        rectangle(pixels, 100, 0, 35, 35, 65, 0);
        rectangle(pixels, 100, 43, 43, 57, 57, 0xffffffff);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, 100, 100);
        assertEquals(196, count(selection.mask));
        assertEquals(1, selection.mask[50 * 100 + 50], 0);
        assertEquals(0, count(selection.flat));
    }

    @Test
    public void embeddedLightDetailHasAGentleCoolGradientWithoutClipping() {
        int previous = 256;
        for (int step = 0; step <= 100; step++) {
            int color = LauncherAppsMetalAccents.flatColor(step / 100.);
            int red = (color >>> 16) & 255, green = (color >>> 8) & 255, blue = color & 255;
            assertEquals(255, color >>> 24);
            assertTrue(blue > green && green > red);
            assertTrue(red <= previous && (step == 0 || previous - red <= 2));
            previous = red;
        }
        assertTrue((LauncherAppsMetalAccents.flatColor(0) & 255) < 255);
        assertTrue(((LauncherAppsMetalAccents.flatColor(1) >>> 16) & 255) > 120);
        assertEquals(LauncherAppsMetalAccents.flatColor(0), LauncherAppsMetalAccents.flatColor(-1));
        assertEquals(LauncherAppsMetalAccents.flatColor(1), LauncherAppsMetalAccents.flatColor(2));
    }

    @Test
    public void embeddedMarkSpansNativeLightAndMutedLowerTones() {
        int upper = LauncherAppsMetalAccents.flatColor(.1);
        int middle = LauncherAppsMetalAccents.flatColor(.5);
        int lower = LauncherAppsMetalAccents.flatColor(.9);
        int upperGreen = (upper >>> 8) & 255;
        int middleGreen = (middle >>> 8) & 255;
        int lowerGreen = (lower >>> 8) & 255;
        assertTrue(upperGreen > 225 && upperGreen < 245);
        assertTrue(middleGreen > 175 && middleGreen < 205);
        assertTrue(lowerGreen > 135 && lowerGreen < 165);
        assertTrue(upperGreen - lowerGreen > 65);
    }

    @Test
    public void repeatedSubordinateDetailsShareOneAccentBudget() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 20, 40, 80, 90, 0xff8080ff);
        for (int x = 24; x <= 64; x += 20) rectangle(pixels, 100, x, 15, x + 10, 25, 0xffffffff);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, 100, 100);
        for (int x = 29; x <= 69; x += 20) assertTrue(selection.mask[20 * 100 + x] > 0);
        assertEquals(0, selection.mask[60 * 100 + 50], 0);
    }

    @Test
    public void aSmallDetailDoesNotRequireOneBodyToOwnHalfOfAMultiPartSign() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 5, 40, 15, 55, 0xffffffff);
        rectangle(pixels, 100, 25, 30, 40, 85, 0xffffffff);
        rectangle(pixels, 100, 50, 10, 65, 85, 0xffffffff);
        rectangle(pixels, 100, 75, 30, 90, 85, 0xffffffff);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, 100, 100);
        assertTrue(selection.mask[45 * 100 + 10] > 0);
        assertEquals(0, selection.mask[45 * 100 + 55], 0);
    }

    @Test
    public void aHeadTakingOneQuarterOfTheSignCanRemainRaised() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 35, 5, 65, 35, 0xffffffff);
        rectangle(pixels, 100, 20, 45, 80, 90, 0xffffffff);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, 100, 100);
        assertTrue(selection.mask[20 * 100 + 50] > 0);
        assertEquals(0, selection.mask[60 * 100 + 50], 0);
    }

    @Test
    public void equalPeerCirclesRemainBodies() {
        int[] pixels = new int[100 * 100];
        for (int y = 10; y <= 70; y += 30)
            for (int x = 10; x <= 70; x += 30)
                rectangle(pixels, 100, x, y, x + 12, y + 12, 0xffffffff);
        assertEquals(0, count(LauncherAppsMetalAccents.capture(pixels, 100, 100)));
    }

    @Test
    public void flatBrightBodyAndAuthoredColorPlaneRemainUnselected() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 10, 10, 90, 90, 0xffffffff);
        rectangle(pixels, 100, 10, 10, 50, 90, 0xff808080);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, 100, 100);
        assertEquals(0, count(selection.mask));
        assertEquals(0, count(selection.flat));
    }

    @Test
    public void tinyNoiseIsNotAnAccent() {
        int[] pixels = frame(100, 100);
        pixels[50 * 100 + 50] = 0xffffffff;
        assertEquals(0, count(LauncherAppsMetalAccents.capture(pixels, 100, 100)));
    }

    @Test
    public void repeatedEvaluationIsDeterministicAndBounded() {
        int[] pixels = frame(100, 100);
        rectangle(pixels, 100, 40, 40, 60, 60, 0xffffffff);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, 100, 100);
        LauncherAppsMetalAccents.Selection again =
                LauncherAppsMetalAccents.select(pixels, 100, 100);
        assertArrayEquals(selection.mask, again.mask, 0);
        assertArrayEquals(selection.flat, again.flat, 0);
        for (float[] role : new float[][] {selection.mask, selection.flat})
            for (float value : role) assertTrue(value >= 0 && value <= 1 && Float.isFinite(value));
        assertEquals(400, count(selection.flat));
    }

    @Test
    public void captureScalesWithSourceRatherThanPixelCoordinates() {
        int[] small = frame(100, 100);
        rectangle(small, 100, 40, 40, 60, 60, 0xffffffff);
        int[] large = new int[300 * 300];
        for (int y = 0; y < 300; y++)
            for (int x = 0; x < 300; x++) large[y * 300 + x] = small[y / 3 * 100 + x / 3];
        LauncherAppsMetalAccents.Selection a = LauncherAppsMetalAccents.select(small, 100, 100);
        LauncherAppsMetalAccents.Selection b = LauncherAppsMetalAccents.select(large, 300, 300);
        assertEquals(400, count(a.flat));
        for (int y = 0; y < 300; y++)
            for (int x = 0; x < 300; x++) {
                assertEquals(a.mask[y / 3 * 100 + x / 3], b.mask[y * 300 + x], 0);
                assertEquals(a.flat[y / 3 * 100 + x / 3], b.flat[y * 300 + x], 0);
            }
    }

    @Test
    public void uniqueSubsidiarySelectedWhileRepeatedPeersRemainBodies() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 20, 0, 80, 50, 0xff000000);
        rectangle(pixels, 100, 25, 80, 75, 90, 0xff000000);
        for (int x = 0; x < 100; x += 20) rectangle(pixels, 100, x, 60, x + 10, 70, 0xff000000);
        float[] mask = LauncherAppsMetalAccents.capture(pixels, 100, 100);
        assertEquals(.85f, mask[85 * 100 + 50], 0);
        assertEquals(0, mask[65 * 100 + 5], 0);
        assertEquals(0, mask[25 * 100 + 50], 0);
    }

    @Test
    public void embeddedTextDoesNotSuppressASeparateSpacebarOrSelectRepeatedKeys() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 10, 0, 90, 48, 0xff3366aa);
        rectangle(pixels, 100, 35, 14, 65, 20, 0xffffffff);
        rectangle(pixels, 100, 25, 85, 75, 94, 0xff3366aa);
        for (int y = 55; y <= 70; y += 15)
            for (int x = 10; x <= 82; x += 18)
                rectangle(pixels, 100, x, y, x + 10, y + 10, 0xff3366aa);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, 100, 100);
        float[] mask = selection.mask;
        assertTrue(selection.flat[16 * 100 + 50] > 0);
        assertEquals(0, mask[16 * 100 + 50], 0);
        assertEquals(.85f, mask[89 * 100 + 50], 0);
        assertEquals(0, mask[60 * 100 + 15], 0);
        assertEquals(0, mask[30 * 100 + 50], 0);
    }

    @Test
    public void thinSeparateBarUsesItsOwnSupportInsteadOfAGlobalShortSideCutoff() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 10, 10, 90, 75, 0xff3366aa);
        rectangle(pixels, 100, 30, 85, 70, 87, 0xff3366aa);
        float[] mask = LauncherAppsMetalAccents.capture(pixels, 100, 100);
        assertEquals(.85f, mask[85 * 100 + 50], 0);
        assertEquals(0, mask[50 * 100 + 50], 0);
    }

    @Test
    public void smallTaperedArcGroupSurvivesWhileNearbyNoiseDoesNot() {
        for (int scale : new int[] {1, 3}) {
            int width = 100 * scale;
            int[] pixels = new int[width * width];
            block(pixels, width, scale, 10, 30, 90, 95, 0xff00bb55);
            int[][] strokes = {{72, 3, 13}, {75, 7, 7}, {77, 11, 3}};
            for (int[] stroke : strokes) {
                for (int x = 0; x < stroke[2]; x++) {
                    int y = stroke[1] + (x == 0 || x == stroke[2] - 1 ? 1 : 0);
                    block(
                            pixels,
                            width,
                            scale,
                            stroke[0] + x,
                            y,
                            stroke[0] + x + 1,
                            y + 1,
                            0xff00bb55);
                }
            }
            block(pixels, width, scale, 2, 2, 3, 3, 0xff00bb55);
            float[] mask = LauncherAppsMetalAccents.capture(pixels, width, width);
            for (int[] stroke : strokes)
                assertTrue(
                        mask[(stroke[1] * scale) * width + (stroke[0] + stroke[2] / 2) * scale]
                                > 0);
            assertEquals(0, mask[2 * scale * width + 2 * scale], 0);
            assertEquals(0, mask[50 * scale * width + 50 * scale], 0);
        }
    }

    @Test
    public void containedDetailAndSilhouetteBranchesAreSelectedTogether() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 35, 35, 65, 65, 0xff3366aa);
        rectangle(pixels, 100, 46, 46, 54, 54, 0);
        rectangle(pixels, 100, 48, 48, 52, 52, 0xff3366aa);
        rectangle(pixels, 100, 49, 15, 51, 35, 0xff3366aa);
        rectangle(pixels, 100, 49, 65, 51, 85, 0xff3366aa);
        rectangle(pixels, 100, 15, 49, 35, 51, 0xff3366aa);
        rectangle(pixels, 100, 65, 49, 85, 51, 0xff3366aa);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, 100, 100);
        assertEquals(1, selection.flat[50 * 100 + 50], 0);
        assertEquals(0, selection.mask[50 * 100 + 50], 0);
        assertEquals(.70f, selection.mask[20 * 100 + 50], 0);
        assertEquals(0, selection.flat[20 * 100 + 50], 0);
        assertEquals(0, selection.mask[40 * 100 + 40], 0);
        assertEquals(0, selection.flat[40 * 100 + 40], 0);
    }

    @Test
    public void softEdgesKeepTheirAccentWithoutFollowingAFaintBridgeToTheBody() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 10, 10, 90, 70, 0xff3366aa);
        rectangle(pixels, 100, 30, 85, 70, 90, 0xff3366aa);
        rectangle(pixels, 100, 30, 84, 70, 85, 0x503366aa);
        rectangle(pixels, 100, 49, 70, 50, 84, 0x013366aa);
        int[] before = pixels.clone();
        float[] mask = LauncherAppsMetalAccents.capture(pixels, 100, 100);
        assertEquals(.85f, mask[84 * 100 + 50], 0);
        assertEquals(0, mask[78 * 100 + 49], 0);
        assertEquals(0, mask[70 * 100 + 49], 0);
        assertEquals(0, mask[0], 0);
        assertArrayEquals(before, pixels);
    }

    @Test
    public void faintAlphaWithoutASupportedBodyIsNotAnAccent() {
        int[] pixels = new int[32 * 32];
        Arrays.fill(pixels, 0x01000000);
        assertEquals(0, count(LauncherAppsMetalAccents.capture(pixels, 32, 32)));
    }

    @Test
    public void faintAlphaBridgesDoNotMergeASeparatePhysicalDetailIntoTheBody() {
        int[] pixels = new int[100 * 100];
        rectangle(pixels, 100, 10, 10, 90, 70, 0xff3366aa);
        rectangle(pixels, 100, 30, 85, 70, 90, 0xff3366aa);
        rectangle(pixels, 100, 49, 70, 50, 85, 0x01000000);
        float[] mask = LauncherAppsMetalAccents.capture(pixels, 100, 100);
        assertEquals(.85f, mask[87 * 100 + 50], 0);
        assertEquals(0, mask[50 * 100 + 50], 0);
    }

    @Test
    public void thinEmbeddedWhiteArtworkDoesNotUseRaisedLighting() {
        int width = 100;
        int[] pixels = new int[width * width];
        rectangle(pixels, width, 10, 10, 90, 70, 0xff3366aa);
        for (int x = 25; x <= 61; x += 12) {
            rectangle(pixels, width, x, 25, x + 2, 45, 0xffffffff);
            rectangle(pixels, width, x, 25, x + 8, 27, 0xffffffff);
        }
        float[] mask = LauncherAppsMetalAccents.capture(pixels, width, width);
        assertEquals(0, mask[30 * width + 25], 0, "embedded thin strokes are flat artwork");
    }

    @Test
    public void detachedFoldsDoNotTurnTheirParentIntoAnAccent() {
        int width = 100;
        int[] pixels = new int[width * width];
        rectangle(pixels, width, 10, 10, 65, 80, 0xff2cc78a);
        rectangle(pixels, width, 35, 10, 65, 45, 0xff5bce4a);
        rectangle(pixels, width, 35, 45, 65, 65, 0xff00c862);
        rectangle(pixels, width, 70, 70, 88, 86, 0xff6ce08a);
        rectangle(pixels, width, 88, 60, 94, 66, 0xff98e9ad);
        float[] mask = LauncherAppsMetalAccents.capture(pixels, width, width);
        assertEquals(0, mask[30 * width + 20], 0);
        assertEquals(0, mask[30 * width + 50], 0);
        assertEquals(0, mask[55 * width + 50], 0);
        assertTrue(mask[78 * width + 78] > 0);
    }

    @Test
    public void flatStrokesPreserveSourceCoverageWhileSeparateShapesStayRaised() {
        for (int scale : new int[] {1, 3}) {
            int width = 100 * scale;
            int[] pixels = new int[width * width];
            block(pixels, width, scale, 10, 10, 90, 65, 0xff3366aa);
            for (int x = 25; x <= 61; x += 12) {
                block(pixels, width, scale, x, 25, x + 2, 45, 0xffffffff);
                block(pixels, width, scale, x, 25, x + 8, 27, 0xffffffff);
            }
            block(pixels, width, scale, 24, 28, 25, 43, 0xff99b3d5);
            block(pixels, width, scale, 23, 28, 24, 43, 0xff668cc0);
            block(pixels, width, scale, 30, 85, 70, 87, 0xff3366aa);
            int[] before = pixels.clone();
            LauncherAppsMetalAccents.Selection selection =
                    LauncherAppsMetalAccents.select(pixels, width, width);
            assertEquals(1, selection.flat[30 * scale * width + 25 * scale], .005);
            assertEquals(.50, selection.flat[30 * scale * width + 24 * scale], .005);
            assertEquals(.25, selection.flat[30 * scale * width + 23 * scale], .005);
            assertEquals(0, selection.flat[30 * scale * width + 22 * scale], 0);
            assertEquals(0, selection.mask[30 * scale * width + 25 * scale], 0);
            assertEquals(.85f, selection.mask[85 * scale * width + 50 * scale], 0);
            assertEquals(0, selection.flat[85 * scale * width + 50 * scale], 0);
            assertArrayEquals(before, pixels);
            assertArrayEquals(
                    selection.flat, LauncherAppsMetalAccents.select(pixels, width, width).flat, 0);
        }
    }

    @Test
    public void broadEmbeddedDetailIsFlatWhileTheDetachedLetterRemainsRaised() {
        int width = 100;
        int[] pixels = new int[width * width];
        rectangle(pixels, width, 10, 0, 90, 58, 0xff3366aa);
        rectangle(pixels, width, 40, 20, 55, 35, 0xffffffff);
        rectangle(pixels, width, 32, 67, 37, 95, 0xff3366aa);
        rectangle(pixels, width, 32, 67, 59, 72, 0xff3366aa);
        rectangle(pixels, width, 32, 78, 59, 83, 0xff3366aa);
        rectangle(pixels, width, 54, 67, 59, 83, 0xff3366aa);
        for (int y = 83; y < 95; y++)
            rectangle(pixels, width, 39 + y - 83, y, 44 + y - 83, y + 1, 0xff3366aa);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, width, width);
        assertEquals(0, selection.mask[27 * width + 47], 0);
        assertEquals(1, selection.flat[27 * width + 47], 0);
        assertEquals(.85f, selection.mask[89 * width + 34], 0);
        assertEquals(0, selection.flat[89 * width + 34], 0);
    }

    @Test
    public void closedContourMakesEvenARoundInternalDetailFlat() {
        int width = 100;
        int[] pixels = frame(width, width);
        for (int y = 35; y < 65; y++)
            for (int x = 35; x < 65; x++)
                if (Math.hypot(x + .5 - 50, y + .5 - 50) <= 10) pixels[y * width + x] = 0xffffffff;
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, width, width);
        assertEquals(0, selection.mask[50 * width + 50], 0);
        assertEquals(1, selection.flat[50 * width + 50], 0);
    }

    @Test
    public void thickTriangleOnAnOpaquePanelKeepsAuthoredCoverageAtEachScale() {
        for (int scale : new int[] {1, 3}) {
            int width = 100 * scale;
            int[] pixels = new int[width * width];
            block(pixels, width, scale, 10, 10, 90, 80, 0xff3366aa);
            for (int y = 25; y < 65; y++) {
                int right = 35 + (int) (30 - 1.5 * Math.abs(y + .5 - 45));
                block(pixels, width, scale, 35, y, right, y + 1, 0xffffffff);
            }
            block(pixels, width, scale, 34, 35, 35, 55, 0xff99b3d5);
            block(pixels, width, scale, 33, 35, 34, 55, 0xff668cc0);
            int[] before = pixels.clone();
            LauncherAppsMetalAccents.Selection selection =
                    LauncherAppsMetalAccents.select(pixels, width, width);
            assertEquals(1, selection.flat[45 * scale * width + 43 * scale], .005);
            assertEquals(.50, selection.flat[45 * scale * width + 34 * scale], .005);
            assertEquals(.25, selection.flat[45 * scale * width + 33 * scale], .005);
            assertEquals(0, selection.flat[45 * scale * width + 32 * scale], 0);
            assertEquals(0, count(selection.mask));
            assertFalse(selection.planes);
            assertArrayEquals(before, pixels);
            assertDisjoint(selection);
        }
    }

    @Test
    public void separateDigitsInsideAClosedOutlineAreFlatIncludingTheirAlphaEdges() {
        for (int scale : new int[] {1, 3}) {
            int width = 100 * scale;
            int[] pixels = new int[width * width];
            block(pixels, width, scale, 10, 10, 90, 90, 0xff3366aa);
            block(pixels, width, scale, 20, 20, 80, 80, 0);
            block(pixels, width, scale, 31, 35, 36, 65, 0x80ffffff);
            block(pixels, width, scale, 31, 35, 46, 40, 0x80ffffff);
            block(pixels, width, scale, 31, 48, 46, 53, 0x80ffffff);
            block(pixels, width, scale, 41, 48, 46, 65, 0x80ffffff);
            block(pixels, width, scale, 31, 60, 46, 65, 0x80ffffff);
            block(pixels, width, scale, 54, 35, 69, 65, 0xffffffff);
            block(pixels, width, scale, 59, 40, 64, 60, 0);
            block(pixels, width, scale, 30, 40, 31, 60, 0x50ffffff);
            int[] before = pixels.clone();
            LauncherAppsMetalAccents.Selection selection =
                    LauncherAppsMetalAccents.select(pixels, width, width);
            assertEquals(1, selection.flat[45 * scale * width + 33 * scale], 0);
            assertEquals(1, selection.flat[45 * scale * width + 56 * scale], 0);
            assertEquals(1, selection.flat[45 * scale * width + 30 * scale], 0);
            assertEquals(0, count(selection.mask));
            assertEquals(0, selection.flat[45 * scale * width + 61 * scale], 0);
            assertEquals(0, selection.flat[15 * scale * width + 50 * scale], 0);
            assertArrayEquals(before, pixels);
            assertDisjoint(selection);
        }
    }

    @Test
    public void anOpenCrescentKeepsTheSphereRaisedDespiteItsBoundingBoxContainment() {
        for (int scale : new int[] {1, 3}) {
            int width = 100 * scale;
            int[] pixels = new int[width * width];
            block(pixels, width, scale, 10, 10, 90, 90, 0xff3366aa);
            block(pixels, width, scale, 20, 20, 80, 80, 0);
            block(pixels, width, scale, 0, 35, 35, 65, 0);
            for (int y = 40; y < 60; y++)
                for (int x = 40; x < 60; x++)
                    if (Math.hypot(x + .5 - 50, y + .5 - 50) <= 10)
                        block(pixels, width, scale, x, y, x + 1, y + 1, 0xffffffff);
            block(pixels, width, scale, 39, 48, 40, 52, 0x50ffffff);
            int[] before = pixels.clone();
            LauncherAppsMetalAccents.Selection selection =
                    LauncherAppsMetalAccents.select(pixels, width, width);
            assertEquals(1, selection.mask[50 * scale * width + 50 * scale], 0);
            assertEquals(1, selection.mask[50 * scale * width + 39 * scale], 0);
            assertEquals(0, count(selection.flat));
            assertArrayEquals(before, pixels);
            assertDisjoint(selection);
        }
    }

    @Test
    public void sphereRimShadowBelongsOnlyToTheLowerLeft() {
        int width = 68;
        float[] mask = circle(width, 17), before = mask.clone();
        float[] light = LauncherAppsMetalAccents.light(mask, width, width);
        assertTrue(light[22 * width + 45] > 180, "upper right has no negative rim shadow");
        assertEquals(107.452, light[45 * width + 22], 30, "the lower-left shadow is retained");
        assertTrue(light[22 * width + 45] > light[45 * width + 22] + 60);
        assertArrayEquals(before, mask, 0);
    }

    private static void assertDisjoint(LauncherAppsMetalAccents.Selection selection) {
        for (int i = 0; i < selection.mask.length; i++)
            assertTrue(selection.mask[i] == 0 || selection.flat[i] == 0);
    }

    private static void block(
            int[] pixels,
            int width,
            int scale,
            int left,
            int top,
            int right,
            int bottom,
            int color) {
        rectangle(pixels, width, left * scale, top * scale, right * scale, bottom * scale, color);
    }

    private static int[] frame(int width, int height) {
        int[] pixels = new int[width * height];
        rectangle(pixels, width, 10, 10, width - 10, height - 10, 0xffffffff);
        rectangle(pixels, width, 20, 20, width - 20, height - 20, 0);
        return pixels;
    }

    private static void rectangle(
            int[] pixels, int width, int left, int top, int right, int bottom, int color) {
        for (int y = top; y < bottom; y++)
            Arrays.fill(pixels, y * width + left, y * width + right, color);
    }

    private static int count(float[] values) {
        int result = 0;
        for (float value : values) if (value != 0) result++;
        return result;
    }
}
