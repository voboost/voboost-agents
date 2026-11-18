package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.AdaptiveIconDrawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsAdaptiveForegroundTest {
    @Test
    public void declaredFlatBackgroundPreservesInsetDecorativeForegroundInFull()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            LauncherAppsIconResolution.Selection selected =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_rounded_body_fixture"));
            assertNotNull("substantial alpha corners prove the authored contour", selected.pixels);
            assertEquals("authored-adaptive-vector-separate-alpha", selected.quality);
            assertTrue(selected.authoredCoverage);
            Bitmap original = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888);
            android.graphics.drawable.Drawable vector =
                    resources.getDrawable(id(resources, "authored_rounded_body_fixture"));
            vector.setBounds(0, 0, 1024, 1024);
            vector.draw(new android.graphics.Canvas(original));
            int left = 1024, top = 1024, right = 0, bottom = 0;
            for (int y = 0; y < 1024; y++)
                for (int x = 0; x < 1024; x++)
                    if (Color.alpha(original.getPixel(x, y)) >= 4) {
                        left = Math.min(left, x);
                        top = Math.min(top, y);
                        right = Math.max(right, x + 1);
                        bottom = Math.max(bottom, y + 1);
                    }
            Bitmap expected = Bitmap.createBitmap(original, left, top, right - left, bottom - top);
            assertTrue("body, screen, controls and antialias remain intact",
                    expected.sameAs(selected.pixels));
            Bitmap actual = LauncherAppsFramelessIconTest.render(
                    selected.pixels, true, true, LauncherAppsFramelessIconTest.material(false));
            assertEquals("no external native frame", 0, Color.alpha(actual.getPixel(0, 0)));
            assertTrue("body remains visible", Color.alpha(actual.getPixel(12, 12)) > 0);
            expected.recycle();
            original.recycle();
            selected.pixels.recycle();
            actual.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void filledTilesThinRoundedRimsAndSoftShadowsRemainAmbiguous() {
        for (int radius : new int[] {0, 2, 8, 16}) {
            Bitmap input = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(input);
            android.graphics.Paint paint = new android.graphics.Paint(3);
            paint.setShader(new android.graphics.LinearGradient(0, 0, 128, 128,
                    new int[] {0xff45304b, 0xff9a7139, 0xff294d68}, null,
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRoundRect(0, 0, 128, 128, radius, radius, paint);
            if (radius == 16) {
                paint.setShader(null);
                paint.setColor(0x10000000);
                canvas.drawRect(0, 0, 128, 128, paint);
            }
            LauncherAppsIconResolution.Selection selected =
                    LauncherAppsAdaptiveForeground.coverage(input, "decorative-tile");
            assertNull("filled field or soft rim radius=" + radius, selected.pixels);
            assertEquals("adaptive-opaque-foreground-ambiguous", selected.quality);
        }
    }

    @Test
    public void sameInsetForegroundNeedsAnExplicitOpaqueFlatAdaptiveBackground()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            for (String name : new String[] {"authored_rounded_body_fixture",
                    "adaptive_rounded_body_transparent_fixture",
                    "adaptive_rounded_body_gradient_fixture"}) {
                LauncherAppsIconResolution.Selection selected =
                        LauncherAppsIconResolution.select(resources, id(resources, name));
                assertNull("no separate flat background: " + name, selected.pixels);
                assertFalse(selected.authoredCoverage);
            }
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void realAdaptiveXmlSelectsLargestRawForegroundAndPreservesAuthoredHoles()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            int id = id(resources, "adaptive_authored_alpha_fixture");
            assertTrue(resources.getDrawable(id) instanceof AdaptiveIconDrawable);
            LauncherAppsIconResolution.Selection result =
                    LauncherAppsIconResolution.select(resources, id);
            assertEquals("authored-adaptive-raw-alpha", result.quality);
            assertTrue(result.authoredCoverage);
            assertTrue("128-pixel variant, not 32-pixel variant", result.pixels.getWidth() > 64);
            assertEquals(Bitmap.DENSITY_NONE, result.pixels.getDensity());
            assertEquals(
                    0,
                    Color.alpha(
                            result.pixels.getPixel(
                                    result.pixels.getWidth() / 2, result.pixels.getHeight() / 2)));
            assertTrue("author antialias remains partial", partial(result.pixels) > 0);
            result.pixels.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void inlineInsetUsesTheSameAuthoredPixelsAsAReferencedLayer() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            LauncherAppsIconResolution.Selection direct =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_authored_alpha_fixture"));
            LauncherAppsIconResolution.Selection inset =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_authored_inset_fixture"));
            assertNotNull(inset.pixels);
            assertTrue(inset.authoredCoverage);
            assertTrue(direct.pixels.sameAs(inset.pixels));
            direct.pixels.recycle();
            inset.pixels.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void missingDecorativeBackgroundCannotHideAuthoredMonochrome() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            LauncherAppsIconResolution.Selection result =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_authored_no_background_fixture"));
            assertNotNull(result.pixels);
            assertTrue(result.authoredCoverage);
            assertEquals("authored-adaptive-monochrome-vector-alpha", result.quality);
            assertEquals(
                    0,
                    Color.alpha(
                            result.pixels.getPixel(
                                    result.pixels.getWidth() / 2, result.pixels.getHeight() / 2)));
            result.pixels.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void authoredOpaqueFieldIsMattedBeforeItCanBecomeCoverage() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            LauncherAppsIconResolution.Selection result =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_authored_flat_fixture"));
            assertEquals("authored-adaptive-raw-matte", result.quality);
            assertTrue(result.authoredCoverage);
            assertEquals(
                    "flat border is not a rectangular symbol",
                    0,
                    Color.alpha(result.pixels.getPixel(0, 0)));
            assertEquals(
                    "field-colored hole becomes transparent",
                    0,
                    Color.alpha(
                            result.pixels.getPixel(
                                    result.pixels.getWidth() / 2, result.pixels.getHeight() / 2)));
            assertTrue(partial(result.pixels) > 0);
            result.pixels.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void decorativeGradientBackgroundCannotInvalidateAuthorSeparatedAlpha()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            LauncherAppsIconResolution.Selection accepted =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_authored_nonuniform_fixture"));
            assertNotNull(
                    "author separated the symbol regardless of field artwork", accepted.pixels);
            assertTrue(accepted.authoredCoverage);
            assertEquals("authored-adaptive-raw-alpha", accepted.quality);
            assertEquals(
                    0,
                    Color.alpha(
                            accepted.pixels.getPixel(
                                    accepted.pixels.getWidth() / 2,
                                    accepted.pixels.getHeight() / 2)));
            accepted.pixels.recycle();
            LauncherAppsIconResolution.Selection ambiguous =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_authored_gradient_fixture"));
            assertNull("opaque foreground gradient is still not a silhouette", ambiguous.pixels);
            assertFalse(ambiguous.authoredCoverage);
            assertEquals("adaptive-opaque-foreground-ambiguous", ambiguous.quality);
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void vectorForegroundRendersDirectlyAtBoundedHighResolution() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            android.graphics.drawable.Drawable original =
                    resources.getDrawable(id(resources, "authored_ring_vector_fixture"));
            java.lang.reflect.Method copier =
                    LauncherAppsAdaptiveForeground.class.getDeclaredMethod(
                            "copyVector",
                            Resources.class,
                            android.graphics.drawable.Drawable.class);
            copier.setAccessible(true);
            android.graphics.drawable.Drawable owned =
                    (android.graphics.drawable.Drawable) copier.invoke(null, resources, original);
            assertNotNull(owned);
            assertNotSame(original, owned);
            assertNotSame(
                    "worker vector must not share mutable resource ConstantState",
                    original.getConstantState(),
                    owned.getConstantState());
            android.graphics.Rect originalBounds = new android.graphics.Rect(original.getBounds());
            owned.setBounds(0, 0, 1024, 1024);
            assertEquals(originalBounds, original.getBounds());

            LauncherAppsIconResolution.Selection result =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_authored_vector_fixture"));
            assertEquals("authored-adaptive-vector-alpha", result.quality);
            assertTrue(result.authoredCoverage);
            assertTrue(result.pixels.getWidth() > 512 && result.pixels.getWidth() <= 1024);
            assertTrue(result.pixels.getHeight() > 512 && result.pixels.getHeight() <= 1024);
            assertEquals(Bitmap.DENSITY_NONE, result.pixels.getDensity());
            assertEquals(
                    0,
                    Color.alpha(
                            result.pixels.getPixel(
                                    result.pixels.getWidth() / 2, result.pixels.getHeight() / 2)));
            assertTrue(partial(result.pixels) > 0);
            result.pixels.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void staticVectorGradientIsAcceptedWithoutMutatingTheSourceState() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            int resource = id(resources, "authored_static_gradient_vector_fixture");
            android.graphics.drawable.Drawable original = resources.getDrawable(resource);
            assertTrue(original instanceof android.graphics.drawable.VectorDrawable);
            assertTrue("Android 9 flags a referenced gradient as stateful", original.isStateful());
            int[] sourceState = {android.R.attr.state_pressed, android.R.attr.state_enabled};
            original.setState(sourceState);
            java.lang.reflect.Method copier =
                    LauncherAppsAdaptiveForeground.class.getDeclaredMethod(
                            "copyVector",
                            Resources.class,
                            android.graphics.drawable.Drawable.class);
            copier.setAccessible(true);
            android.graphics.drawable.Drawable owned =
                    (android.graphics.drawable.Drawable) copier.invoke(null, resources, original);
            assertNotNull(owned);
            assertNotSame(original, owned);
            assertArrayEquals(sourceState, original.getState());
            assertArrayEquals(new int[0], owned.getState());
            LauncherAppsIconResolution.Selection result =
                    LauncherAppsIconResolution.select(resources, resource);
            assertNotNull("a static gradient must not discard an authored vector", result.pixels);
            assertTrue(result.authoredCoverage);
            assertEquals(
                    0,
                    Color.alpha(
                            result.pixels.getPixel(
                                    result.pixels.getWidth() / 2, result.pixels.getHeight() / 2)));
            result.pixels.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void preparedMetalConsumesAuthoredCoverageWithoutAddingNativeFrame() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
        try {
            Resources resources = fixture.application.getResources();
            final LauncherAppsIconResolution.Selection selected =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_authored_alpha_fixture"));
            Bitmap frame = filled(20, 0xff303030),
                    surface = filled(20, 0xffeeeeee),
                    silhouette = filled(20, Color.WHITE);
            Bitmap glyph = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
            for (int y = 4; y < 16; y++)
                for (int x = 4; x < 16; x++) glyph.setPixel(x, y, Color.WHITE);
            LauncherAppsIconRenderPlan plan =
                    new LauncherAppsIconRenderPlan(
                            resources,
                            silhouette,
                            frame,
                            surface,
                            silhouette,
                            20,
                            20,
                            true,
                            "theme",
                            "density",
                            0,
                            glyph);
            LauncherAppsIconRenderPlan.Prepared result =
                    plan.prepare(
                            cache,
                            "adaptive-source",
                            new LauncherAppsIconRenderPlan.Source() {
                                @Override
                                public Bitmap load() {
                                    return selected.pixels;
                                }

                                @Override
                                public boolean authoredCoverage() {
                                    return selected.authoredCoverage;
                                }
                            },
                            new LauncherAppsIconCache.Publication() {
                                @Override
                                public boolean current() {
                                    return true;
                                }
                            });
            assertNotNull(result);
            Bitmap actual = result.getBitmap();
            assertEquals("native outer frame is omitted", 0, Color.alpha(actual.getPixel(0, 0)));
            assertEquals(
                    "author hole remains transparent", 0, Color.alpha(actual.getPixel(10, 10)));
            assertTrue(
                    "ring remains visible, alpha was not inverted",
                    Color.red(actual.getPixel(10, 5)) > 100);
            assertTrue(
                    "authored internal brightness detail must not become a flat white blob",
                    Math.abs(Color.red(actual.getPixel(6, 10)) - Color.red(actual.getPixel(14, 10)))
                            > 40);
            selected.pixels.recycle();
        } finally {
            cache.close();
            fixture.runtime.stop();
        }
    }

    @Test
    public void extractingAdaptiveMetalSourceDoesNotMutateOriginalColoredDrawable()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            int id = id(resources, "adaptive_authored_alpha_fixture");
            LauncherAppsIconRenderPlan[] plans = fixture.runtime.captureIconPlans();
            assertNotNull("complete current-theme stock material", plans);
            Bitmap before = plans[1].sourcePixels(resources.getDrawable(id));
            LauncherAppsIconResolution.Selection selected =
                    LauncherAppsIconResolution.select(resources, id);
            assertNotNull(selected.pixels);
            Bitmap after = plans[1].sourcePixels(resources.getDrawable(id));
            assertTrue("normal colored source remains byte-identical", before.sameAs(after));
            selected.pixels.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void onlySmallAuthoredRasterFillsEnvelopeWithoutNativeFrame() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
        try {
            Resources resources = fixture.application.getResources();
            final LauncherAppsIconResolution.Selection selected =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_authored_small_fixture"));
            assertTrue(selected.authoredCoverage);
            assertTrue(selected.pixels.getWidth() <= 16);
            Bitmap frame = filled(20, 0xff303030),
                    surface = filled(20, 0xffeeeeee),
                    silhouette = filled(20, Color.WHITE);
            LauncherAppsIconRenderPlan plan =
                    new LauncherAppsIconRenderPlan(
                            resources,
                            silhouette,
                            frame,
                            surface,
                            silhouette,
                            20,
                            20,
                            true,
                            "small-theme",
                            "density",
                            0,
                            silhouette);
            LauncherAppsIconRenderPlan.Prepared result =
                    plan.prepare(
                            cache,
                            "adaptive-small",
                            new LauncherAppsIconRenderPlan.Source() {
                                @Override
                                public Bitmap load() {
                                    return selected.pixels;
                                }

                                @Override
                                public boolean authoredCoverage() {
                                    return true;
                                }
                            },
                            new LauncherAppsIconCache.Publication() {
                                @Override
                                public boolean current() {
                                    return true;
                                }
                            });
            Bitmap actual = result.getBitmap();
            assertEquals(
                    "normalized symbol keeps the outer margin transparent",
                    0,
                    Color.alpha(actual.getPixel(0, 10)));
            assertTrue(
                    "the retained small ring is still visible",
                    Color.red(actual.getPixel(14, 10)) > 70);
            selected.pixels.recycle();
        } finally {
            cache.close();
            fixture.runtime.stop();
        }
    }

    @Test
    public void layeredOrDensityScaledSourceCannotSilentlyBecomeAuthoredRaw() {
        Resources resources = Resources.getSystem();
        Bitmap white = filled(20, Color.WHITE);
        LauncherAppsIconRenderPlan plan =
                new LauncherAppsIconRenderPlan(
                        resources,
                        white,
                        white,
                        white,
                        white,
                        20,
                        20,
                        true,
                        "badge-theme",
                        "density",
                        0,
                        white);
        android.graphics.drawable.LayerDrawable layered =
                new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[] {
                            new android.graphics.drawable.ColorDrawable(Color.RED)
                        });
        assertNull(
                "layer fallback must return to the original full icon loader",
                plan.metalSourcePixels(layered));
        Bitmap scaled = filled(16, Color.BLACK);
        scaled.setDensity(160);
        assertNull(
                "density-scaled raster cannot claim raw source quality",
                plan.metalSourcePixels(
                        new android.graphics.drawable.BitmapDrawable(resources, scaled)));
        scaled.setDensity(Bitmap.DENSITY_NONE);
        Bitmap raw =
                plan.metalSourcePixels(
                        new android.graphics.drawable.BitmapDrawable(resources, scaled));
        assertNotNull(raw);
        assertEquals(16, raw.getWidth());
        assertFalse("private copy must not own original source", raw == scaled);
        raw.recycle();
        assertFalse(scaled.isRecycled());
    }

    @Test
    public void declaredMonochromeWinsOverOpaqueGradientOnApi28AndKeepsColorSource()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            int icon = id(resources, "adaptive_monochrome_black_fixture");
            assertTrue(
                    "API28 original icon still inflates as adaptive",
                    resources.getDrawable(icon) instanceof AdaptiveIconDrawable);
            LauncherAppsIconRenderPlan[] plans = fixture.runtime.captureIconPlans();
            assertNotNull("complete current-theme stock material", plans);
            Bitmap before = plans[1].sourcePixels(resources.getDrawable(icon));
            LauncherAppsIconResolution.Selection selected =
                    LauncherAppsIconResolution.select(resources, icon);
            assertEquals("authored-adaptive-monochrome-raw-alpha", selected.quality);
            assertTrue(selected.authoredCoverage);
            assertNull(selected.rejectedMonochrome);
            assertTrue("largest declared monochrome variant wins", selected.pixels.getWidth() > 64);
            assertTrue("declared monochrome antialias remains", partial(selected.pixels) > 0);
            Bitmap after = plans[1].sourcePixels(resources.getDrawable(icon));
            assertTrue(
                    "right and Speedy Dash remain original colored adaptive", before.sameAs(after));
            boolean colored = false;
            for (int y = 0; y < before.getHeight(); y++)
                for (int x = 0; x < before.getWidth(); x++) {
                    int pixel = before.getPixel(x, y);
                    if (Color.alpha(pixel) > 0
                            && (Color.red(pixel) != Color.green(pixel)
                                    || Color.green(pixel) != Color.blue(pixel))) colored = true;
                }
            assertTrue("color source is actual gradient, not the monochrome layer", colored);
            selected.pixels.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void rejectedMonochromeFallsBackToValidatedForegroundWithReason() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            LauncherAppsIconResolution.Selection selected =
                    LauncherAppsIconResolution.select(
                            resources, id(resources, "adaptive_monochrome_invalid_fixture"));
            assertEquals("authored-adaptive-raw-alpha", selected.quality);
            assertEquals("adaptive-opaque-foreground-ambiguous", selected.rejectedMonochrome);
            assertTrue(selected.authoredCoverage);
            assertNotNull(selected.pixels);
            selected.pixels.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void blackAndWhiteDeclaredMonochromeRemainVisibleWithIdenticalCoverage()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
        try {
            Resources resources = fixture.application.getResources();
            Bitmap frame = filled(20, 0xff303030),
                    surface = filled(20, 0xffeeeeee),
                    silhouette = filled(20, Color.WHITE);
            Bitmap glyph = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
            for (int y = 3; y < 17; y++)
                for (int x = 3; x < 17; x++) glyph.setPixel(x, y, Color.WHITE);
            LauncherAppsIconRenderPlan plan =
                    new LauncherAppsIconRenderPlan(
                            resources,
                            silhouette,
                            frame,
                            surface,
                            silhouette,
                            20,
                            20,
                            true,
                            "mono-theme",
                            "density",
                            0,
                            glyph);
            Bitmap[] outputs = new Bitmap[2];
            int index = 0;
            for (String mode : new String[] {"black", "white"}) {
                final LauncherAppsIconResolution.Selection selected =
                        LauncherAppsIconResolution.select(
                                resources,
                                id(resources, "adaptive_monochrome_" + mode + "_fixture"));
                LauncherAppsIconRenderPlan.Prepared result =
                        plan.prepare(
                                cache,
                                "monochrome-" + mode,
                                new LauncherAppsIconRenderPlan.Source() {
                                    @Override
                                    public Bitmap load() {
                                        return selected.pixels;
                                    }

                                    @Override
                                    public boolean authoredCoverage() {
                                        return true;
                                    }
                                },
                                new LauncherAppsIconCache.Publication() {
                                    @Override
                                    public boolean current() {
                                        return true;
                                    }
                                });
                assertNotNull(result);
                outputs[index++] = result.getBitmap().copy(Bitmap.Config.ARGB_8888, false);
                boolean visible = false;
                for (int y = 0; y < 20; y++)
                    for (int x = 0; x < 20; x++)
                        if (Color.red(result.getBitmap().getPixel(x, y)) > 100) visible = true;
                assertTrue(
                        "constant " + mode + " must not disappear through normalization/inversion",
                        visible);
                selected.pixels.recycle();
            }
            for (int y = 0; y < 20; y++)
                for (int x = 0; x < 20; x++)
                    assertEquals(
                            "monochrome tone must not change the authored alpha coverage",
                            Color.alpha(outputs[0].getPixel(x, y)),
                            Color.alpha(outputs[1].getPixel(x, y)));
        } finally {
            cache.close();
            fixture.runtime.stop();
        }
    }

    @Test
    public void realFmplayMonochromeKeepsEveryAuthoredAlphaAndHole() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Resources resources = fixture.application.getResources();
            int resource = id(resources, "fmplay_monochrome_fixture");
            Bitmap original = LauncherAppsIconResolution.selectRaster(resources, resource).pixels;
            assertNotNull(original);
            android.graphics.Rect bounds =
                    new android.graphics.Rect(original.getWidth(), original.getHeight(), 0, 0);
            for (int y = 0; y < original.getHeight(); y++)
                for (int x = 0; x < original.getWidth(); x++)
                    if (Color.alpha(original.getPixel(x, y)) > 0) bounds.union(x, y, x + 1, y + 1);
            Bitmap expected =
                    Bitmap.createBitmap(
                            original, bounds.left, bounds.top, bounds.width(), bounds.height());
            LauncherAppsIconResolution.Selection selected =
                    LauncherAppsAdaptiveForeground.coverage(
                            original.copy(Bitmap.Config.ARGB_8888, false),
                            "authored-adaptive-monochrome-raw");
            assertTrue(selected.authoredCoverage);
            assertEquals("authored-adaptive-monochrome-raw-alpha", selected.quality);
            assertTrue(
                    "real authored pixels must not be re-matted or gradient-stripped",
                    expected.sameAs(selected.pixels));
            assertTrue("partial author coverage remains", partial(selected.pixels) > 0);
            Bitmap before =
                    LauncherAppsFramelessIconTest.render(
                            expected, true, true, LauncherAppsFramelessIconTest.material(false));
            Bitmap after =
                    LauncherAppsFramelessIconTest.render(
                            selected.pixels,
                            true,
                            true,
                            LauncherAppsFramelessIconTest.material(false));
            assertTrue(
                    "existing FMPlay metal output remains pixel-identical", before.sameAs(after));
            selected.pixels.recycle();
            expected.recycle();
            original.recycle();
            before.recycle();
            after.recycle();
        } finally {
            fixture.runtime.stop();
        }
    }

    private static int id(Resources resources, String name) {
        int id = resources.getIdentifier(name, "drawable", "com.qinggan.app.launcher");
        assertTrue(name, id != 0);
        return id;
    }

    private static Bitmap filled(int size, int color) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        return bitmap;
    }

    private static int partial(Bitmap bitmap) {
        int count = 0;
        for (int y = 0; y < bitmap.getHeight(); y++)
            for (int x = 0; x < bitmap.getWidth(); x++) {
                int alpha = bitmap.getPixel(x, y) >>> 24;
                if (alpha > 0 && alpha < 255) count++;
            }
        return count;
    }
}
