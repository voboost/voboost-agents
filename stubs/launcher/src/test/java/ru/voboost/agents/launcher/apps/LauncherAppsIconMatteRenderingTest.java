package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsIconMatteRenderingTest {
    @Test
    public void matteUsesGlyphExtentWithoutFrameAndKeepsHoleAndAntialias() {
        Bitmap original = source();
        for (int y = 9; y < 11; y++)
            for (int x = 9; x < 11; x++) original.setPixel(x, y, Color.WHITE);
        original.setPixel(6, 8, 0xffbfbfbf);
        Bitmap unchanged = original.copy(Bitmap.Config.ARGB_8888, false);
        Bitmap glyph = glyph(4, 4, 16, 16);
        Bitmap actual = render(original, true, glyph);
        assertEquals("source pixels must remain untouched", true, original.sameAs(unchanged));
        assertEquals("successful matte has no frame", 0, Color.alpha(actual.getPixel(0, 0)));
        assertEquals("hole remains transparent", 0, Color.alpha(actual.getPixel(10, 10)));
        assertTrue(
                "white alpha silhouette must not be inverted into nothing",
                Color.red(actual.getPixel(7, 8)) > 0);
        assertEquals(
                "glyph does not become a full white-background tile", 0, actual.getPixel(0, 10));
        boolean partialCoverage = false;
        for (int y = 0; y < actual.getHeight(); y++)
            for (int x = 0; x < actual.getWidth(); x++) {
                int alpha = Color.alpha(actual.getPixel(x, y));
                if (alpha > 0 && alpha < 255) partialCoverage = true;
            }
        assertTrue("AA boundary retains partial coverage after resizing", partialCoverage);
    }

    @Test
    public void coloredScreensDoNotRemoveBackgroundOrDependOnMusic() {
        Bitmap source = source();
        Bitmap small = render(source, false, glyph(4, 4, 16, 16));
        Bitmap large = render(source, false, glyph(1, 1, 19, 19));
        assertTrue("right and Speedy Dash ignore metal glyph metric", small.sameAs(large));
        assertEquals(Color.WHITE, small.getPixel(1, 1));
        assertEquals(Color.BLACK, small.getPixel(10, 10));
    }

    @Test
    public void missingMetricOrAmbiguousArtworkRetainsPreviousMetalPath() {
        Bitmap source = source();
        for (int y = 6; y < 14; y++)
            for (int x = 6; x < 14; x++)
                source.setPixel(
                        x, y, Color.rgb((37 * x) % 256, (53 * y) % 256, (31 * (x + y)) % 256));
        Bitmap noMetric = render(source, true, null);
        Bitmap withMetric = render(source, true, glyph(4, 4, 16, 16));
        assertTrue(
                "complex textured artwork falls back without guessing a silhouette",
                noMetric.sameAs(withMetric));
        Bitmap transparent = source();
        transparent.setPixel(0, 0, Color.TRANSPARENT);
        assertEquals(
                "uniform field with an alpha corner can still be safely separated",
                0,
                Color.alpha(render(transparent, true, glyph(4, 4, 16, 16)).getPixel(0, 0)));
    }

    @Test
    public void changingGlyphExtentKeepsTheSameNormalizedFramelessEnvelope() {
        Bitmap figure = source();
        figure.setPixel(7, 8, 0xffbfbfbf);
        Bitmap small = render(figure, true, glyph(8, 8, 12, 12));
        Bitmap large = render(figure, true, glyph(2, 2, 18, 18));
        assertTrue(
                "standalone envelope no longer uses the old glyph-size metric",
                small.sameAs(large));
        Rect foreground = new Rect();
        boolean partial = false;
        for (int y = 0; y < small.getHeight(); y++)
            for (int x = 0; x < small.getWidth(); x++) {
                int alpha = Color.alpha(small.getPixel(x, y));
                if (alpha > 0) foreground.union(x, y, x + 1, y + 1);
                if (alpha > 0 && alpha < 255) partial = true;
            }
        assertTrue("small source fills standalone width", foreground.width() >= 15 && foreground.width() <= 18);
        assertTrue("small source fills standalone height", foreground.height() >= 15 && foreground.height() <= 18);
        assertFalse("the actual silhouette remains present", foreground.isEmpty());
        assertEquals("outside stays transparent", 0, Color.alpha(small.getPixel(0, 0)));
        assertTrue("resampling retains partial edge coverage", partial);
    }

    @Test
    public void realNativeResourcesOmitFrameAndFillStandaloneEnvelope() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture();
        try {
            Resources resources = fixture.application.getResources();
            Drawable frame = resource(resources, "folder_hotseat");
            Drawable surface = resource(resources, "ic_app_cloudapp_main");
            Drawable silhouette = resource(resources, "ic_app_cloudapp");
            Drawable music = resource(resources, "all_app_music");
            Bitmap musicPixels = renderDrawable(music, 150);
            Rect musicCore = new Rect(150, 150, 0, 0);
            for (int y = 0; y < 150; y++)
                for (int x = 0; x < 150; x++)
                    if (Color.alpha(musicPixels.getPixel(x, y)) >= 64)
                        musicCore.union(x, y, x + 1, y + 1);
            Bitmap input = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
            input.setDensity(Bitmap.DENSITY_NONE);
            input.eraseColor(Color.WHITE);
            for (int y = 50; y < 100; y++)
                for (int x = 50; x < 100; x++) input.setPixel(x, y, Color.BLACK);
            LauncherAppsIconDrawable drawable =
                    new LauncherAppsIconDrawable(
                            new BitmapDrawable(resources, input),
                            silhouette,
                            true,
                            new LauncherAppsIconDrawable.NativeStyle(
                                    frame, surface, silhouette, music));
            Bitmap output = renderDrawable(drawable, 150);
            Bitmap nativeFrame = renderDrawable(frame, 150);
            Rect observed = new Rect(150, 150, 0, 0);
            for (int y = 0; y < 150; y++)
                for (int x = 0; x < 150; x++)
                    if (Color.alpha(output.getPixel(x, y)) > 0) observed.union(x, y, x + 1, y + 1);
            assertFalse("matte symbol exists with real native artwork", observed.isEmpty());
            Rect tolerance = new Rect(musicCore);
            tolerance.inset(-1, -1);
            assertTrue(
                    "visible symbol follows Music core, not the native frame",
                    tolerance.contains(observed));
            assertTrue(
                    "50px source fills the 120px standalone envelope",
                    observed.width() >= 118 && observed.width() <= 122
                            && observed.height() >= 118 && observed.height() <= 122);
            assertEquals("outer native rim is omitted", 0, Color.alpha(output.getPixel(75, 0)));
            drawable.release();
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void retainedFieldNeverInvertsBrightArtwork() throws Exception {
        Bitmap source = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        source.eraseColor(Color.WHITE);
        source.setPixel(10, 10, Color.BLACK);
        Bitmap frame = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        frame.eraseColor(0xff303030);
        Bitmap surface = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        surface.eraseColor(0xffdddddd);
        java.lang.reflect.Method transform =
                LauncherAppsIconDrawable.class.getDeclaredMethod(
                        "nativeSteel", Bitmap.class, Bitmap.class, Bitmap.class);
        transform.setAccessible(true);
        transform.invoke(null, source, frame, surface);
        assertTrue(
                "bright field remains brighter than its dark detail",
                Color.red(source.getPixel(9, 10)) > Color.red(source.getPixel(10, 10)));
        assertEquals("opaque coverage stays opaque", 255, Color.alpha(source.getPixel(10, 10)));
        source.recycle();
        frame.recycle();
        surface.recycle();
    }

    private static Drawable resource(Resources resources, String name) {
        int id = resources.getIdentifier(name, "drawable", "com.qinggan.app.launcher");
        assertTrue(name, id != 0);
        return resources.getDrawable(id);
    }

    private static Bitmap renderDrawable(Drawable drawable, int size) {
        drawable.setBounds(0, 0, size, size);
        Bitmap pixels = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        drawable.draw(new Canvas(pixels));
        return pixels;
    }

    @Test
    public void resolutionSelectionUsesLargestRawVariantWithoutDensityUpscaling() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture();
        try {
            Resources resources = fixture.application.getResources();
            int id =
                    resources.getIdentifier(
                            "resolution_matte_fixture", "drawable", "com.qinggan.app.launcher");
            Bitmap selected = LauncherAppsIconResolution.load(resources, id);
            assertNotNull(selected);
            assertEquals(128, selected.getWidth());
            assertEquals(128, selected.getHeight());
            assertEquals(Bitmap.DENSITY_NONE, selected.getDensity());
            selected.recycle();
            for (String name : new String[] {"matte_vector_fixture", "matte_adaptive_fixture"}) {
                int layered = resources.getIdentifier(name, "drawable", "com.qinggan.app.launcher");
                assertNotNull(resources.getDrawable(layered));
                LauncherAppsIconResolution.Selection fallback =
                        LauncherAppsIconResolution.select(resources, layered);
                assertNull("XML must not silently flatten into a small raster", fallback.pixels);
                assertEquals("adaptive-opaque-foreground-ambiguous", fallback.quality);
            }

        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void onlySmallRawRasterIsVerifiedThenRemattedAtLargerScale() {
        Bitmap small = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        small.setDensity(Bitmap.DENSITY_NONE);
        small.eraseColor(Color.WHITE);
        for (int y = 6; y < 10; y++) for (int x = 6; x < 10; x++) small.setPixel(x, y, Color.BLACK);
        Bitmap actual = render(small, true, glyph(4, 4, 16, 16));
        assertEquals("normalized symbol has no surrounding tile", 0, actual.getPixel(0, 10));
        assertEquals(255, Color.alpha(actual.getPixel(4, 10)));
        assertTrue(Color.red(actual.getPixel(9, 10)) > 0);
    }

    @Test
    public void glyphResourceChangesInvalidateOnlyMetalStyleIdentity() throws Throwable {
        java.lang.reflect.Field identity =
                LauncherAppsIconRenderPlan.class.getDeclaredField("identity");
        identity.setAccessible(true);
        Resources resources = Resources.getSystem();
        Bitmap reference = glyph(0, 0, 20, 20);
        for (boolean steel : new boolean[] {true, false}) {
            LauncherAppsIconRenderPlan first =
                    new LauncherAppsIconRenderPlan(
                            resources,
                            reference,
                            reference,
                            reference,
                            reference,
                            20,
                            20,
                            steel,
                            "theme",
                            "density",
                            steel ? 0 : 1,
                            glyph(4, 4, 16, 16));
            LauncherAppsIconRenderPlan second =
                    new LauncherAppsIconRenderPlan(
                            resources,
                            reference,
                            reference,
                            reference,
                            reference,
                            20,
                            20,
                            steel,
                            "theme",
                            "density",
                            steel ? 0 : 1,
                            glyph(6, 6, 14, 14));
            if (steel) assertNotEquals(identity.get(first), identity.get(second));
            else assertEquals(identity.get(first), identity.get(second));
        }
    }

    @Test
    public void coloredWrapperDoesNotAdoptMetalMetricStateOrCallbacks() throws Throwable {
        Drawable metric =
                new ColorDrawable(Color.WHITE) {
                    @Override
                    public ConstantState getConstantState() {
                        return null;
                    }

                    @Override
                    public boolean isStateful() {
                        return true;
                    }
                };
        LauncherAppsIconDrawable wrapper =
                new LauncherAppsIconDrawable(
                        new ColorDrawable(Color.RED),
                        new ColorDrawable(Color.WHITE),
                        false,
                        new LauncherAppsIconDrawable.NativeStyle(
                                new ColorDrawable(Color.GRAY),
                                new ColorDrawable(Color.WHITE),
                                new ColorDrawable(Color.WHITE),
                                metric));
        assertFalse("color must not inherit Music state", wrapper.isStateful());
        assertNull("color must not register a Music callback", metric.getCallback());
        java.lang.reflect.Field glyph = LauncherAppsIconDrawable.class.getDeclaredField("glyph");
        glyph.setAccessible(true);
        assertNull(glyph.get(wrapper));
        java.lang.reflect.Field cacheable =
                LauncherAppsIconDrawable.class.getDeclaredField("cacheable");
        cacheable.setAccessible(true);
        assertTrue("Music cannot disable color caching", cacheable.getBoolean(wrapper));
        wrapper.release();
    }

    private static Bitmap source() {
        Bitmap bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        bitmap.setDensity(Bitmap.DENSITY_NONE);
        bitmap.eraseColor(Color.WHITE);
        for (int y = 7; y < 13; y++)
            for (int x = 7; x < 13; x++) bitmap.setPixel(x, y, Color.BLACK);
        return bitmap;
    }

    private static Bitmap glyph(int left, int top, int right, int bottom) {
        Bitmap bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        for (int y = top; y < bottom; y++)
            for (int x = left; x < right; x++) bitmap.setPixel(x, y, Color.WHITE);
        return bitmap;
    }

    private static Bitmap render(Bitmap source, boolean metal, Bitmap glyph) {
        Resources resources = Resources.getSystem();
        LauncherAppsIconDrawable drawable =
                new LauncherAppsIconDrawable(
                        new BitmapDrawable(resources, source),
                        new ColorDrawable(0xffeeeeee),
                        metal,
                        new LauncherAppsIconDrawable.NativeStyle(
                                new ColorDrawable(0xff303030),
                                new ColorDrawable(0xffeeeeee),
                                new ColorDrawable(Color.WHITE),
                                glyph == null ? null : new BitmapDrawable(resources, glyph)));
        drawable.setBounds(0, 0, 20, 20);
        Bitmap output = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        drawable.draw(new Canvas(output));
        drawable.release();
        return output;
    }
}
