package ru.voboost.agents.launcher.apps;

import java.util.Arrays;

/** Standalone prototype checks; no Android, screenshot matching, OEM or device mutation. */
public final class LauncherAppsIconMatteTest {
    private int checks;

    @org.junit.jupiter.api.Test
    void nearBlackCompressionUndershootDoesNotTurnIntoOpaqueEdgeDirt() {
        int[] pixels = icon(0xff09090c, 0xffffffff);
        pixels[7 * 20 + 5] = 0xff000003;
        pixels[7 * 20 + 6] = 0xff858587;
        int[] result = LauncherAppsIconMatte.silhouette(pixels, 20, 20);
        require(result != null && result[7 * 20 + 5] == 0, "bounded dark undershoot removed");
        require(
                (result[7 * 20 + 6] >>> 24) > 100 && (result[7 * 20 + 6] >>> 24) < 160,
                "original diagonal antialias retained");
        require(result[9 * 20 + 9] == 0xffffffff, "symbol unchanged");
        int[] uniform = new int[40 * 40];
        Arrays.fill(uniform, 0xff09090c);
        for (int y = 10; y < 30; y++)
            for (int x = 10; x < 30; x++) uniform[y * 40 + x] = 0xffffffff;
        uniform[20 * 40 + 9] = 0xff000003;
        uniform[20 * 40 + 10] = 0xff858587;
        uniform[20 * 40 + 20] = 0xff000003;
        result = LauncherAppsIconMatte.uniformField(uniform, 40, 40);
        require(
                result != null && result[20 * 40 + 9] == 0,
                "uniform fallback also removes connected compression undershoot");
        require(result[20 * 40 + 20] == 0, "indistinguishable near-black hole remains a field");
        require(
                (result[20 * 40 + 10] >>> 24) > 100 && (result[20 * 40 + 10] >>> 24) < 160,
                "uniform fallback preserves authored antialias");
    }

