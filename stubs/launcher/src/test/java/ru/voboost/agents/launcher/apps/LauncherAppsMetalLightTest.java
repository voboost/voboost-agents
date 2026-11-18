package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.lang.reflect.Method;

/** The stock object's lower facet must not become a universal second material light. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsMetalLightTest {
    @Test
    public void nativeFrameRimCannotBeRepaintedByAnOpaqueAuthorBackground() throws Exception {
        Bitmap source = filled(32, Color.WHITE);
        Bitmap frame = filled(32, 0xff43586a);
        Bitmap surface = filled(32, Color.WHITE);
        Method render =
                LauncherAppsIconDrawable.class.getDeclaredMethod(
                        "nativeSteel", Bitmap.class, Bitmap.class, Bitmap.class);
        render.setAccessible(true);
        render.invoke(null, source, frame, surface);
        for (int x = 0; x < 32; x++) {
            assertEquals(frame.getPixel(x, 0), source.getPixel(x, 0));
            assertEquals(frame.getPixel(x, 31), source.getPixel(x, 31));
        }
        for (int y = 0; y < 32; y++) {
            assertEquals(frame.getPixel(0, y), source.getPixel(0, y));
            assertEquals(frame.getPixel(31, y), source.getPixel(31, y));
        }
        assertTrue(luminance(source.getPixel(16, 16)) > luminance(frame.getPixel(16, 16)));
    }

    @Test
    public void upperGlintIsContinuousAlongTheShelfAndDoesNotFillTheBody() throws Exception {
        Bitmap source = filled(96, Color.WHITE);
        apply(source, capturedStock(false, 0));
        int minimum = Integer.MAX_VALUE, maximum = 0;
        for (int x = 12; x < 84; x++) {
            int value = luminance(source.getPixel(x, 0));
            minimum = Math.min(minimum, value);
            maximum = Math.max(maximum, value);
        }
        assertTrue("every upper shelf sample catches light", minimum > 1600000);
        assertTrue("no two separated x hotspots", maximum - minimum < 600000);
        assertTrue(
                "the white edge remains separate from the darker body",
                minimum > luminance(source.getPixel(48, 6)) + 400000);
        assertTrue(
                "the soft shoulder dissolves before the deep body",
                luminance(source.getPixel(24, 20)) < 1500000);
    }

    @Test
    public void runtimeMaterialFacetsCannotChangeTheFixedPalette() throws Exception {
        Bitmap first = filled(32, Color.WHITE), second = filled(32, Color.WHITE);
        apply(first, material(false));
        apply(second, material(true));
        assertTrue("runtime material colors are not palette inputs", first.sameAs(second));
    }

    @Test
    public void upperLeftLightDoesNotReverseWithAnAuthoredLowerFacet() throws Exception {
        Bitmap left = filled(32, Color.WHITE), right = filled(32, Color.WHITE);
        apply(left, material(false));
        apply(right, material(true));
        assertTrue(luminance(left.getPixel(0, 2)) > luminance(left.getPixel(31, 2)));
        assertTrue("upper-left direction is explicit", left.sameAs(right));
        assertTrue(
                "lower-left shadow stays darker than lower-right",
                luminance(left.getPixel(8, 24)) < luminance(left.getPixel(24, 24)));
    }

    @Test
    public void materialPreservesFigureAlphaHolesAndAuthoredDetail() throws Exception {
        Bitmap figure = filled(32, Color.rgb(90, 90, 90));
        figure.setPixel(0, 0, Color.TRANSPARENT);
        figure.setPixel(16, 16, Color.TRANSPARENT);
        figure.setPixel(4, 4, Color.argb(37, 90, 90, 90));
        figure.setPixel(12, 12, Color.rgb(200, 200, 200));
        Bitmap snapshot = figure.copy(Bitmap.Config.ARGB_8888, false);
        Bitmap atlas = material(false), atlasSnapshot = atlas.copy(Bitmap.Config.ARGB_8888, false);
        apply(figure, atlas);
        assertAlphaEquals(snapshot, figure);
        assertTrue(
                "source detail keeps brightness order",
                luminance(figure.getPixel(12, 12)) > luminance(figure.getPixel(13, 12)));
        assertTrue("OEM material is immutable", atlas.sameAs(atlasSnapshot));
    }

    @Test
    public void retainedFrameAndColoredRenderingIgnoreFramelessMaterialLight() {
        Bitmap source = filled(32, Color.WHITE);
        for (boolean steel : new boolean[] {true, false})
            assertTrue(
                    render(source, steel, true, material(false))
                            .sameAs(render(source, steel, true, material(true))));
    }

    @Test
    public void fmplayKeepsEveryAuthoredCircleWithinTheStandaloneEnvelope() {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        int id =
                resources.getIdentifier(
                        "fmplay_foreground_fixture", "drawable", "com.qinggan.app.launcher");
        assertTrue("actual FMPlay fixture required", id != 0);
        Bitmap figure = BitmapFactory.decodeResource(resources, id);
        figure.setDensity(Bitmap.DENSITY_NONE);
        Bitmap snapshot = figure.copy(Bitmap.Config.ARGB_8888, false);
        Bitmap rendered = render(figure, true, false, material(false));
        assertEquals(0, Color.alpha(rendered.getPixel(0, 0)));
        LauncherAppsFramelessIconTest.assertComponentsPreserved(figure, rendered);
        assertTrue("FMPlay input remains immutable", figure.sameAs(snapshot));
    }

    @Test
    public void narrowRimAndDiagonalBodyHaveSeparateScalesWithoutALowerHotspot() throws Exception {
        for (int size : new int[] {32, 64, 128}) {
            Bitmap source = filled(size, Color.WHITE);
            apply(source, capturedStock(false, 0));
            int x = size / 2;
            assertTrue(
                    "upper band remains visible",
                    luminance(source.getPixel(x, 0)) > luminance(source.getPixel(x, 3)) + 300000);
            assertTrue(
                    "the reflection does not whiten the deep body",
                    luminance(source.getPixel(x, Math.min(size - 4, 20))) < 1500000);
            for (int y = 3; y < size - 1; y++)
                assertTrue(
                        "no lower body reflection",
                        luminance(source.getPixel(x, y))
                                >= luminance(source.getPixel(x, y + 1)) - 10000);
            assertTrue(
                    "upper-left body stays illuminated",
                    luminance(source.getPixel(3, 3))
                            > luminance(source.getPixel(3, size - 4)) + 200000);
            assertTrue(
                    "lower-left is the shadow sector",
                    luminance(source.getPixel(size / 4, 3 * size / 4))
                            < luminance(source.getPixel(3 * size / 4, 3 * size / 4)) - 30000);
        }
    }

    @Test
    public void runtimeUpperTailCannotChangeStaticBodyOrGlint() throws Exception {
        Bitmap ordinary = filled(64, Color.WHITE), brighter = filled(64, Color.WHITE);
        Bitmap first = capturedStock(false, 0), second = capturedStock(false, 20);
        assertNotEquals(first.getPixel(255, 0), second.getPixel(255, 0));
        apply(ordinary, first);
        apply(brighter, second);
        assertTrue("both rim and body use the fixed stock material", ordinary.sameAs(brighter));
    }

    @Test
    public void runtimePaletteCannotChangeTheSideLightOrWhitenTheBody() throws Exception {
        Bitmap ordinary = filled(64, Color.WHITE), brighter = filled(64, Color.WHITE);
        apply(ordinary, capturedStock(false, 0));
        apply(brighter, capturedStock(false, 20));
        assertTrue(ordinary.sameAs(brighter));
        assertTrue(
                "upper bevel remains visible",
                luminance(ordinary.getPixel(32, 0)) > luminance(ordinary.getPixel(32, 20)));
        assertTrue(
                "the body behind the bevel remains metal",
                luminance(ordinary.getPixel(8, 24)) < 1500000);
    }

    @Test
    public void lowerBodyKeepsItsQuietGradientWithoutASeparateReflection() throws Exception {
        Bitmap source = filled(64, Color.WHITE);
        apply(source, capturedStock(false, 0));
        assertTrue(
                "the lower body follows its quiet material gradient",
                luminance(source.getPixel(47, 44)) < luminance(source.getPixel(47, 32)));
        assertEquals(255, Color.alpha(source.getPixel(47, 63)));
    }

    @Test
    public void darkAuthoredPlaneKeepsDiagonalMaterialAndBrightnessOrder() throws Exception {
        Bitmap source = filled(64, Color.rgb(80, 80, 80));
        for (int y = 44; y < 56; y++)
            for (int x = 44; x < 56; x++) source.setPixel(x, y, Color.WHITE);
        apply(source, capturedStock(false, 0));
        assertTrue(
                "dark fill still carries the diagonal material",
                luminance(source.getPixel(20, 4)) > luminance(source.getPixel(20, 28)) + 60000);
        assertTrue(
                "authored brightness order survives",
                luminance(source.getPixel(20, 4)) < luminance(source.getPixel(48, 48)));
    }

    @Test
    public void authoredLowerBrightFacetSurvivesTheIndependentSurfaceReflection() throws Exception {
        Bitmap figure = filled(64, Color.rgb(80, 80, 80));
        for (int y = 44; y < 56; y++)
            for (int x = 8; x < 28; x++) figure.setPixel(x, y, Color.WHITE);
        Bitmap original = figure.copy(Bitmap.Config.ARGB_8888, false);
        apply(figure, capturedStock(false, 0));
        assertAlphaEquals(original, figure);
        assertTrue(
                "authored lower light stays distinct from the weaker surface reflection",
                luminance(figure.getPixel(16, 50)) > luminance(figure.getPixel(40, 50)) + 200000);
    }

    @Test
    public void stableTranslucentRgbPlanesAreAuthoredDetailRatherThanEdgeNoise() throws Exception {
        Bitmap figure = filled(64, Color.WHITE), flat = filled(64, Color.WHITE);
        for (int y = 32; y < 56; y++)
            for (int x = 8; x < 28; x++) figure.setPixel(x, y, Color.argb(178, 206, 216, 226));
        for (int y = 32; y < 56; y++)
            for (int x = 36; x < 56; x++) figure.setPixel(x, y, Color.argb(232, 166, 186, 204));
        Bitmap snapshot = figure.copy(Bitmap.Config.ARGB_8888, false);
        apply(figure, capturedStock(false, 0));
        apply(flat, capturedStock(false, 0));
        assertAlphaEquals(snapshot, figure);
        assertTrue(
                "the light authored plane keeps its material brightness",
                luminance(figure.getPixel(32, 24)) > luminance(flat.getPixel(32, 24)) + 200000);
        assertTrue(
                "stable translucent planes retain their different RGB light",
                luminance(figure.getPixel(16, 44)) > luminance(figure.getPixel(44, 44)));
    }

    @Test
    public void lowerStockHighlightsCannotSetUpperGlint() throws Exception {
        Bitmap ordinary = filled(64, Color.WHITE), hotLower = filled(64, Color.WHITE);
        apply(ordinary, capturedStock(false, 0));
        apply(hotLower, capturedStock(true, 0));
        assertEquals(pooledTopP99(capturedStock(false, 0)), pooledTopP99(capturedStock(true, 0)));
        assertTrue(
                "lower facets affect body, not the upper specular source",
                Math.abs(luminance(ordinary.getPixel(32, 0)) - luminance(hotLower.getPixel(32, 0)))
                        < 100000);
        assertNotEquals(
                "lower white facets do not make a white rim",
                Color.WHITE,
                hotLower.getPixel(32, 0));
    }

    @Test
    public void upperFacingHoleEdgeInLowerHalfNeverGetsASecondGlint() throws Exception {
        Bitmap source = filled(64, Color.WHITE);
        for (int y = 16; y < 48; y++)
            for (int x = 16; x < 48; x++) source.setPixel(x, y, Color.TRANSPARENT);
        Bitmap snapshot = source.copy(Bitmap.Config.ARGB_8888, false);
        Bitmap solid = filled(64, Color.WHITE);
        apply(source, capturedStock(false, 0));
        apply(solid, capturedStock(false, 0));
        assertAlphaEquals(snapshot, source);
        assertEquals(
                "hole floor has the same light as an unbroken body",
                solid.getPixel(32, 48),
                source.getPixel(32, 48));
        assertTrue(
                "left edge faces the upper-left light",
                luminance(source.getPixel(0, 20)) > luminance(source.getPixel(63, 20)));
    }

    @Test
    public void areaReducedFigureKeepsSubpixelCoverageAndHoleAtEveryFinalScale() throws Exception {
        int extent = 512;
        int[] pixels = new int[extent * extent];
        for (int y = 0; y < extent; y++)
            for (int x = 0; x < extent; x++) {
                double distance = Math.hypot(x + .5 - 256, y + .5 - 256);
                if (distance < 205 && distance > 95) pixels[y * extent + x] = Color.WHITE;
            }
        for (int size : new int[] {32, 64, 128}) {
            int[] reduced =
                    LauncherAppsIconSampling.reduce(
                            pixels,
                            extent,
                            extent,
                            size,
                            size,
                            size / 512.0,
                            .25,
                            .375,
                            0,
                            0,
                            size,
                            size);
            Bitmap source = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            source.setPixels(reduced, 0, size, 0, 0, size, size);
            Bitmap snapshot = source.copy(Bitmap.Config.ARGB_8888, false);
            boolean subpixel = false;
            for (int pixel : reduced)
                if (Color.alpha(pixel) > 0 && Color.alpha(pixel) < 255) subpixel = true;
            assertTrue("actual area reducer supplies AA", subpixel);
            apply(source, capturedStock(false, 0));
            assertAlphaEquals(snapshot, source);
            assertEquals(
                    "central hole survives", 0, Color.alpha(source.getPixel(size / 2, size / 2)));
        }
    }

    @Test
    public void brightAuthoredArtworkKeepsHeadroomWithoutDimmingDarkArtwork() throws Exception {
        Bitmap white = filled(64, Color.WHITE), mid = filled(64, Color.rgb(180, 180, 180));
        Bitmap dark = filled(64, Color.rgb(80, 80, 80));
        apply(white, capturedStock(false, 0));
        apply(mid, capturedStock(false, 0));
        apply(dark, capturedStock(false, 0));
        assertTrue(luminance(white.getPixel(32, 0)) < luminance(mid.getPixel(32, 0)));
        assertTrue(luminance(white.getPixel(32, 20)) < luminance(mid.getPixel(32, 20)));
        assertTrue(mid.sameAs(dark));
        assertTrue(luminance(white.getPixel(32, 0)) > luminance(white.getPixel(32, 20)));
    }

    @Test
    public void slopingUpperContourKeepsLightBelowTheCenterWithoutLightingAnInnerHole()
            throws Exception {
        Bitmap source = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        for (int x = 4; x < 60; x++) {
            int top = 44 - x / 2;
            for (int y = top; y < 60; y++) source.setPixel(x, y, Color.WHITE);
        }
        Bitmap unperforated = source.copy(Bitmap.Config.ARGB_8888, true);
        apply(unperforated, capturedStock(false, 0));
        for (int y = 46; y < 50; y++)
            for (int x = 24; x < 36; x++) source.setPixel(x, y, Color.TRANSPARENT);
        Bitmap before = source.copy(Bitmap.Config.ARGB_8888, false);
        apply(source, capturedStock(false, 0));
        assertAlphaEquals(before, source);
        assertTrue(
                "upper-left diagonal rim below center is illuminated",
                luminance(source.getPixel(8, 40)) > luminance(source.getPixel(8, 43)));
        for (int y : new int[] {45, 50})
            assertTrue(
                    "a hole may cast a dark bevel but cannot create another light source",
                    luminance(source.getPixel(30, y))
                            <= luminance(unperforated.getPixel(30, y)) + 10000);
    }

    @Test
    public void oneOrTwoLevelsOfOpaqueQuantizationCannotBecomeFullRangeDetail() throws Exception {
        Bitmap flat = filled(64, Color.rgb(34, 34, 34));
        Bitmap noisy = flat.copy(Bitmap.Config.ARGB_8888, true);
        noisy.setPixel(12, 12, Color.rgb(33, 33, 33));
        noisy.setPixel(30, 30, Color.rgb(35, 35, 35));
        apply(flat, capturedStock(false, 0));
        apply(noisy, capturedStock(false, 0));
        assertTrue("premultiplication noise must not whiten the entire body", flat.sameAs(noisy));
    }

    @Test
    public void disconnectedPartsKeepIndependentUpperAndBodyWithoutALowerSource() throws Exception {
        Bitmap source = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        for (int y = 4; y < 20; y++)
            for (int x = 12; x < 40; x++) {
                source.setPixel(x, y, Color.WHITE);
                source.setPixel(x, y + 36, Color.WHITE);
            }
        Bitmap before = source.copy(Bitmap.Config.ARGB_8888, false);
        apply(source, capturedStock(false, 0));
        assertAlphaEquals(before, source);
        assertTrue(
                "one shared material does not restart on the lower part",
                luminance(source.getPixel(20, 10)) > luminance(source.getPixel(20, 46)));
        for (int top : new int[] {4, 40})
            assertTrue(
                    "each independent exterior still has its upper glint",
                    luminance(source.getPixel(20, top)) > luminance(source.getPixel(20, top + 6)));
    }

    @Test
    public void flatMaterialHasADiagonalShadowAcrossTheWholeLowerSector() throws Exception {
        Bitmap source = filled(96, Color.rgb(80, 80, 80));
        apply(source, capturedStock(false, 0));
        for (int y = 60; y < 88; y++)
            assertTrue(
                    "lower-left/right order at row " + y,
                    luminance(source.getPixel(12, y)) < luminance(source.getPixel(82, y)));
        for (int x = 12; x < 84; x++)
            for (int y = 8; y < 87; y++)
                assertTrue(
                        "no separate lower hotspot at " + x + "," + y,
                        luminance(source.getPixel(x, y + 1))
                                <= luminance(source.getPixel(x, y)) + 10000);
    }

    @Test
    public void leftBevelRemainsVisibleAndFadesBelowTheCenter() throws Exception {
        Bitmap source = filled(96, Color.WHITE);
        apply(source, material(false));
        int previous = Integer.MAX_VALUE;
        for (int y = 14; y < 78; y++) {
            int edge = luminance(source.getPixel(0, y));
            int interior = luminance(source.getPixel(4, y));
            if (y < 58)
                assertTrue("the upper side remains distinct at row " + y, edge > interior + 30000);
            else
                assertTrue(
                        "the faded side joins the body without a dark seam at row " + y,
                        edge >= interior - 50000);
            assertTrue(
                    "no hard cutoff below the center at row " + y,
                    Math.abs(edge - previous) < 100000 || previous == Integer.MAX_VALUE);
            previous = edge;
        }
        assertTrue(luminance(source.getPixel(0, 14)) > luminance(source.getPixel(0, 77)));
    }

    @Test
    public void leftFacetGraduallyMixesThePaleSourceWithBodyChroma() throws Exception {
        Bitmap source = filled(96, Color.WHITE);
        apply(source, material(false));
        int pixel = source.getPixel(0, 8);
        for (int x = 1; x < 3; x++)
            if (luminance(source.getPixel(x, 8)) > luminance(pixel)) pixel = source.getPixel(x, 8);
        // The user's longitudinal fade mixes the pale reflection into the body;
        // its midpoint has no requirement to reach a fixed white RGB value.
        int interior = source.getPixel(8, 8);
        assertTrue(
                "the pale reflection mixes with the blue body rather than replacing it",
                Color.blue(pixel) - Color.red(pixel) < Color.blue(interior) - Color.red(interior));
        assertTrue(
                "the brighter edge blends into the illuminated interior",
                luminance(pixel) > luminance(source.getPixel(16, 8)) + 150000);
    }

    @Test
    public void slopingLeftFacetFadesIntoMetalWhileTheOppositeFaceStaysDark() throws Exception {
        Bitmap source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        Path path = new Path();
        path.moveTo(20, 84);
        path.lineTo(46, 12);
        path.lineTo(72, 84);
        path.close();
        new Canvas(source).drawPath(path, paint);
        apply(source, material(false));
        int left = 0, right = 0;
        for (int x = 30; x < 40; x++)
            left = Math.max(left, visibleLuminance(source.getPixel(x, 44)));
        for (int x = 52; x < 62; x++)
            right = Math.max(right, visibleLuminance(source.getPixel(x, 44)));
        assertTrue("the diagonal remains visibly lit without a white stripe", left > 1250000);
        assertTrue("the opposite face stays in shade", right < left - 300000);
    }

    @Test
    public void upperReflectionFadesAcrossTheWholeRoundedRightCorner() throws Exception {
        Bitmap source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        new Canvas(source).drawRoundRect(new RectF(0, 0, 96, 96), 16, 16, paint);
        apply(source, material(false));
        int previous = 0, first = 0;
        for (int x = 64; x < 94; x++) {
            int peak = 0;
            for (int y = 0; y < 32; y++)
                peak = Math.max(peak, visibleLuminance(source.getPixel(x, y)));
            if (x == 64) first = peak;
            else
                assertTrue(
                        "rounded contour cannot suddenly lose its light at column " + x,
                        previous - peak < first * .20);
            previous = peak;
        }
        assertTrue(
                "the upper reflection reaches the corner above the shaded interior",
                first > luminance(source.getPixel(80, 24)) + 300000);
    }

    @Test
    public void containedAccentIsLightAcrossItsInteriorInsteadOfOnlyItsOutline() throws Exception {
        Bitmap source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(source);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(12);
        canvas.drawCircle(48, 48, 39, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(48, 48, 11, paint);
        apply(source, capturedStock(false, 0));
        assertTrue(
                "the selected detail's centre is a light material",
                luminance(source.getPixel(48, 48)) > 2100000);
        assertTrue(
                "the unselected outer body retains a darker material",
                luminance(source.getPixel(48, 48)) > luminance(source.getPixel(86, 48)) + 500000);
        assertEquals(
                "the cut between the two shapes remains transparent",
                0,
                Color.alpha(source.getPixel(48, 70)));
    }

    @Test
    public void subsidiaryDetailHasALightFilledFaceAndTheMainBodyStaysMetal() throws Exception {
        Bitmap source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(source);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        canvas.drawRect(8, 8, 88, 60, paint);
        canvas.drawRect(12, 70, 40, 92, paint);
        apply(source, capturedStock(false, 0));
        assertTrue(
                "the small separate detail is filled, not merely stroked",
                luminance(source.getPixel(26, 80)) > 1850000);
        assertTrue(
                "the dominant body retains its accepted material",
                luminance(source.getPixel(26, 80)) > luminance(source.getPixel(48, 44)) + 500000);
    }

    @Test
    public void selectedSmallDetailHasItsOwnVolumetricGradient() throws Exception {
        Bitmap source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(source);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(12);
        canvas.drawArc(new android.graphics.RectF(9, 9, 87, 87), -140, 280, false, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(48, 48, 11, paint);
        apply(source, capturedStock(false, 0));
        int top = luminance(source.getPixel(45, 42));
        int bottom = luminance(source.getPixel(45, 53));
        assertTrue("the small detail has a visible smooth face gradient", top > bottom + 120000);
        assertTrue("its illuminated face stays bright", top > 2100000);
        assertTrue("the lower face is shaded rather than flat white", bottom < 2300000);
    }

    @Test
    public void authoredDarkPlanesCannotAcquireAWhiteSilhouetteRim() throws Exception {
        Bitmap source = filled(96, Color.rgb(235, 167, 4));
        for (int y = 0; y < 32; y++)
            for (int x = 0; x < 96; x++) source.setPixel(x, y, Color.rgb(255, 220, 79));
        apply(source, capturedStock(false, 0));
        // The side reflection is deliberately softer now; preserve the authored
        // face contrast rather than requiring the old nearly-white side plateau.
        assertTrue(
                "the authored lit plane stays distinct from its shaded plane",
                luminance(source.getPixel(0, 8)) > luminance(source.getPixel(0, 62)) + 500000);
        assertTrue(
                "the authored shaded plane stays shaded even on a left contour",
                luminance(source.getPixel(0, 62)) < 1200000);
        assertTrue(
                "the interior shaded plane stays dark",
                luminance(source.getPixel(12, 62)) < 1200000);
    }

    @Test
    public void roundAccentInAnOpenContourReadsAsASphereInsteadOfAWhiteDisk() throws Exception {
        Bitmap source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(source);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(12);
        canvas.drawArc(new android.graphics.RectF(9, 9, 87, 87), -140, 280, false, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(48, 48, 11, paint);
        apply(source, capturedStock(false, 0));
        int light = luminance(source.getPixel(43, 43));
        int shade = luminance(source.getPixel(53, 53));
        assertTrue("a round detail has a full lit-to-shaded hemisphere", light > shade + 500000);
        assertTrue("its lower-right quadrant is not nearly white", shade < 1800000);
    }

    @Test
    public void sideHighlightFadesDownwardWithoutChangingItsThickness() throws Exception {
        Bitmap source = filled(96, Color.WHITE);
        apply(source, material(false));
        int top = luminance(source.getPixel(1, 8));
        int middle = luminance(source.getPixel(1, 24));
        int lower = luminance(source.getPixel(1, 48));
        int bottom = luminance(source.getPixel(1, 80));
        assertTrue(
                "the upper side cannot remain a bright white vertical plateau",
                top > middle + 150000);
        assertTrue("the middle transitions into the shaded metal", middle > lower + 200000);
        assertTrue("the low part stays in shade", lower > bottom + 100000);
        for (int y = 9; y < 81; y++)
            assertTrue(
                    "the longitudinal gradient has no abrupt drop at y=" + y,
                    Math.abs(
                                    luminance(source.getPixel(1, y))
                                            - luminance(source.getPixel(1, y - 1)))
                            < 70000);
    }

    @Test
    public void lowerSideReflectionContinuesAsMetalInsteadOfEndingAboveTheBottom()
            throws Exception {
        Bitmap source = filled(96, Color.WHITE);
        apply(source, material(false));
        for (int y = 82; y <= 91; y++) {
            int edge = source.getPixel(1, y);
            assertTrue(
                    "the lower side retains a restrained reflection at row " + y,
                    luminance(edge) > luminance(source.getPixel(6, y)) + 8000);
            assertTrue(
                    "the tail retains blue-gray chroma instead of becoming white",
                    Color.blue(edge) > Color.red(edge) + 12);
            assertTrue(
                    "the lower tail remains below the bright upper reflection",
                    luminance(edge) < luminance(source.getPixel(1, 18)) - 250000);
        }
    }

    @Test
    public void lowerRightRayTipsDoNotCatchIsolatedWhiteDots() throws Exception {
        Bitmap source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Path star = new Path();
        for (int i = 0; i < 32; i++) {
            double angle = 2 * Math.PI * i / 32;
            double radius = i % 2 == 0 ? 43 : 14;
            float x = (float) (48 + Math.cos(angle) * radius);
            float y = (float) (48 + Math.sin(angle) * radius);
            if (i == 0) star.moveTo(x, y);
            else star.lineTo(x, y);
        }
        star.close();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        new Canvas(source).drawPath(star, paint);
        apply(source, material(false));
        for (int y = 62; y < 92; y++)
            for (int x = 62; x < 92; x++)
                if (Color.alpha(source.getPixel(x, y)) >= 220)
                    assertTrue(
                            "unlit lower-right ray cannot have a white point at " + x + "," + y,
                            luminance(source.getPixel(x, y)) < 1550000);
    }

    @Test
    public void upperReflectionBlendsSoftlyIntoTheInteriorInsteadOfEndingAtTheRim()
            throws Exception {
        Bitmap source = filled(96, Color.WHITE);
        apply(source, material(false));
        assertTrue(
                "the soft upper reflection reaches the interior",
                luminance(source.getPixel(48, 10)) > luminance(source.getPixel(48, 30)) + 200000);
        for (int y = 4; y < 30; y++)
            assertTrue(
                    "the glow has no hard shoulder at y=" + y,
                    Math.abs(
                                    luminance(source.getPixel(48, y))
                                            - luminance(source.getPixel(48, y + 1)))
                            < 200000);
    }

    private static int visibleLuminance(int pixel) {
        return luminance(pixel) * Color.alpha(pixel) / 255;
    }

    /** Deliberately different legacy palette inputs; the fixed renderer must ignore them. */
    private static Bitmap capturedStock(boolean hotLower, int extraTopLight) {
        Bitmap atlas = Bitmap.createBitmap(256, 5, Bitmap.Config.ARGB_8888);
        for (int region = 0; region < 5; region++)
            for (int q = 0; q < 256; q++)
                atlas.setPixel(
                        q,
                        region,
                        region < 2 && q >= 192
                                ? Color.rgb(
                                        186 + extraTopLight,
                                        206 + extraTopLight,
                                        226 + extraTopLight)
                                : region >= 2 && hotLower ? Color.WHITE : Color.rgb(102, 120, 139));
        return atlas;
    }

    private static int pooledTopP99(Bitmap atlas) {
        int color = 0xff000000;
        for (int channel = 0; channel < 3; channel++) {
            int[] values = new int[512];
            for (int region = 0; region < 2; region++)
                for (int q = 0; q < 256; q++)
                    values[region * 256 + q] =
                            atlas.getPixel(q, region) >>> (16 - channel * 8) & 255;
            java.util.Arrays.sort(values);
            color |= values[(int) Math.ceil(.99 * values.length) - 1] << (16 - channel * 8);
        }
        return color;
    }

    @Test
    public void brightArtworkInsideAnOpaqueFaceHasAGentleCoolGradient() throws Exception {
        Bitmap source = filled(64, Color.rgb(48, 100, 170));
        for (int y = 18; y < 46; y++)
            for (int x = 22; x < 22 + (y - 18) / 2 + 1; x++) source.setPixel(x, y, Color.WHITE);
        apply(source, material(false));
        assertCoolLight(source.getPixel(23, 24));
        assertCoolLight(source.getPixel(25, 36));
        assertCoolLight(source.getPixel(30, 44));
        assertTrue(
                luminance(source.getPixel(23, 24)) > luminance(source.getPixel(30, 44)) + 150000);
        assertTrue(
                "the surrounding face retains its material", source.getPixel(6, 30) != Color.WHITE);
    }

    @Test
    public void artworkInsideAClosedOutlineHasAGentleGradientWithoutFlatteningTheOutline()
            throws Exception {
        Bitmap source = filled(64, Color.TRANSPARENT);
        for (int y = 5; y < 59; y++)
            for (int x = 5; x < 59; x++)
                if (x < 9 || x >= 55 || y < 9 || y >= 55)
                    source.setPixel(x, y, Color.rgb(40, 130, 180));
        for (int y = 23; y < 42; y++)
            for (int x = 23; x < 41; x++)
                if (x < 27 || x >= 37 || y < 27 || y >= 38) source.setPixel(x, y, Color.WHITE);
        apply(source, material(false));
        assertCoolLight(source.getPixel(24, 24));
        assertCoolLight(source.getPixel(24, 39));
        assertEquals(source.getPixel(24, 39), source.getPixel(39, 39));
        assertTrue(
                luminance(source.getPixel(24, 24)) > luminance(source.getPixel(24, 39)) + 150000);
        assertTrue("the frame remains metal", source.getPixel(7, 32) != Color.WHITE);
        assertEquals(0, Color.alpha(source.getPixel(32, 32)));
    }

    private static void apply(Bitmap source, Bitmap atlas) throws Exception {
        Method method =
                LauncherAppsIconDrawable.class.getDeclaredMethod(
                        "applyMaterial",
                        Bitmap.class,
                        Bitmap.class,
                        Rect.class,
                        Rect.class,
                        Bitmap.class);
        method.setAccessible(true);
        method.invoke(
                null,
                source,
                filled(32, Color.WHITE),
                new Rect(0, 0, source.getWidth(), source.getHeight()),
                new Rect(0, 0, 32, 32),
                atlas);
    }

    private static Bitmap render(Bitmap source, boolean steel, boolean retained, Bitmap atlas) {
        Resources resources = Resources.getSystem();
        int width = source.getWidth(), height = source.getHeight();
        Bitmap body = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        body.eraseColor(Color.WHITE);
        LauncherAppsIconDrawable drawable =
                new LauncherAppsIconDrawable(
                        new BitmapDrawable(resources, source),
                        new ColorDrawable(Color.WHITE),
                        steel,
                        new LauncherAppsIconDrawable.NativeStyle(
                                new ColorDrawable(0xff303030),
                                new BitmapDrawable(resources, body),
                                new ColorDrawable(Color.WHITE),
                                new BitmapDrawable(resources, body),
                                atlas),
                        true,
                        retained);
        drawable.setBounds(0, 0, width, height);
        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        drawable.draw(new Canvas(output));
        drawable.release();
        return output;
    }

    private static Bitmap material(boolean mirror) {
        Bitmap atlas = Bitmap.createBitmap(256, 4, Bitmap.Config.ARGB_8888);
        int[] shades = mirror ? new int[] {80, 140, 124, 80} : new int[] {140, 80, 80, 124};
        for (int r = 0; r < 4; r++)
            for (int x = 0; x < 256; x++)
                atlas.setPixel(x, r, Color.rgb(shades[r] - 8, shades[r], shades[r] + 8));
        return atlas;
    }

    private static Bitmap filled(int size, int color) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        bitmap.setDensity(Bitmap.DENSITY_NONE);
        return bitmap;
    }

    private static void assertCoolLight(int pixel) {
        assertEquals(255, Color.alpha(pixel));
        assertTrue(Color.red(pixel) >= 200);
        assertTrue(Color.red(pixel) < Color.green(pixel));
        assertTrue(Color.green(pixel) < Color.blue(pixel));
        assertTrue(Color.blue(pixel) < 255);
    }

    private static int luminance(int pixel) {
        return 2126 * Color.red(pixel) + 7152 * Color.green(pixel) + 722 * Color.blue(pixel);
    }

    private static void assertAlphaEquals(Bitmap first, Bitmap second) {
        assertEquals(first.getWidth(), second.getWidth());
        assertEquals(first.getHeight(), second.getHeight());
        for (int y = 0; y < first.getHeight(); y++)
            for (int x = 0; x < first.getWidth(); x++)
                assertEquals(
                        "alpha at " + x + "," + y,
                        Color.alpha(first.getPixel(x, y)),
                        Color.alpha(second.getPixel(x, y)));
    }
}
