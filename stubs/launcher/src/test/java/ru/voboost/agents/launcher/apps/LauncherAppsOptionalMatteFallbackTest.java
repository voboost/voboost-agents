package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.content.res.Resources;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LauncherAppsOptionalMatteFallbackTest {
    private LauncherAppsIconRenderPlan plan() {
        return LauncherAppsFramelessIconTest.plan(Resources.getSystem(),
                LauncherAppsFramelessIconTest.material(false), true);
    }
    private LauncherAppsIconRenderPlan.Source normal(final AtomicInteger calls) {
        return new LauncherAppsIconRenderPlan.Source() {
            @Override public Bitmap load() {
                calls.incrementAndGet();
                return LauncherAppsFramelessIconTest.ring(true);
            }
        };
    }
    private LauncherAppsIconRenderPlan.Prepared prepare(
            LauncherAppsIconRenderPlan.Source optional, LauncherAppsIconRenderPlan.Source normal,
            LauncherAppsIconCache.Publication publication) throws Throwable {
        LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
        try { return LauncherAppsIconCatalog.prepareVariant(plan(), cache, "fallback-fixture",
                optional, normal, true, publication, "fixture.icon", 0); }
        finally { cache.close(); }
    }
    @Test public void actualApkpureRasterSurvivesMetalPreparation() throws Throwable {
        final Bitmap raw;
        try (java.io.InputStream input = getClass().getResourceAsStream("/launcher/apkpure-icon.png")) {
            assertNotNull(input); raw = android.graphics.BitmapFactory.decodeStream(input);
        }
        final LauncherAppsIconResolution.Selection selection = LauncherAppsAdaptiveForeground.coverage(
                raw.copy(Bitmap.Config.ARGB_8888, false), "transparent-icon");
        assertNotNull(selection.pixels);
        assertEquals("transparent-icon-matte", selection.quality);
        LauncherAppsIconRenderPlan.Source optional = new LauncherAppsIconRenderPlan.Source() {
            @Override public Bitmap load() { return selection.pixels; }
            @Override public boolean authoredCoverage() { return selection.authoredCoverage; }
        };
        AtomicInteger calls = new AtomicInteger();
        LauncherAppsIconRenderPlan.Prepared icon = prepare(optional, () -> { calls.incrementAndGet(); return raw; }, () -> true);
        assertNotNull(icon);
        assertEquals("real matte must render without fallback", 0, calls.get());
    }
    @Test public void optionalLoadFailureRetainsNormalFramedPixels() throws Throwable {
        AtomicInteger calls = new AtomicInteger();
        LauncherAppsIconRenderPlan.Prepared result = prepare(() -> {
            throw new IllegalStateException("private path must not reach diagnostics");
        }, normal(calls), () -> true);
        assertNotNull(result); assertEquals(1, calls.get());
        assertTrue("frame retained", (result.getBitmap().getPixel(0, 0) >>> 24) > 0);
    }
    @Test public void blankAndRecycledOptionalPixelsUseNormalSource() throws Throwable {
        for (boolean recycled : new boolean[] {false, true}) {
            AtomicInteger calls = new AtomicInteger();
            Bitmap bad = Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888);
            if (recycled) bad.recycle();
            assertNotNull(prepare(() -> bad, normal(calls), () -> true));
            assertEquals(1,calls.get());
        }
    }
    @Test public void cancelledPublicationCannotLoadFallback() throws Throwable {
        AtomicBoolean current = new AtomicBoolean(true); AtomicInteger calls = new AtomicInteger();
        assertNull(prepare(() -> { current.set(false); throw new IllegalStateException("empty-rendered-icon"); },
                normal(calls), current::get)); assertEquals(0,calls.get());
    }
    @Test public void securityAndFatalFailuresNeverLoadFallback() throws Throwable {
        for (Throwable failure : new Throwable[] {new SecurityException("denied"),
                new OutOfMemoryError("allocation"), new IllegalStateException(new SecurityException("denied"))}) {
            AtomicInteger calls = new AtomicInteger();
            try { prepare(() -> {throw failure;}, normal(calls), () -> true); fail("failure must escape"); }
            catch (SecurityException | OutOfMemoryError expected) { assertEquals(0,calls.get()); }
        }
    }
    @Test public void absentNormalPixelsRemainUnavailable() throws Throwable {
        try { prepare(() -> {throw new IllegalStateException("empty-rendered-icon");},
                () -> null, () -> true); fail("no false ready"); }
        catch (IllegalStateException expected) { assertEquals("icon-source-unavailable",expected.getMessage()); }
    }
}