    @org.junit.jupiter.api.Test
    void smoothDarkGradientMayBeDarkerInsideThanAlongItsPerimeter() {
        int width = 80;
        int[] pixels = new int[width * width];
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++) {
                double edge = Math.max(Math.abs(x - 39.5), Math.abs(y - 39.5)) / 39.5;
                int shade = (int) Math.round(30 * edge * edge);
                pixels[y * width + x] = 0xff000000 | shade << 16 | (shade + 3) << 8 | (60 + shade);
            }
        for (int y = 25; y < 55; y++)
            for (int x = 25; x < 55; x++) pixels[y * width + x] = 0xffffffff;
        pixels[40 * width + 40] = 0xff00033c;
        int[] result = LauncherAppsIconMatte.chromaticField(pixels, width, width);
        require(result != null, "nonlinear dark gradient accepted");
        require(result[0] == 0 && result[40 * width + 40] == 0, "outer and inner field removed");
        require(result[30 * width + 30] == 0xffffffff, "white artwork retained");
        pixels[30 * width + 30] = 0xffff0030;
        require(
                LauncherAppsIconMatte.chromaticField(pixels, width, width) == null,
                "unexplained artwork still rejects cutout");
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++)
                if (x == 0 || y == 0 || x == width - 1 || y == width - 1)
                    pixels[y * width + x] = ((x + y) % 2 == 0) ? 0xff101030 : 0xff303050;
        require(
                LauncherAppsIconMatte.chromaticField(pixels, width, width) == null,
                "textured perimeter still rejects cutout");
    }

    @org.junit.jupiter.api.Test
    void boundedDarkGradientSeparatesWhiteArtworkAndRejectsUnexplainedColors() {
        int width = 40;
        int[] pixels = new int[width * width];
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++) {
                int shade = (int) (55 * Math.exp(-y / 7.));
                pixels[y * width + x] = 0xff000000 | shade << 16 | shade << 8 | (70 + shade);
            }
        for (int y = 10; y < 30; y++)
            for (int x = 10; x < 30; x++) pixels[y * width + x] = 0xffffffff;
        pixels[10 * width + 9] = 0xff9292b5;
        int[] result = LauncherAppsIconMatte.chromaticField(pixels, width, width);
        require(result != null && result[0] == 0, "dark nonlinear gradient removed");
        require(result[20 * width + 20] == 0xffffffff, "white symbol preserved");
        require(
                (result[10 * width + 9] >>> 24) > 0 && (result[10 * width + 9] >>> 24) < 255,
                "antialias preserved");
        pixels[20 * width + 20] = 0xffff0020;
        require(
                LauncherAppsIconMatte.chromaticField(pixels, width, width) == null,
                "unexplained saturated artwork rejected");
    }

    @org.junit.jupiter.api.Test
    void multipleColoredFieldsLeaveOnlyTheWhiteMark() {
        int width = 40;
        int[] pixels = new int[width * width];
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++)
                pixels[y * width + x] = x < width / 2 ? 0xff0088ff : 0xffff3040;
        for (int y = 10; y < 30; y++)
            for (int x = 10; x < 30; x++) pixels[y * width + x] = 0xffffffff;
        int[] result = LauncherAppsIconMatte.multicolorField(pixels, width, width);
        require(result != null, "multiple boundary fields accepted");
        require(result[0] == 0 && result[39] == 0, "both colored fields removed");
        require(result[20 * width + 20] == 0xffffffff, "white mark retained");
        pixels[0] = 0;
        pixels[width / 2] = 0xff805c9f;
        pixels[width + width / 2] = 0xffbfaecf;
        result = LauncherAppsIconMatte.multicolorField(pixels, width, width);
        require(result != null && result[0] == 0, "transparent corner accepted");
        require(result[width / 2] == 0, "antialiased background seam removed");
        require(
                (result[width + width / 2] >>> 24) > 0 && (result[width + width / 2] >>> 24) < 255,
                "white antialias at colored seam retained");
        pixels[20 * width + 20] = 0xff20ff20;
        require(
                LauncherAppsIconMatte.multicolorField(pixels, width, width) == null,
                "unexplained color rejects cutout");
    }

    @org.junit.jupiter.api.Test
    void splitUniformFieldRetainsCrossingMarkAndInternalDetail() {
        int width = 40;
        int[] pixels = new int[width * width];
        Arrays.fill(pixels, 0xff0088ff);
        for (int y = 0; y < width; y++)
            for (int x = 12; x < 28; x++) pixels[y * width + x] = 0xffff3040;
        pixels[20 * width + 20] = 0xffffffff;
        int[] result = LauncherAppsIconMatte.splitField(pixels, width, width);
        require(result != null, "split field accepted");
        require(
                result[20 * width] == 0 && result[20 * width + 39] == 0,
                "both background components removed");
        require(result[20 * width + 20] == 0xffffffff, "internal detail retained");
        require(result[10 * width + 20] == 0xffff3040, "crossing mark retained");
    }

    @org.junit.jupiter.api.Test
    void veryDarkFieldPreservesEnclosedDetailsAndRejectsColoredArtwork() {
        int width = 40;
        int[] pixels = new int[width * width];
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++) pixels[y * width + x] = 0xff000008 | (y / 2);
        for (int y = 10; y < 30; y++)
            for (int x = 10; x < 30; x++) pixels[y * width + x] = 0xffa050ff;
        pixels[20 * width + 20] = 0xff000010;
        int[] result = LauncherAppsIconMatte.darkField(pixels, width, width);
        require(result != null && result[0] == 0, "smooth dark field removed");
        require(
                result[20 * width + 20] == pixels[20 * width + 20],
                "enclosed dark detail retained");
        Arrays.fill(pixels, 0xff8010a0);
        require(
                LauncherAppsIconMatte.darkField(pixels, width, width) == null,
                "colored artwork rejected");
    }

    @org.junit.jupiter.api.Test
    void conservativeMattePreservesAntialiasAndRejectsAmbiguousArtwork() {
        int[] white = icon(0xffffffff, 0xff000000);
        int[] snapshot = white.clone();
        int[] mask = LauncherAppsIconMatte.silhouette(white, 20, 20);
        require(mask != null && mask[0] == 0 && mask[9 * 20 + 9] == 0xffffffff, "white field");
        require(Arrays.equals(snapshot, white), "source immutable");
        int[] black = LauncherAppsIconMatte.silhouette(icon(0xff000000, 0xffffffff), 20, 20);
        require(Arrays.equals(mask, black), "inverse source has same coverage");
        int[] aa = white.clone();
        aa[7 * 20 + 6] = 0xffbfbfbf;
        int[] smoothed = LauncherAppsIconMatte.silhouette(aa, 20, 20);
        require(
                smoothed != null && Math.abs((smoothed[7 * 20 + 6] >>> 24) - 64) <= 1,
                "AA mixture");
        int[] holes = white.clone();
        holes[9 * 20 + 9] = 0xffffffff;
        require(LauncherAppsIconMatte.silhouette(holes, 20, 20)[9 * 20 + 9] == 0, "enclosed hole");
        int[] transparent = white.clone();
        transparent[0] = 0;
        require(
                LauncherAppsIconMatte.silhouette(transparent, 20, 20) == null,
                "existing alpha preserved");
        int[] colors = white.clone();
        colors[9 * 20 + 9] = 0xffff0000;
        require(LauncherAppsIconMatte.silhouette(colors, 20, 20) == null, "multicolor ambiguous");
        int[] border = white.clone();
        border[5] = 0xff000000;
        require(LauncherAppsIconMatte.silhouette(border, 20, 20) == null, "edge artwork preserved");
        int[] blank = new int[400];
        Arrays.fill(blank, 0xffffffff);
        require(LauncherAppsIconMatte.silhouette(blank, 20, 20) == null, "empty artwork preserved");
        int[] gradient = blank.clone();
        for (int y = 2; y < 18; y++)
            for (int x = 2; x < 18; x++) {
                int c = (x - 2) * 17;
                gradient[y * 20 + x] = 0xff000000 | c << 16 | c << 8 | c;
            }
        require(LauncherAppsIconMatte.silhouette(gradient, 20, 20) == null, "gradient rejected");
        int[] contrast = icon(0xffffffff, 0xffdddddd);
        require(
                LauncherAppsIconMatte.silhouette(contrast, 20, 20) == null,
                "low contrast preserved");
        int[] colored = icon(0xff336699, 0xffcc3300);
        require(LauncherAppsIconMatte.silhouette(colored, 20, 20) != null, "two arbitrary colors");
        require(LauncherAppsIconMatte.silhouette(new int[3], 20, 20) == null, "bad dimensions");
        org.junit.jupiter.api.Assertions.assertEquals(13, checks);
    }

    @org.junit.jupiter.api.Test
    void uniformRoundedFieldPreservesMulticolourSymbolHolesAndAntialias() {
        int width = 64;
        int[] input = new int[width * width];
        Arrays.fill(input, 0xffffffff);
        input[0] = input[width - 1] = input[input.length - 1] = 0;
        for (int y = 16; y < 48; y++)
            for (int x = 16; x < 48; x++) input[y * width + x] = x < 32 ? 0xff008800 : 0xff0044cc;
        input[30 * width + 25] = 0xffffffff;
        input[15 * width + 20] = 0xffbfe1bf;
        int[] before = input.clone();
        int[] result = LauncherAppsIconMatte.uniformField(input, width, width);
        org.junit.jupiter.api.Assertions.assertNotNull(result);
        org.junit.jupiter.api.Assertions.assertArrayEquals(before, input);
        org.junit.jupiter.api.Assertions.assertEquals(0, result[0]);
        org.junit.jupiter.api.Assertions.assertEquals(0, result[30 * width + 25]);
        org.junit.jupiter.api.Assertions.assertEquals(0xff008800, result[20 * width + 20]);
        org.junit.jupiter.api.Assertions.assertEquals(0xff0044cc, result[20 * width + 40]);
        org.junit.jupiter.api.Assertions.assertTrue(
                Math.abs((result[15 * width + 20] >>> 24) - 64) <= 2);
        int[] edge = input.clone();
        edge[10] = 0xff008800;
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.uniformField(edge, width, width));
        int[] noise = input.clone();
        java.util.Random random = new java.util.Random(42);
        for (int y = 16; y < 48; y++)
            for (int x = 16; x < 48; x++)
                noise[y * width + x] = 0xff000000 | random.nextInt(0xffffff);
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.uniformField(noise, width, width));
    }

    @org.junit.jupiter.api.Test
    void uniformFieldRetainsDetachedThinStrokesAndTheirAntialias() {
        int width = 64;
        int[] input = new int[width * width];
        Arrays.fill(input, 0xffffffff);
        for (int y = 32; y < 48; y++)
            for (int x = 16; x < 48; x++) input[y * width + x] = 0xff008800;
        for (int x = 20; x < 40; x++) {
            input[8 * width + x] = 0xff008800;
            input[7 * width + x] = input[9 * width + x] = 0xffdff0df;
        }
        int[] before = input.clone();
        int[] result = LauncherAppsIconMatte.uniformField(input, width, width);
        org.junit.jupiter.api.Assertions.assertNotNull(result);
        org.junit.jupiter.api.Assertions.assertArrayEquals(before, input);
        org.junit.jupiter.api.Assertions.assertEquals(0xff008800, result[8 * width + 25]);
        org.junit.jupiter.api.Assertions.assertTrue(
                Math.abs((result[7 * width + 25] >>> 24) - 32) <= 2);
        org.junit.jupiter.api.Assertions.assertEquals(0, result[6 * width + 25]);
        // A neutral detail is retained, rather than mistaken for green antialias.
        input[6 * width + 25] = 0xffeeeeee;
        int[] shadow = LauncherAppsIconMatte.uniformField(input, width, width);
        org.junit.jupiter.api.Assertions.assertNotNull(shadow);
        org.junit.jupiter.api.Assertions.assertTrue((shadow[6 * width + 25] >>> 24) > 0);
        assertRecomposes(input[6 * width + 25], shadow[6 * width + 25], 0xffffffff);
    }

    @org.junit.jupiter.api.Test
    void planarFieldExtractionPreservesHolesAndRejectsUnexplainedColour() {
        int width = 64;
        int[] input = new int[width * width];
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++)
                input[y * width + x] =
                        0xff000000
                                | 255 << 16
                                | (40 - (x + y) * 10 / 63) << 8
                                | (60 + (x + y) * 30 / 63);
        for (int y = 16; y < 48; y++)
            for (int x = 16; x < 48; x++) input[y * width + x] = 0xffffffff;
        int hole = 30 * width + 30;
        input[hole] = 0xffff1f58;
        int[] before = input.clone();
        int[] result = LauncherAppsIconMatte.gradientField(input, width, width);
        org.junit.jupiter.api.Assertions.assertNotNull(result);
        org.junit.jupiter.api.Assertions.assertArrayEquals(before, input);
        org.junit.jupiter.api.Assertions.assertEquals(0, result[0]);
        org.junit.jupiter.api.Assertions.assertEquals(0, result[hole]);
        org.junit.jupiter.api.Assertions.assertEquals(0xffffffff, result[20 * width + 20]);
        input[20 * width + 20] = 0xff00ff00;
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.gradientField(input, width, width));
        input = before.clone();
        input[3] = 0xff000000;
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.gradientField(input, width, width));
    }

    @org.junit.jupiter.api.Test
    void uniformFieldPreservesNeutralShadowsAndTransparentRimWithoutErasingDetails() {
        int width = 64;
        int[] input = new int[width * width];
        Arrays.fill(input, 0xffffffff);
        for (int y = 16; y < 48; y++)
            for (int x = 16; x < 48; x++) input[y * width + x] = 0xff008800;
        input[0] = 0x86efefef;
        input[1] = 0x1e282828;
        input[8 * width + 8] = 0xfee4e7e4;
        input[9 * width + 8] = 0x86efefef;
        int[] before = input.clone();
        int[] result = LauncherAppsIconMatte.uniformField(input, width, width);
        org.junit.jupiter.api.Assertions.assertNotNull(result);
        org.junit.jupiter.api.Assertions.assertArrayEquals(before, input);
        org.junit.jupiter.api.Assertions.assertEquals(0, result[1]);
        org.junit.jupiter.api.Assertions.assertEquals(0xff008800, result[32 * width + 32]);
        org.junit.jupiter.api.Assertions.assertEquals(0, result[0]);
        org.junit.jupiter.api.Assertions.assertTrue((result[8 * width + 8] >>> 24) > 0);
        assertRecomposes(input[8 * width + 8], result[8 * width + 8], 0xffffffff);
        org.junit.jupiter.api.Assertions.assertTrue((result[9 * width + 8] >>> 24) > 0);
        assertRecomposes(input[9 * width + 8], result[9 * width + 8], 0xffffffff);
        // A real translucent coloured mark touching the edge is still ambiguous.
        input[0] = 0x86008800;
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.uniformField(input, width, width));
    }

    @org.junit.jupiter.api.Test
    void opaqueWeakEdgeStrokeConnectedToTransparentCornerIsNeverRemoved() {
        int width = 64;
        int[] input = new int[width * width];
        Arrays.fill(input, 0xffffffff);
        for (int y = 16; y < 48; y++)
            for (int x = 16; x < 48; x++) input[y * width + x] = 0xff008800;
        input[0] = 0;
        for (int x = 1; x <= 10; x++) input[x] = 0xffeeeeee;
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.uniformField(input, width, width));
    }

    @org.junit.jupiter.api.Test
    void dominantFieldPreservesCornerBadgeInternalDetailAndAntialias() {
        int width = 64;
        int background = 0xff0bb5e8;
        int[] input = cornerBadge(background);
        int[] before = input.clone();
        int[] result = LauncherAppsIconMatte.dominantField(input, width, width);
        org.junit.jupiter.api.Assertions.assertNotNull(result);
        org.junit.jupiter.api.Assertions.assertArrayEquals(before, input);
        org.junit.jupiter.api.Assertions.assertEquals(0, result[40 * width + 2]);
        org.junit.jupiter.api.Assertions.assertEquals(0xffeeeeee, result[25 * width + 25]);
        org.junit.jupiter.api.Assertions.assertEquals(0xff456078, result[width - 1]);
        org.junit.jupiter.api.Assertions.assertEquals(0xffffffff, result[3 * width + 60]);
        // An isolated author-coloured detail is not connected to the outer field.
        org.junit.jupiter.api.Assertions.assertEquals(background, result[30 * width + 30]);
        int antialias = 25 * width + 19;
        org.junit.jupiter.api.Assertions.assertEquals(64, result[antialias] >>> 24, 2);
        assertRecomposes(input[antialias], result[antialias], background);
    }

    @org.junit.jupiter.api.Test
    void dominantFieldHasNoPreferredCornerOrBackgroundColour() {
        int width = 64;
        for (int background : new int[] {0xff0bb5e8, 0xff992211, 0xff000000, 0xffffffff}) {
            int[] input = cornerBadge(background);
            for (int turn = 0; turn < 4; turn++) {
                int[] result = LauncherAppsIconMatte.dominantField(input, width, width);
                org.junit.jupiter.api.Assertions.assertNotNull(result);
                int removed = 0, visible = 0;
                for (int pixel : result) {
                    if ((pixel >>> 24) == 0) removed++;
                    else visible++;
                }
                org.junit.jupiter.api.Assertions.assertTrue(removed > input.length / 2);
                org.junit.jupiter.api.Assertions.assertTrue(visible > input.length / 10);
                int[] rotated = new int[input.length];
                for (int y = 0; y < width; y++)
                    for (int x = 0; x < width; x++)
                        rotated[x * width + width - 1 - y] = input[y * width + x];
                input = rotated;
            }
        }
    }

    @org.junit.jupiter.api.Test
    void dominantFieldRejectsBlankNoiseAndUnprovenBorder() {
        int width = 64;
        int[] input = new int[width * width];
        Arrays.fill(input, 0xff0bb5e8);
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.dominantField(input, width, width));
        java.util.Random random = new java.util.Random(91);
        for (int y = 10; y < 54; y++)
            for (int x = 10; x < 54; x++)
                input[y * width + x] = 0xff000000 | random.nextInt(0xffffff);
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.dominantField(input, width, width));
        input = cornerBadge(0xff0bb5e8);
        for (int x = 0; x < width; x++) input[x] = 0xffff0000;
        for (int y = 0; y < width; y++) input[y * width] = 0xff00ff00;
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.dominantField(input, width, width));
    }

    @org.junit.jupiter.api.Test
    void dominantFieldDoesNotCombineDisconnectedCornerRegions() {
        int width = 64;
        int[] input = new int[width * width];
        Arrays.fill(input, 0xffffffff);
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++)
                if ((x >= 28 && x < 36) || (y >= 28 && y < 36)) input[y * width + x] = 0xff000000;
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.dominantField(input, width, width));
    }

    @org.junit.jupiter.api.Test
    void dominantFieldPreservesAmbiguousOpaqueLightDetailAtBadgeEdge() {
        int width = 64;
        int[] input = cornerBadge(0xffffffff);
        for (int y = 0; y < 20; y++)
            for (int x = 44 + y; x < width; x++) input[y * width + x] = 0xff000000;
        int detail = 8 * width + 52;
        input[detail] = 0xffeeeeee;
        int[] result = LauncherAppsIconMatte.dominantField(input, width, width);
        org.junit.jupiter.api.Assertions.assertNotNull(result);
        org.junit.jupiter.api.Assertions.assertEquals(0xffeeeeee, result[detail]);
    }

    @org.junit.jupiter.api.Test
    void separatedCornerRibbonIsRemovedWithoutTouchingTheMainFigure() {
        int width = 100;
        for (int corner = 0; corner < 4; corner++) {
            int[] pixels = new int[width * width];
            for (int y = 30; y < 85; y++)
                for (int x = 30; x < 75; x++) pixels[y * width + x] = 0xffeeeeee;
            for (int v = 0; v < 35; v++)
                for (int u = 0; u < 35 - v; u++) {
                    int x = (corner & 1) != 0 ? width - 1 - u : u;
                    int y = (corner & 2) != 0 ? width - 1 - v : v;
                    pixels[y * width + x] = 0xff456078;
                }
            LauncherAppsIconMatte.removeCornerBadges(pixels, width, width);
            org.junit.jupiter.api.Assertions.assertEquals(0xffeeeeee, pixels[55 * width + 50]);
            int x = (corner & 1) != 0 ? 95 : 4, y = (corner & 2) != 0 ? 95 : 4;
            org.junit.jupiter.api.Assertions.assertEquals(0, pixels[y * width + x]);
        }
    }

    @org.junit.jupiter.api.Test
    void cornerTouchingMainBodyIsNotMistakenForARibbon() {
        int[] pixels = new int[100 * 100];
        for (int y = 0; y < 85; y++) for (int x = 0; x < 75; x++) pixels[y * 100 + x] = 0xffeeeeee;
        int[] before = pixels.clone();
        LauncherAppsIconMatte.removeCornerBadges(pixels, 100, 100);
        org.junit.jupiter.api.Assertions.assertArrayEquals(before, pixels);
    }

    @org.junit.jupiter.api.Test
    void translucentVectorPerimeterStillProvesItsFieldAndPreservesAnEnclosedMark() {
        int width = 64;
        int[] pixels = new int[width * width];
        Arrays.fill(pixels, 0xffffffff);
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++) {
                if (x == 0 || y == 0 || x == width - 1 || y == width - 1)
                    pixels[y * width + x] = 0x80ffffff;
                else if (x >= 16 && x < 48 && y >= 16 && y < 48) pixels[y * width + x] = 0xff00a657;
            }
        for (int y = 25; y < 38; y++)
            for (int x = 25; x < 29; x++) pixels[y * width + x] = 0xffffffff;
        int[] result = LauncherAppsIconMatte.dominantField(pixels, width, width);
        org.junit.jupiter.api.Assertions.assertNotNull(result);
        org.junit.jupiter.api.Assertions.assertEquals(0, result[0]);
        org.junit.jupiter.api.Assertions.assertEquals(0xff00a657, result[20 * width + 20]);
        org.junit.jupiter.api.Assertions.assertEquals(0xffffffff, result[30 * width + 27]);
    }

    @org.junit.jupiter.api.Test
    void aHeaderIsNotAFieldForDetachedArtworkOutsideItsExtent() {
        int width = 64;
        int[] pixels = new int[width * width];
        for (int y = 0; y < 24; y++)
            for (int x = 0; x < width; x++) pixels[y * width + x] = 0xff3366aa;
        for (int y = 8; y < 14; y++)
            for (int x = 20; x < 44; x++) pixels[y * width + x] = 0xffffffff;
        for (int y = 30; y < 56; y += 14)
            for (int x = 4; x < 60; x += 14)
                for (int yy = y; yy < y + 8; yy++)
                    for (int xx = x; xx < x + 8; xx++) pixels[yy * width + xx] = 0xff888888;
        org.junit.jupiter.api.Assertions.assertNull(
                LauncherAppsIconMatte.dominantField(pixels, width, width));
    }

    private static int[] cornerBadge(int background) {
        int width = 64;
        int[] input = new int[width * width];
        Arrays.fill(input, background);
        input[0] = 0;
        int foreground = background == 0xffffffff ? 0xff202020 : 0xffeeeeee;
        for (int y = 20; y < 45; y++)
            for (int x = 20; x < 45; x++) input[y * width + x] = foreground;
        input[30 * width + 30] = background;
        for (int y = 0; y < 20; y++)
            for (int x = 44 + y; x < width; x++) input[y * width + x] = 0xff456078;
        input[3 * width + 60] = 0xffffffff;
        int mixed = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int bg = (background >>> shift) & 255;
            mixed |= Math.round(bg + (((foreground >>> shift) & 255) - bg) * 64 / 255f) << shift;
        }
        input[25 * width + 19] = mixed;
        return input;
    }

    private static void assertRecomposes(int input, int foreground, int background) {
        for (int shift = 0; shift <= 16; shift += 8) {
            double bg = (background >>> shift) & 255;
            double original = bg + (((input >>> shift) & 255) - bg) * (input >>> 24) / 255.0;
            double restored =
                    bg + (((foreground >>> shift) & 255) - bg) * (foreground >>> 24) / 255.0;
            org.junit.jupiter.api.Assertions.assertEquals(original, restored, 1.0);
        }
    }

    private static int[] icon(int background, int foreground) {
        int[] pixels = new int[400];
        Arrays.fill(pixels, background);
        for (int y = 7; y < 13; y++) for (int x = 7; x < 13; x++) pixels[y * 20 + x] = foreground;
        return pixels;
    }

    private void require(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        checks++;
    }
}
