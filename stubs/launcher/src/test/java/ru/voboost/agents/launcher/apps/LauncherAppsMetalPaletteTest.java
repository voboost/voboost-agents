package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import java.lang.reflect.Method;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Fixed material, source coverage and cache behavior are independent of live stock colors. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsMetalPaletteTest {
    @Test
    public void fixedBodyConstantsEqualRetained219AtlasStatistics() {
        assertEquals(61, LauncherAppsStockMetalPalette.LOW, 0);
        assertEquals(93, LauncherAppsStockMetalPalette.MIDDLE, 0);
        assertEquals(179, LauncherAppsStockMetalPalette.HIGH, 0);
        assertEquals(109, LauncherAppsStockMetalPalette.FLAT, 0);
        assertArrayEquals(new double[] {102, 119, 138}, LauncherAppsStockMetalPalette.BODY[0], 0);
        assertArrayEquals(
                new double[] {85.5, 100, 118.5}, LauncherAppsStockMetalPalette.BODY[1], 0);
        assertArrayEquals(new double[] {69, 81, 99}, LauncherAppsStockMetalPalette.BODY[3], 0);
        assertArrayEquals(new double[] {242, 244, 246}, LauncherAppsStockMetalPalette.GLINT, 0);
    }

    @Test
    public void generatedGamutHas64ColorsAnd256FixedTones() {
        assertEquals(64, LauncherAppsStockMetalPalette.COLORS.length);
        assertEquals(256, LauncherAppsStockMetalPalette.TONES.length);
        assertEquals(0xff000000, LauncherAppsStockMetalPalette.TONES[0]);
        assertEquals(0xffffffff, LauncherAppsStockMetalPalette.TONES[255]);
    }

    @Test
    public void fixedTintRetainsBrightnessAndAlpha() {
        for (int y = 0; y < 256; y++) {
            int pixel = LauncherAppsMetalPalette.tint(Color.argb(128, y, y, y));
            assertEquals(128, Color.alpha(pixel));
            assertEquals(y, luma(pixel), .6);
        }
    }

    @Test
    public void fixedBodyRemainsColdAndBrightSilverLessChromatic() {
        int body = LauncherAppsMetalPalette.tint(Color.argb(128, 90, 90, 90));
        int silver = LauncherAppsMetalPalette.tint(Color.argb(128, 220, 220, 220));
        int bodyChroma = Color.blue(body) - Color.red(body);
        assertTrue(bodyChroma >= 35 && bodyChroma <= 43);
        assertTrue(Color.blue(silver) - Color.red(silver) <= 12);
    }

    @Test
    public void runtimeMaterialPixelsCannotChangeBodyGlintOrCoverage() throws Exception {
        Bitmap a = solid(64, Color.WHITE), b = solid(64, Color.WHITE);
        a.setPixel(32, 32, Color.TRANSPARENT);
        b.setPixel(32, 32, Color.TRANSPARENT);
        apply(a, solid(32, Color.RED));
        apply(b, solid(32, Color.BLUE));
        assertTrue(a.sameAs(b));
        assertEquals(0, Color.alpha(a.getPixel(32, 32)));
    }

    @Test
    public void runtimeHasNoStockPaletteCaptureOrCacheState() {
        for (Method method : LauncherAppsMetalPalette.class.getDeclaredMethods())
            assertNotEquals("capture", method.getName());
        for (Method method : LauncherAppsRuntime.class.getDeclaredMethods())
            assertNotEquals("stockMaterial", method.getName());
        for (java.lang.reflect.Field field : LauncherAppsRuntime.class.getDeclaredFields())
            assertFalse(field.getName().startsWith("materialCache"));
    }

    @Test
    public void materialPixelsAndThemeLabelsDoNotInvalidateFixedMaterialKey() throws Throwable {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
        LauncherAppsIconCache.Publication current =
                new LauncherAppsIconCache.Publication() {
                    public boolean current() {
                        return true;
                    }
                };
        LauncherAppsIconRenderPlan.Source source =
                new LauncherAppsIconRenderPlan.Source() {
                    public Bitmap load() {
                        return solid(32, Color.WHITE);
                    }

                    public boolean authoredCoverage() {
                        return true;
                    }
                };
        LauncherAppsIconRenderPlan.Prepared a =
                plan(resources, "first", solid(32, Color.RED))
                        .prepare(cache, "app", source, current);
        LauncherAppsIconRenderPlan.Prepared b =
                plan(resources, "second", solid(32, Color.BLUE))
                        .prepare(cache, "app", source, current);
        assertEquals(a.cacheKey, b.cacheKey);
        assertEquals("memory", b.cacheSource);
        assertTrue(a.getBitmap().sameAs(b.getBitmap()));
        cache.close();
    }

    @Test
    public void unrelatedBrokenStockBeanCannotBlockNativeGeometry() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture f =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            com.qinggan.launcher.base.bean.AppBean broken =
                    new com.qinggan.launcher.base.bean.AppBean(1000, android.R.string.ok, null);
            broken.setSubType("stock.invalid");
            com.qinggan.launcher.base.allapp.AllAppDataManager.getAllApps(0).add(broken);
            Method method =
                    LauncherAppsRuntime.class.getDeclaredMethod("nativeIconStyle", boolean.class);
            method.setAccessible(true);
            assertNotNull(method.invoke(f.runtime, true));
        } finally {
            f.runtime.stop();
        }
    }

    @Test
    public void shadedAndSilverRegionsHaveLessChromaAtTheSameBrightness() {
        int p = Color.argb(128, 80, 80, 80);
        int body = LauncherAppsMetalPalette.tint(p, 0, 0);
        int shadow = LauncherAppsMetalPalette.tint(p, 1, 0);
        int silver = LauncherAppsMetalPalette.tint(p, 0, 1);
        assertTrue(Color.blue(body) - Color.red(body) >= 36);
        assertTrue(
                (Color.blue(body) - Color.red(body)) - (Color.blue(shadow) - Color.red(shadow))
                        >= 7);
        assertTrue(
                (Color.blue(body) - Color.red(body)) - (Color.blue(silver) - Color.red(silver))
                        >= 7);
        assertEquals(luma(body), luma(shadow), .6);
        assertEquals(luma(body), luma(silver), .6);
        assertEquals(128, Color.alpha(shadow));
        assertEquals(128, Color.alpha(silver));
    }

    @Test
    public void regionalWeightsPreserveEveryBrightnessAndAlpha() {
        for (int y = 0; y < 256; y++)
            for (double shadow : new double[] {0, .5, 1})
                for (double highlight : new double[] {0, .5, 1}) {
                    int pixel =
                            LauncherAppsMetalPalette.tint(
                                    Color.argb(230, y, y, y), shadow, highlight);
                    assertEquals(230, Color.alpha(pixel));
                    assertEquals(y, luma(pixel), .6);
                }
    }

    private static LauncherAppsIconRenderPlan plan(
            Resources resources, String theme, Bitmap ignored) {
        Bitmap body = solid(32, Color.WHITE);
        return new LauncherAppsIconRenderPlan(
                resources, body, body, body, body, 32, 32, true, theme, "density", 0, body,
                ignored);
    }

    private static Bitmap solid(int size, int color) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        b.eraseColor(color);
        return b;
    }

    private static double luma(int p) {
        return .2126 * Color.red(p) + .7152 * Color.green(p) + .0722 * Color.blue(p);
    }

    private static void apply(Bitmap source, Bitmap ignored) throws Exception {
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
                null, source, ignored, new Rect(0, 0, 64, 64), new Rect(0, 0, 32, 32), ignored);
    }
}
