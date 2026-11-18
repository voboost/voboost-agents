package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = LauncherAppsIconRenderPlanTest.LogShadow.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsIconRenderPlanTest {
    @Test
    public void separateLayerPolicyInvalidatesMetalV46WithoutChangingColorIdentity()
            throws Exception {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        Bitmap frame = resource("folder_hotseat"), surface = resource("ic_app_cloudapp_main"),
                silhouette = resource("ic_app_cloudapp");
        for (boolean steel : new boolean[] {true, false}) {
            LauncherAppsIconRenderPlan plan = new LauncherAppsIconRenderPlan(resources,
                    frame, frame, surface, silhouette, 150, 150, steel, "theme", "density");
            java.lang.reflect.Method fingerprint = LauncherAppsIconRenderPlan.class
                    .getDeclaredMethod("fingerprint", Bitmap.class);
            fingerprint.setAccessible(true);
            java.lang.reflect.Method mask = LauncherAppsIconRenderPlan.class
                    .getDeclaredMethod("colorMaskFingerprint");
            mask.setAccessible(true);
            String previous = LauncherAppsIconCache.key("150x150",
                    String.valueOf(ru.voboost.agents.AgentEntry.codeGenerationId()),
                    steel ? "metal-stock-fixed-material-v46" : "color",
                    (String) fingerprint.invoke(null, new Object[] {null}),
                    (String) fingerprint.invoke(null, steel ? frame : null),
                    (String) fingerprint.invoke(null, steel ? surface : null),
                    steel ? "no-color-mask" : (String) mask.invoke(plan),
                    (String) fingerprint.invoke(null, new Object[] {null}),
                    steel ? LauncherAppsStockMetalPalette.VERSION
                            : (String) fingerprint.invoke(null, new Object[] {null}));
            java.lang.reflect.Field identity = LauncherAppsIconRenderPlan.class
                    .getDeclaredField("identity");
            identity.setAccessible(true);
            if (steel) assertNotEquals("old framed metal must not survive", previous, identity.get(plan));
            else assertEquals("colored source policy remains compatible", previous, identity.get(plan));
        }
        frame.recycle();
        surface.recycle();
        silhouette.recycle();
    }

    private static Bitmap material(LauncherAppsIconRenderPlan plan) throws Exception {
        java.lang.reflect.Field field = LauncherAppsIconRenderPlan.class.getDeclaredField("material");
        field.setAccessible(true);
        return (Bitmap) field.get(plan);
    }

    @Test
    public void nativeMaterialRestoresBodyLevelsOnceAndKeepsExactCoverageAndRim() throws Exception {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        Bitmap frame = resource("folder_hotseat");
        LauncherAppsIconRenderPlan plan = new LauncherAppsIconRenderPlan(resources, frame, frame,
                resource("ic_app_cloudapp_main"), resource("ic_app_cloudapp"), 150, 150,
                true, "native", "160");
        Bitmap prepared = material(plan);
        assertFalse("shared material is immutable", prepared.isMutable());
        java.lang.reflect.Method styleMethod = LauncherAppsIconRenderPlan.class.getDeclaredMethod("nativeStyle");
        styleMethod.setAccessible(true);
        LauncherAppsIconDrawable.NativeStyle first = (LauncherAppsIconDrawable.NativeStyle) styleMethod.invoke(plan);
        LauncherAppsIconDrawable.NativeStyle second = (LauncherAppsIconDrawable.NativeStyle) styleMethod.invoke(plan);
        assertSame(prepared, first.material);
        assertSame(first.material, second.material);
        int originalPairs = 0, preparedPairs = 0;
        for (int y = 36; y < 111; y++) {
            if (frame.getPixel(40, y) == frame.getPixel(40, y - 1)) originalPairs++;
            if (prepared.getPixel(40, y) == prepared.getPixel(40, y - 1)) preparedPairs++;
        }
        assertTrue("quantized native body has fewer long plateaus", preparedPairs < originalPairs / 2);
        Bitmap source = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        source.eraseColor(0xff000000);
        LauncherAppsIconDrawable baseline = new LauncherAppsIconDrawable(
                new BitmapDrawable(resources, source), new BitmapDrawable(resources, frame), true,
                new LauncherAppsIconDrawable.NativeStyle(new BitmapDrawable(resources, frame),
                        new BitmapDrawable(resources, resource("ic_app_cloudapp_main")),
                        new BitmapDrawable(resources, resource("ic_app_cloudapp"))));
        Bitmap before = raster(baseline);
        Bitmap after = raster(plan.dynamic(new BitmapDrawable(resources, source)));
        for (int y = 0; y < 150; y++)
            for (int x = 0; x < 150; x++)
                assertEquals("material cannot alter final corner coverage", before.getPixel(x, y) >>> 24,
                        after.getPixel(x, y) >>> 24);
        assertEquals("top contour remains exact", frame.getPixel(75, 25) & 0xffffff, prepared.getPixel(75, 25) & 0xffffff);
        assertEquals("left contour remains exact", frame.getPixel(25, 75) & 0xffffff, prepared.getPixel(25, 75) & 0xffffff);
    }

    @Test
    public void upperMaterialMatchesTheNativeSurfaceAcrossAnAreaInsteadOfOnePixel() throws Exception {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        Bitmap frame = resource("folder_hotseat"), surface = resource("ic_app_cloudapp_main");
        LauncherAppsIconRenderPlan plan = new LauncherAppsIconRenderPlan(resources, frame, frame,
                surface, resource("ic_app_cloudapp"), 150, 150, true, "native", "160");
        Bitmap result = material(plan);
        double oldError = 0, newError = 0;
        for (int y = 34; y < 39; y++)
            for (int x = 40; x < 108; x++) {
                int sx = (int) Math.round(26 + (x - 24 + .5) * 99 / 101 - .5);
                int sy = (int) Math.round(26 + (y - 24 + .5) * 99 / 101 - .5);
                double expected = light(surface.getPixel(sx, sy));
                oldError += Math.abs(light(frame.getPixel(x, y)) - expected);
                newError += Math.abs(light(result.getPixel(x, y)) - expected);
            }
        assertTrue("2D upper field approaches its native reference", newError < oldError * .6);
    }

    private static double light(int color) {
        return .2126 * ((color >>> 16) & 255) + .7152 * ((color >>> 8) & 255) + .0722 * (color & 255);
    }

    @Test
    public void bothVariantsMatchExistingProductionRendererAndPersistAcrossInstances()
            throws Throwable {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        Bitmap icon = resource("fmplay_legacy_fixture");
        Bitmap reference = resource("folder_hotseat");
        Bitmap frame = resource("folder_hotseat");
        Bitmap surface = resource("ic_app_cloudapp_main");
        Bitmap silhouette = resource("ic_app_cloudapp");
        File directory = Files.createTempDirectory(scratch(), "plan-").toFile();
        final AtomicInteger loads = new AtomicInteger();
        LauncherAppsIconCache.Publication current =
                new LauncherAppsIconCache.Publication() {
                    @Override
                    public boolean current() {
                        return true;
                    }
                };
        for (boolean steel : new boolean[] {true, false}) {
            LauncherAppsIconRenderPlan plan =
                    new LauncherAppsIconRenderPlan(
                            resources,
                            reference,
                            frame,
                            surface,
                            silhouette,
                            150,
                            150,
                            steel,
                            "real-themed-reference-v1",
                            "160");
            LauncherAppsIconCache first = new LauncherAppsIconCache(directory);
            LauncherAppsIconRenderPlan.Prepared prepared =
                    plan.prepare(
                            first,
                            "pkg/component/version/update/icon",
                            new LauncherAppsIconRenderPlan.Source() {
                                @Override
                                public Bitmap load() {
                                    loads.incrementAndGet();
                                    return icon;
                                }
                            },
                            current);
            LauncherAppsIconDrawable old =
                    new LauncherAppsIconDrawable(
                            new BitmapDrawable(resources, icon),
                            new BitmapDrawable(resources, reference),
                            steel,
                            new LauncherAppsIconDrawable.NativeStyle(
                                    new BitmapDrawable(resources, frame),
                                    new BitmapDrawable(resources, surface),
                                    new BitmapDrawable(resources, silhouette), null, material(plan)));
            assertTrue(raster(old).sameAs(raster(prepared)));
            assertEquals("render", prepared.cacheSource);
            assertTrue(prepared.cacheKey.matches("[0-9a-f]{64}"));
            assertNotEquals(prepared.sourceIdentity, prepared.styleIdentity);
            first.close();
            LauncherAppsIconCache second = new LauncherAppsIconCache(directory);
            LauncherAppsIconRenderPlan.Prepared warm =
                    plan.prepare(
                            second,
                            "pkg/component/version/update/icon",
                            new LauncherAppsIconRenderPlan.Source() {
                                @Override
                                public Bitmap load() {
                                    fail("warm disk hit must not load source icon");
                                    return null;
                                }
                            },
                            current);
            assertTrue(raster(prepared).sameAs(raster(warm)));
            assertEquals("disk", warm.cacheSource);
            assertEquals(prepared.cacheKey, warm.cacheKey);
            assertEquals(prepared.sourceIdentity, warm.sourceIdentity);
            assertEquals(prepared.styleIdentity, warm.styleIdentity);
            LogShadow.rows.clear();
            LauncherAppsIconRenderPlan.Prepared bound =
                    warm.bound(resources, "fixture.package", 42, steel ? 0 : 1);
            raster(bound);
            raster(bound);
            assertEquals("one actual first draw", 1, LogShadow.rows.size());
            org.json.JSONObject fields = LogShadow.rows.get(0).getJSONObject("fields");
            assertEquals("icon.draw", LogShadow.rows.get(0).getString("event"));
            assertEquals("fixture.package", fields.getString("package_name"));
            assertEquals(42, fields.getLong("generation"));
            assertEquals(steel ? 0 : 1, fields.getInt("screen"));
            assertEquals(warm.cacheKey, fields.getString("cache_key"));
            assertEquals("disk", fields.getString("cache_source"));
            assertEquals(LauncherAppsIconProcess.BOOT_ID, fields.getString("boot_id"));
            assertEquals(
                    LauncherAppsIconProcess.START_TICKS, fields.getString("process_start_ticks"));
            assertFalse(LogShadow.rows.get(0).optBoolean("truncated"));
            assertEquals(warm.sourceIdentity, fields.getString("source_identity"));
            assertEquals(warm.styleIdentity, fields.getString("style_identity"));
            second.close();
            old.release();
        }
        assertEquals(2, loads.get());
    }

    @Test
    public void emptySourceCannotPublishOnlyTheDecorativeNativeFrame() throws Throwable {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        LauncherAppsIconRenderPlan plan =
                new LauncherAppsIconRenderPlan(
                        resources,
                        resource("folder_hotseat"),
                        resource("folder_hotseat"),
                        resource("ic_app_cloudapp_main"),
                        resource("ic_app_cloudapp"),
                        150,
                        150,
                        true,
                        "theme",
                        "density");
        File root = Files.createTempDirectory(scratch(), "empty-").toFile();
        LauncherAppsIconCache cache = new LauncherAppsIconCache(root);
        try {
            plan.prepare(
                    cache,
                    "pkg/icon",
                    new LauncherAppsIconRenderPlan.Source() {
                        @Override
                        public Bitmap load() {
                            return Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
                        }
                    },
                    new LauncherAppsIconCache.Publication() {
                        @Override
                        public boolean current() {
                            return true;
                        }
                    });
            fail("empty application pixels must be rejected before applying the native frame");
        } catch (IllegalStateException expected) {
            assertEquals("icon-source-unavailable", expected.getMessage());
        }
        assertEquals(0, new File(root, "icons").listFiles().length);
        cache.close();
    }

    @Test
    public void sourceAndStyleInvalidationProduceNewReceiptAndPixels() throws Throwable {
        assertEquals("unknown", LauncherAppsIconProcess.bootIdentity(null));
        assertEquals("unknown", LauncherAppsIconProcess.bootIdentity("unavailable"));
        assertEquals("unknown", LauncherAppsIconProcess.bootIdentity("123"));
        assertEquals(
                "00000000-0000-0000-0000-000000000000",
                LauncherAppsIconProcess.bootIdentity("00000000-0000-0000-0000-000000000000\n"));
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
        LauncherAppsIconCache.Publication current =
                new LauncherAppsIconCache.Publication() {
                    @Override
                    public boolean current() {
                        return true;
                    }
                };
        LauncherAppsIconRenderPlan.Source source =
                new LauncherAppsIconRenderPlan.Source() {
                    @Override
                    public Bitmap load() {
                        return resource("fmplay_legacy_fixture");
                    }
                };
        LauncherAppsIconRenderPlan first =
                new LauncherAppsIconRenderPlan(
                        resources,
                        resource("folder_hotseat"),
                        resource("folder_hotseat"),
                        resource("ic_app_cloudapp_main"),
                        resource("ic_app_cloudapp"),
                        150,
                        150,
                        true,
                        "theme1",
                        "160");
        LauncherAppsIconRenderPlan next =
                new LauncherAppsIconRenderPlan(
                        resources,
                        resource("folder_hotseat"),
                        resource("folder_hotseat"),
                        changed(resource("ic_app_cloudapp_main")),
                        resource("ic_app_cloudapp"),
                        150,
                        150,
                        true,
                        "theme2",
                        "160");
        LauncherAppsIconRenderPlan.Prepared a =
                first.prepare(cache, "package/version1", source, current);
        LauncherAppsIconRenderPlan.Prepared memory =
                first.prepare(cache, "package/version1", source, current);
        LauncherAppsIconRenderPlan.Prepared b =
                first.prepare(cache, "package/version2", source, current);
        LauncherAppsIconRenderPlan.Prepared c =
                next.prepare(cache, "package/version2", source, current);
        assertEquals("memory", memory.cacheSource);
        assertEquals(a.cacheKey, memory.cacheKey);
        assertEquals("render", b.cacheSource);
        assertNotEquals(a.cacheKey, b.cacheKey);
        assertEquals("render", c.cacheSource);
        assertNotEquals(b.cacheKey, c.cacheKey);
        assertNotEquals(a.sourceIdentity, b.sourceIdentity);
        assertEquals(a.styleIdentity, b.styleIdentity);
        assertEquals(b.sourceIdentity, c.sourceIdentity);
        assertNotEquals(b.styleIdentity, c.styleIdentity);
        cache.close();
    }

    @Test
    public void colorDiskEntryIsSharedAcrossScreensThemesAndUnusedMetalInputs() throws Throwable {
        Resources r = RuntimeEnvironment.getApplication().getResources();
        Bitmap reference = resource("folder_hotseat"),
                frame = resource("folder_hotseat"),
                surface = resource("ic_app_cloudapp_main"),
                mask = resource("ic_app_cloudapp");
        LauncherAppsIconRenderPlan left =
                new LauncherAppsIconRenderPlan(
                        r,
                        reference,
                        frame,
                        surface,
                        mask,
                        150,
                        150,
                        false,
                        "Speedy Dash",
                        "160",
                        0);
        LauncherAppsIconRenderPlan right =
                new LauncherAppsIconRenderPlan(
                        r,
                        changed(reference),
                        changed(frame),
                        changed(surface),
                        changed(mask),
                        150,
                        150,
                        false,
                        "Classic",
                        "320",
                        1,
                        changed(mask),
                        changed(surface));
        File directory = Files.createTempDirectory(scratch(), "shared-color-").toFile();
        LauncherAppsIconCache.Publication current =
                new LauncherAppsIconCache.Publication() {
                    public boolean current() {
                        return true;
                    }
                };
        LauncherAppsIconCache first = new LauncherAppsIconCache(directory);
        LauncherAppsIconRenderPlan.Prepared a =
                left.prepare(
                        first,
                        "same-package/component/version/update/icon",
                        new LauncherAppsIconRenderPlan.Source() {
                            public Bitmap load() {
                                return resource("fmplay_legacy_fixture");
                            }
                        },
                        current);
        first.close();
        LauncherAppsIconCache second = new LauncherAppsIconCache(directory);
        LauncherAppsIconRenderPlan.Prepared b =
                right.prepare(
                        second,
                        "same-package/component/version/update/icon",
                        new LauncherAppsIconRenderPlan.Source() {
                            public Bitmap load() {
                                fail("identical color must read disk without regeneration");
                                return null;
                            }
                        },
                        current);
        assertEquals("disk", b.cacheSource);
        assertEquals(a.cacheKey, b.cacheKey);
        assertTrue(a.getBitmap().sameAs(b.getBitmap()));
        second.close();
    }

    @Test
    public void actualMaskGeometryRemainsAnInputWhileRuntimePaletteDoesNot() throws Throwable {
        Resources r = RuntimeEnvironment.getApplication().getResources();
        Bitmap reference = resource("folder_hotseat"),
                frame = resource("folder_hotseat"),
                surface = resource("ic_app_cloudapp_main"),
                mask = resource("ic_app_cloudapp"),
                glyph = resource("ic_app_cloudapp");
        Bitmap material = Bitmap.createBitmap(256, 4, Bitmap.Config.ARGB_8888);
        material.eraseColor(0xff777777);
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
                        return resource("fmplay_legacy_fixture");
                    }
                };
        LauncherAppsIconRenderPlan[] plans = {
            new LauncherAppsIconRenderPlan(
                    r, reference, frame, surface, mask, 150, 150, false, "same", "160", 0),
            new LauncherAppsIconRenderPlan(
                    r,
                    reference,
                    frame,
                    surface,
                    geometryMask(mask),
                    150,
                    150,
                    false,
                    "same",
                    "160",
                    0),
            new LauncherAppsIconRenderPlan(
                    r, reference, frame, surface, mask, 149, 150, false, "same", "160", 0),
            new LauncherAppsIconRenderPlan(
                    r, reference, frame, surface, mask, 150, 150, true, "same", "160", 0, glyph,
                    material),
            new LauncherAppsIconRenderPlan(
                    r,
                    reference,
                    frame,
                    surface,
                    mask,
                    150,
                    150,
                    true,
                    "same",
                    "160",
                    0,
                    glyph,
                    changed(material))
        };
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (int i = 0; i < plans.length; i++) {
            String key = plans[i].prepare(cache, "same-source", source, current).cacheKey;
            if (i < 4) assertTrue("real pixel input cannot alias", keys.add(key));
            else
                assertTrue(
                        "runtime palette does not change the fixed material key",
                        keys.contains(key));
        }
        cache.close();
    }

    private static Bitmap geometryMask(Bitmap bitmap) {
        Bitmap mask =
                Bitmap.createBitmap(bitmap.getWidth(), bitmap.getHeight(), Bitmap.Config.ARGB_8888);
        new Canvas(mask)
                .drawRect(
                        20,
                        20,
                        100,
                        100,
                        new android.graphics.Paint() {
                            {
                                setColor(0xffffffff);
                            }
                        });
        return mask;
    }

    private static Bitmap changed(Bitmap bitmap) {
        Bitmap copy = bitmap.copy(Bitmap.Config.ARGB_8888, true);
        copy.setPixel(
                copy.getWidth() / 2,
                copy.getHeight() / 2,
                copy.getPixel(copy.getWidth() / 2, copy.getHeight() / 2) ^ 0x00010101);
        return copy;
    }

    @org.robolectric.annotation.Implements(
            value = ru.voboost.agents.AgentLog.class,
            isInAndroidSdk = false)
    public static final class LogShadow {
        static final java.util.List<org.json.JSONObject> rows = new java.util.ArrayList<>();

        @org.robolectric.annotation.Implementation
        protected static void log(long time, int level, String source, String message)
                throws Exception {
            if (message.startsWith("VOBDBG1 ")) {
                org.json.JSONObject row = new org.json.JSONObject(message.substring(8));
                if ("icon.prepared-draw".equals(row.optString("event"))
                        || "icon.draw".equals(row.optString("event"))
                        || "icon.ready".equals(row.optString("event"))) rows.add(row);
            }
        }
    }

    private static java.nio.file.Path scratch() throws java.io.IOException {
        java.nio.file.Path root =
                java.nio.file.Paths.get(
                        System.getProperty("user.dir"), "build", "test-scratch", "icon-receipts");
        return java.nio.file.Files.createDirectories(root);
    }

    private static Bitmap resource(String name) {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        int id =
                resources.getIdentifier(
                        name, "drawable", RuntimeEnvironment.getApplication().getPackageName());
        assertTrue(name, id != 0);
        return raster(resources.getDrawable(id));
    }

    private static Bitmap raster(Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, 150, 150);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
    }
}
