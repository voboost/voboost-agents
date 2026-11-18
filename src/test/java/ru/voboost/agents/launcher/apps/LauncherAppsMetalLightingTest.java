package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

final class LauncherAppsMetalLightingTest {
    @Test
    void softUpperReflectionHasOneSmoothOffCenterCrestInsteadOfAUniformBar() {
        int width = 160;
        int[] pixels = new int[width * width];
        java.util.Arrays.fill(pixels, 0xffffffff);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, width, width, 2);
        assertTrue(field.broad[12 * width + 48] > 1.3 * field.broad[12 * width + 128]);
        for (int x = 20; x < 140; x++)
            assertTrue(
                    Math.abs(field.broad[12 * width + x] - field.broad[12 * width + x - 1]) < .04);
    }

    @Test
    void horizontalUpperShelfHasOneProfileAcrossItsWholeLength() {
        int[] pixels = new int[96 * 96];
        rectangle(pixels, 96, 8, 8, 88, 88, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, 96, 96, 2);
        double minimum = 1, maximum = 0;
        for (int x = 16; x < 80; x++) {
            minimum = Math.min(minimum, field.rim[8 * 96 + x]);
            maximum = Math.max(maximum, field.rim[8 * 96 + x]);
        }
        assertTrue(minimum > .2, "the whole upper shelf receives a glint");
        assertTrue(maximum / minimum < 1.10, "a horizontal shelf has no separated x hotspots");
    }

    @Test
    void exposedShelfDoesNotRestartASecondFiniteLightSource() {
        int[] pixels = new int[128 * 128];
        rectangle(pixels, 128, 70, 4, 116, 124, 255);
        rectangle(pixels, 128, 10, 56, 76, 64, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, 128, 128, 2);
        double minimum = 1, maximum = 0;
        for (int x = 18; x < 60; x++) {
            minimum = Math.min(minimum, field.rim[56 * 128 + x]);
            maximum = Math.max(maximum, field.rim[56 * 128 + x]);
            assertEquals(0, field.rim[63 * 128 + x], 1e-6, "the lower contour stays dark");
        }
        assertTrue(minimum > .2);
        assertTrue(maximum / minimum < 1.15, "one connected shelf has one continuous profile");
    }

    @Test
    void bodyCoordinatesBelongToTheWholeFigureAndSmallPartsKeepTheirLocalLight() {
        int[] pixels = new int[64 * 64];
        rectangle(pixels, 64, 10, 4, 30, 20, 255);
        rectangle(pixels, 64, 10, 40, 30, 56, 255);
        int[] before = pixels.clone();
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, 64, 64, 2);
        assertTrue(field.vertical(20, 44) > field.vertical(20, 8) + .5);
        assertTrue(field.rim[40 * 64 + 12] > .70 * field.rim[4 * 64 + 12]);
        assertTrue(
                field.rim[40 * 64 + 27] > .70 * field.rim[4 * 64 + 27],
                "a small independent exterior keeps its own local relief");
        assertArrayEquals(before, pixels);
    }

    @Test
    void leftFacetFadesContinuouslyPastCenterAndRightFacetStaysWeak() {
        int[] pixels = new int[64 * 64];
        rectangle(pixels, 64, 8, 8, 56, 56, 255);
        int[] before = pixels.clone();
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, 64, 64, 2);
        assertTrue(field.rim[8 * 64 + 32] > field.rim[18 * 64 + 8]);
        for (int y = 18; y < 46; y++) {
            assertTrue(
                    field.rim[y * 64 + 8] > .0001, "left facet fades into the body below center");
            assertTrue(field.rim[y * 64 + 8] > field.rim[(y + 1) * 64 + 8]);
            assertTrue(field.rim[y * 64 + 55] > 0, "right reflection exists separately");
            assertTrue(field.rim[y * 64 + 55] < .10 * field.rim[y * 64 + 8]);
            assertTrue(field.shadow[y * 64 + 55] >= 0 && field.shadow[y * 64 + 55] <= 1);
        }
        assertArrayEquals(before, pixels);
    }

    @Test
    void oppositeSlopingRayFlanksUseLocalNormalsNotHalfImageMasks() {
        int size = 96;
        int[] pixels = new int[size * size];
        for (int y = 10; y < 85; y++)
            for (int x = 0; x < size; x++)
                if (Math.abs(x + .5 - 48) < (y - 8) * .5) pixels[y * size + x] = 0xffffffff;
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        double left = max(field.rim, size, 31, 34, 38, 40);
        double right = max(field.rim, size, 58, 34, 65, 40);
        assertTrue(left > .10, "left sloping flank catches light");
        assertTrue(right < .12 * left, "upward part of a right normal cannot borrow top light");
        int[] shifted = new int[size * size];
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size - 4; x++) shifted[y * size + x + 4] = pixels[y * size + x];
        LauncherAppsMetalLighting.Field other =
                LauncherAppsMetalLighting.capture(shifted, size, size, 2);
        assertEquals(left, max(other.rim, size, 35, 34, 42, 40), 1e-6);
    }

    @Test
    void closedCutoutReceivesDarkBevelWithoutAnotherBrightRim() {
        int[] pixels = new int[64 * 64];
        rectangle(pixels, 64, 8, 8, 56, 56, 255);
        rectangle(pixels, 64, 24, 24, 40, 40, 0);
        // The rectangle helper writes RGB for alpha zero, which capture must ignore.
        int[] before = pixels.clone();
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, 64, 64, 2);
        assertEquals(0, field.rim[32 * 64 + 23], 1e-6);
        assertTrue(field.shadow[32 * 64 + 23] > .1);
        assertTrue(field.shadow[23 * 64 + 32] > .1);
        assertArrayEquals(before, pixels);
    }

    @Test
    void closedHoleAndOpenCavityDoNotBecomeAnotherRim() {
        for (boolean open : new boolean[] {false, true}) {
            int[] pixels = new int[64 * 64];
            for (int y = 0; y < 64; y++)
                for (int x = 0; x < 64; x++) {
                    double radius = Math.hypot(x + .5 - 32, y + .5 - 32);
                    if (radius > 15
                            && radius < 27
                            && (!open || x >= 20 || Math.abs(y + .5 - 32) > 10))
                        pixels[y * 64 + x] = 0xffffffff;
                }
            LauncherAppsMetalLighting.Field field =
                    LauncherAppsMetalLighting.capture(pixels, 64, 64, 2);
            assertTrue(field.rim[5 * 64 + 31] > .1, "the exterior remains illuminated");
            assertTrue(
                    field.rim[47 * 64 + 32] < .005,
                    "open cavity floor has no bright glint; tiny grazing reflection is bounded");
            assertEquals(0, field.rim[32 * 64 + 47], 1e-6, "inner side stays dark");
        }
    }

    @Test
    void narrowBandFallsOffBeforeItCanBecomeASurfaceSmear() {
        int[] pixels = new int[96 * 96];
        rectangle(pixels, 96, 8, 8, 88, 88, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, 96, 96, 2);
        double peak = field.rim[8 * 96 + 40];
        assertTrue(peak > .2);
        assertTrue(
                field.rim[11 * 96 + 40] < .05 * peak,
                "the single distance band fades within three native pixels");
        assertTrue(field.rim[12 * 96 + 40] < .001 * peak);
    }

    @Test
    void leftReflectionFadesDownTheContourWithoutAWhiteVerticalPlateau() {
        int size = 128;
        int[] pixels = new int[size * size];
        rectangle(pixels, size, 12, 12, 116, 116, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        double upper = field.rim[28 * size + 13];
        double middle = field.rim[64 * size + 13];
        double lower = field.rim[96 * size + 13];
        assertTrue(upper > .25 && upper < .40, "the upper left white peak stays restrained");
        assertTrue(middle < .60 * upper, "the contour cannot hold a white vertical plateau");
        assertTrue(lower < .20 * upper, "the lower left white light blends into the body");
        assertTrue(field.edge[110 * size + 13] > .12, "the reflected metal reaches the lower side");
        double previous = field.rim[16 * size + 13];
        for (int y = 17; y < 112; y++) {
            double current = field.rim[y * size + 13];
            assertTrue(current <= previous, "the vertical reflection cannot restart");
            assertTrue(previous - current < .025, "the longitudinal fade stays continuous");
            previous = current;
        }
    }

    @Test
    void reflectedLeftFacetReachesTheBottomWithoutAWhiteRestartOrWiderBand() {
        int size = 128;
        int[] pixels = new int[size * size];
        rectangle(pixels, size, 12, 12, 116, 116, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        double previous = field.edge[24 * size + 13];
        for (int y = 25; y < 112; y++) {
            double current = field.edge[y * size + 13];
            assertTrue(current > .12, "the blue-gray facet has no missing lower section");
            assertTrue(current <= previous, "the reflected facet cannot restart near the bottom");
            assertTrue(previous - current < .006, "the reflected facet has no longitudinal seam");
            assertTrue(
                    field.edge[y * size + 16] < .001, "reflection keeps the existing narrow band");
            assertEquals(0, field.edge[y * size + 114], 1e-6, "no extra right reflection");
            previous = current;
        }
        assertTrue(field.rim[110 * size + 13] < .01, "lower metal reflection is not white");
    }

    @Test
    void lowerRightRayCannotRestartWhiteAtItsLocallyUpwardNormal() {
        int size = 128;
        int[] pixels = new int[size * size];
        for (int y = 8; y < 120; y++)
            for (int x = 8; x < 120; x++) {
                double dx = x + .5 - 64, dy = y + .5 - 64;
                double angle = Math.atan2(dy, dx);
                double radius = 30 + 22 * Math.pow((1 + Math.cos(8 * angle)) / 2, 2);
                if (Math.hypot(dx, dy) < radius) pixels[y * size + x] = 0xffffffff;
            }
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        assertTrue(
                max(field.rim, size, 87, 87, 107, 107) < .025,
                "the lower-right ray belongs to the shared shadow, regardless of its local"
                        + " normals");
        assertTrue(max(field.rim, size, 20, 20, 48, 48) > .20);
    }

    @Test
    void independentSmallLowerRightPeersKeepTheSameRoundedRelief() {
        int size = 128;
        int[] pixels = new int[size * size];
        rectangle(pixels, size, 12, 12, 28, 28, 255);
        rectangle(pixels, size, 100, 100, 116, 116, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        assertTrue(
                field.rim[100 * size + 108] > .80 * field.rim[12 * size + 20],
                "small peer components retain the same local upper reflection");
        assertEquals(
                field.broad[12 * size + 20],
                field.broad[100 * size + 108],
                1e-6,
                "global lower-right position cannot flatten an independent small shoulder");
    }

    @Test
    void opacityDoesNotChangeTheGeometricGlint() {
        int[] first = new int[64 * 64], second = new int[64 * 64];
        rectangle(first, 64, 8, 8, 56, 56, 255);
        rectangle(second, 64, 8, 8, 56, 56, 51);
        LauncherAppsMetalLighting.Field a = LauncherAppsMetalLighting.capture(first, 64, 64, 2);
        LauncherAppsMetalLighting.Field b = LauncherAppsMetalLighting.capture(second, 64, 64, 2);
        assertArrayEquals(a.rim, b.rim);
    }

    @Test
    void doublingWorkingScalePreservesTheNativeBandWidth() {
        int[] first = new int[64 * 64], second = new int[128 * 128];
        rectangle(first, 64, 8, 8, 56, 56, 255);
        rectangle(second, 128, 16, 16, 112, 112, 255);
        LauncherAppsMetalLighting.Field a = LauncherAppsMetalLighting.capture(first, 64, 64, 2);
        LauncherAppsMetalLighting.Field b = LauncherAppsMetalLighting.capture(second, 128, 128, 4);
        for (int y = 8; y < 14; y++) {
            double reduced = (b.rim[2 * y * 128 + 64] + b.rim[(2 * y + 1) * 128 + 64]) / 2;
            assertEquals(a.rim[y * 64 + 32], reduced, .08);
        }
    }

    @Test
    void fractionalCoverageMovesTheContourWithoutChangingAlpha() {
        int[] first = circle(64, 32), second = circle(64, 32.25);
        int[] before = second.clone();
        LauncherAppsMetalLighting.Field a = LauncherAppsMetalLighting.capture(first, 64, 64, 2);
        LauncherAppsMetalLighting.Field b = LauncherAppsMetalLighting.capture(second, 64, 64, 2);
        assertArrayEquals(before, second);
        assertTrue(max(a.rim, 64, 30, 4, 34, 10) > .2);
        assertTrue(max(b.rim, 64, 30, 4, 34, 10) > .2);
        assertTrue(Math.abs(max(a.rim, 64, 30, 4, 34, 10) - max(b.rim, 64, 30, 4, 34, 10)) < .25);
    }

    @Test
    void enclosingAnotherPartDoesNotEraseItsOwnExterior() {
        int[] pixels = new int[64 * 64];
        for (int y = 0; y < 64; y++)
            for (int x = 0; x < 64; x++) {
                double radius = Math.hypot(x + .5 - 32, y + .5 - 32);
                if ((radius < 27 && radius > 15) || radius < 4) pixels[y * 64 + x] = 0xffffffff;
            }
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, 64, 64, 2);
        assertTrue(max(field.rim, 64, 30, 27, 34, 31) > .1);
        assertEquals(0, field.rim[47 * 64 + 32], 1e-6);
    }

    @Test
    void narrowSlopingBodyDoesNotTurnItsWholeLeftStemIntoBroadReflection() {
        int size = 96;
        int[] pixels = new int[size * size];
        for (int y = 10; y < 86; y++)
            for (int x = 0; x < size; x++) {
                double halfWidth = (y - 8) * .40;
                boolean outer = Math.abs(x + .5 - 48) < halfWidth;
                boolean cut =
                        y > 29 && Math.abs(x + .5 - 48) < halfWidth - 8 && !(y >= 50 && y < 58);
                if (outer && !cut) pixels[y * size + x] = 0xffffffff;
            }
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        double sum = 0, peak = 0;
        int covered = 0;
        for (int y = 15; y < 50; y++)
            for (int x = 0; x < 48; x++)
                if ((pixels[y * size + x] >>> 24) != 0) {
                    sum += field.broad[y * size + x];
                    peak = Math.max(peak, field.broad[y * size + x]);
                    covered++;
                }
        assertTrue(
                sum / covered < .35,
                "diffuse stem average="
                        + sum / covered
                        + " peak="
                        + peak
                        + " body="
                        + field.broad[35 * size + 40]);
        assertTrue(
                peak > .17 && peak < .60,
                "an upper shoulder remains without a broad white face: " + peak);
        assertTrue(field.broad[35 * size + 40] < .40, "body behind the bevel retains its material");
        assertTrue(max(field.rim, size, 34, 34, 40, 40) > .1, "left bevel stays visible");
    }

    @Test
    void upperOverhangDoesNotOccludeAnIndependentDepthUnknownShelf() {
        int size = 128;
        int[] pixels = new int[size * size];
        rectangle(pixels, size, 70, 4, 116, 124, 255);
        rectangle(pixels, size, 10, 56, 76, 64, 255);
        rectangle(pixels, size, 30, 24, 76, 28, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        double minimum = 1, maximum = 0;
        for (int x = 18; x < 60; x++) {
            minimum = Math.min(minimum, field.rim[56 * size + x]);
            maximum = Math.max(maximum, field.rim[56 * size + x]);
        }
        assertTrue(minimum > .2, "an alpha overhang has no known depth to erase the lower shelf");
        assertTrue(maximum / minimum < 1.15, "the whole horizontal shelf has one continuous glint");
    }

    @Test
    void roundedUpperContourFadesThroughTheWholeRightCorner() {
        int size = 256;
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(disc(size, 96), size, size, 4);
        double previous = contour(field.rim, size, 96, 90);
        double largestStep = 0;
        for (int angle = 91; angle <= 170; angle++) {
            double current = contour(field.rim, size, 96, angle);
            largestStep = Math.max(largestStep, Math.abs(current - previous));
            previous = current;
        }
        assertTrue(
                contour(field.rim, size, 96, 120) > .10,
                "the rounded upper-right contour retains a translucent white gradient");
        assertTrue(
                largestStep < .055,
                "a one-degree contour step cannot hide an abrupt angular cutoff: " + largestStep);
    }

    @Test
    void leftWhiteMaskHasHeadroomAndFadesWithoutRestartingAtCenter() {
        int size = 128;
        int[] pixels = new int[size * size];
        rectangle(pixels, size, 12, 12, 116, 116, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        assertTrue(
                field.rim[28 * size + 13] > .25 && field.rim[28 * size + 13] < .40,
                "the upper left white peak has less headroom than the top reflection");
        double previous = field.rim[28 * size + 13];
        for (int y = 29; y < 110; y++) {
            double current = field.rim[y * size + 13];
            assertTrue(
                    current <= previous && previous - current < .025,
                    "the whole left contour fades continuously at row " + y);
            previous = current;
        }
    }

    @Test
    void broadGlowFollowsTheUpperContourWithoutAnIsolatedBlob() {
        int size = 256;
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(disc(size, 96), size, size, 4);
        double previous = contour(field.broad, size, 96, 55);
        double largestStep = 0;
        for (int angle = 56; angle <= 150; angle++) {
            double current = contour(field.broad, size, 96, angle);
            largestStep = Math.max(largestStep, Math.abs(current - previous));
            previous = current;
        }
        assertTrue(
                contour(field.broad, size, 96, 115) > .035,
                "the upper glow crosses into the right corner instead of stopping at a hotspot");
        assertTrue(
                largestStep < .04,
                "broad glow follows the complete curved contour: " + largestStep);
        assertTrue(
                field.broad[100 * size + 128] < .025,
                "the upper glow fades into material instead of filling the body");
    }

    @Test
    void diffuseUpperReflectionReachesTheOemInteriorWithoutANormalCutoff() {
        int size = 128;
        int[] pixels = new int[size * size];
        rectangle(pixels, size, 8, 8, 120, 120, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        double previous = field.broad[8 * size + 50], largestStep = 0;
        for (int y = 9; y < 52; y++) {
            double current = field.broad[y * size + 50];
            largestStep = Math.max(largestStep, Math.abs(current - previous));
            assertTrue(current <= previous, "the upper reflection cannot restart at row " + y);
            previous = current;
        }
        assertTrue(field.broad[23 * size + 50] > .18, "OEM light reaches fifteen native pixels");
        assertTrue(field.broad[30 * size + 50] > .04, "OEM light reaches twenty-two native pixels");
        assertTrue(
                largestStep < .06,
                "a finite normal kernel cannot cut off the glow: " + largestStep);
        assertEquals(0, field.broad[51 * size + 50], 1e-6, "the diffuse tail eventually vanishes");
    }

    @Test
    void bothDiffuseSidesFadeDownAndNeverTurnTheBottomWhite() {
        int size = 128;
        int[] pixels = new int[size * size];
        rectangle(pixels, size, 8, 8, 120, 120, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        for (int x : new int[] {12, 115}) {
            assertTrue(field.broad[36 * size + x] > .02, "both sides carry a soft reflection");
            double previous = field.broad[30 * size + x];
            for (int y = 31; y < 116; y++) {
                double current = field.broad[y * size + x];
                assertTrue(current <= previous, "neither side reflection can restart");
                assertTrue(previous - current < .025, "side reflection blends gradually");
                previous = current;
            }
            assertTrue(field.broad[110 * size + x] < .001, "the bottom retains its shadow");
        }
    }

    @Test
    void coverageUsesActualAlphaBeforeHoleFilling() {
        int[] pixels = new int[64 * 64];
        rectangle(pixels, 64, 8, 8, 56, 56, 128);
        rectangle(pixels, 64, 8, 8, 9, 56, 64);
        rectangle(pixels, 64, 24, 24, 40, 40, 0);
        int[] before = pixels.clone();
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, 64, 64, 2);
        assertEquals(.5, field.coverage[32 * 64 + 8], 1e-6);
        assertEquals(1, field.coverage[32 * 64 + 9], 1e-6);
        assertEquals(
                0,
                field.coverage[32 * 64 + 32],
                1e-6,
                "lighting hole fill is not artwork coverage");
        assertEquals(0, field.coverage[32 * 64 + 7], 1e-6);
        assertArrayEquals(before, pixels);
    }

    @Test
    void slopedWhiteMaskDoesNotTurnNativeReductionPhasesIntoTeeth() {
        for (double phase : new double[] {0, .25, .5, .75}) {
            int size = 300;
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++)
                for (int x = 20; x < 280; x++) {
                    double covered =
                            Math.max(0, Math.min(1, y + .5 - (45 + .13 * (x - 20) + phase)));
                    if (y < 270 && covered > 0)
                        pixels[y * size + x] = ((int) Math.round(covered * 255) << 24) | 0xffffff;
                }
            LauncherAppsMetalLighting.Field field =
                    LauncherAppsMetalLighting.capture(pixels, size, size, 4);
            double[] profile = new double[120];
            for (int i = 0; i < profile.length; i++) {
                int x = i + 15, top = (int) Math.floor((45 + .13 * (2 * x - 20) + phase) / 2);
                for (int y = top - 1; y <= top + 3; y++) {
                    double sum = 0;
                    for (int dy = 0; dy < 2; dy++)
                        for (int dx = 0; dx < 2; dx++) {
                            int q = (2 * y + dy) * size + 2 * x + dx;
                            sum += field.rim[q] * (pixels[q] >>> 24) / 255.;
                        }
                    profile[i] = Math.max(profile[i], sum / 4);
                }
            }
            double largest = 0;
            for (int i = 1; i < profile.length - 1; i++)
                largest =
                        Math.max(
                                largest,
                                Math.abs(profile[i] - (profile[i - 1] + profile[i + 1]) / 2));
            assertTrue(largest < .04, "all-column native phase modulation: " + largest);
        }
    }

    @Test
    void diagonalPlaneOwnsTheWholeBodyAndKeepsLowerLeftDarker() {
        int size = 128;
        int[] pixels = new int[size * size];
        rectangle(pixels, size, 8, 8, 120, 120, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        assertTrue(field.body(12, 12) > field.body(114, 12));
        assertTrue(field.body(12, 114) < field.body(114, 114));
        assertTrue(field.shadow[114 * size + 12] > field.shadow[114 * size + 114]);
        for (int x : new int[] {12, 64, 114}) {
            double previous = field.body(x, 8);
            for (int y = 9; y < 120; y++) {
                double current = field.body(x, y);
                assertTrue(current < previous, "the plane has no lower plateau or restarted light");
                assertTrue(previous - current < .008, "continuous plane has no local dark patch");
                previous = current;
            }
        }
    }

    @Test
    void alphaCutsCannotAddIndependentDarkHalosToThePlane() {
        int size = 96;
        int[] solid = new int[size * size];
        rectangle(solid, size, 8, 8, 88, 88, 255);
        int[] cut = solid.clone();
        rectangle(cut, size, 35, 35, 61, 61, 0);
        LauncherAppsMetalLighting.Field a = LauncherAppsMetalLighting.capture(solid, size, size, 2);
        LauncherAppsMetalLighting.Field b = LauncherAppsMetalLighting.capture(cut, size, size, 2);
        for (int y = 8; y < 88; y++)
            for (int x = 8; x < 88; x++) {
                int i = y * size + x;
                if ((cut[i] >>> 24) == 0) continue;
                assertEquals(a.body(x, y), b.body(x, y), 0);
                assertTrue(
                        Math.abs(a.shadow[i] - b.shadow[i]) <= .08,
                        "an authored cut cannot become another full-strength shadow spot");
            }
    }

    @Test
    void shadowChromaTracksTheSamePlaneWithoutChangingItsLuminance() {
        int size = 128;
        int[] pixels = new int[size * size];
        rectangle(pixels, size, 8, 8, 120, 120, 255);
        LauncherAppsMetalLighting.Field field =
                LauncherAppsMetalLighting.capture(pixels, size, size, 2);
        double previous = field.shadow[20 * size + 64];
        for (int y = 21; y < 108; y++) {
            double current = field.shadow[y * size + 64];
            assertTrue(current >= previous);
            assertTrue(current - previous < .025, "shadow chroma must blend gradually with body");
            previous = current;
        }
    }

    private static int[] disc(int size, double radius) {
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                double coverage =
                        Math.max(
                                0,
                                Math.min(
                                        1,
                                        radius
                                                + .5
                                                - Math.hypot(
                                                        x + .5 - size / 2., y + .5 - size / 2.)));
                int alpha = (int) Math.round(255 * coverage);
                pixels[y * size + x] = alpha == 0 ? 0 : (alpha << 24) | 0xffffff;
            }
        return pixels;
    }

    private static double contour(float[] field, int size, double radius, int angle) {
        double a = Math.toRadians(angle);
        double maximum = 0;
        for (double inset = 0; inset <= 8; inset += .25) {
            double x = size / 2. - .5 - (radius - inset) * Math.cos(a);
            double y = size / 2. - .5 - (radius - inset) * Math.sin(a);
            int left = (int) x, top = (int) y;
            double u = x - left, v = y - top;
            double upper = field[top * size + left] * (1 - u) + field[top * size + left + 1] * u;
            double lower =
                    field[(top + 1) * size + left] * (1 - u)
                            + field[(top + 1) * size + left + 1] * u;
            maximum = Math.max(maximum, upper * (1 - v) + lower * v);
        }
        return maximum;
    }

    private static double max(float[] pixels, int width, int left, int top, int right, int bottom) {
        double result = 0;
        for (int y = top; y < bottom; y++)
            for (int x = left; x < right; x++) result = Math.max(result, pixels[y * width + x]);
        return result;
    }

    private static int[] circle(int size, double centerY) {
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                double coverage =
                        Math.max(0, Math.min(1, 26.5 - Math.hypot(x + .5 - 32, y + .5 - centerY)));
                int alpha = (int) Math.round(255 * coverage);
                pixels[y * size + x] = alpha == 0 ? 0 : (alpha << 24) | 0xffffff;
            }
        return pixels;
    }

    private static void rectangle(
            int[] pixels, int width, int left, int top, int right, int bottom, int alpha) {
        for (int y = top; y < bottom; y++)
            for (int x = left; x < right; x++) pixels[y * width + x] = (alpha << 24) | 0xffffff;
    }
}
