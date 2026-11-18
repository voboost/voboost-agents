package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.content.res.Resources;
import android.graphics.*;
import android.graphics.drawable.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LauncherAppsColorResolutionTest {
    private Resources resources() {
        return RuntimeEnvironment.getApplication().getResources();
    }

    private BitmapDrawable raster(int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.GREEN);
        return new BitmapDrawable(resources(), b);
    }

    private Resources selected(final Drawable candidate) {
        Resources r = resources();
        return new Resources(r.getAssets(), r.getDisplayMetrics(), r.getConfiguration()) {
            @Override
            public Drawable getDrawableForDensity(int id, int density, Theme theme) {
                assertEquals(640, density);
                assertEquals(123, id);
                return candidate;
            }
        };
    }

    @Test
    public void selectsFullAdaptiveArtworkAndRetainsBothLayers() {
        AdaptiveIconDrawable low =
                new AdaptiveIconDrawable(new ColorDrawable(Color.MAGENTA), raster(108));
        AdaptiveIconDrawable high =
                new AdaptiveIconDrawable(new ColorDrawable(Color.MAGENTA), raster(432));
        Drawable result = LauncherAppsColorResolution.select(selected(high), 123, low);
        assertSame(high, result);
        assertEquals(288, LauncherAppsColorResolution.extent(result, 150));
        assertEquals(
                Color.MAGENTA,
                ((ColorDrawable) ((AdaptiveIconDrawable) result).getBackground()).getColor());
        assertEquals(
                432,
                ((BitmapDrawable) ((AdaptiveIconDrawable) result).getForeground())
                        .getBitmap()
                        .getWidth());
    }

    @Test
    public void lowerResolutionCannotReplaceAvailableDetail() {
        Drawable high = raster(192);
        assertSame(high, LauncherAppsColorResolution.select(selected(raster(48)), 123, high));
    }

    @Test
    public void boundedRasterAndUnsupportedSubclassStayUnchanged() {
        Drawable low = raster(48);
        assertSame(low, LauncherAppsColorResolution.select(selected(raster(1025)), 123, low));
        Drawable wrapped = new InsetDrawable(raster(192), 2);
        assertSame(
                wrapped, LauncherAppsColorResolution.select(selected(raster(192)), 123, wrapped));
    }

    @Test
    public void pixelSourceDoesNotCollapse192To150() {
        Resources r = resources();
        Bitmap reference = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        reference.eraseColor(Color.WHITE);
        LauncherAppsIconRenderPlan plan =
                new LauncherAppsIconRenderPlan(
                        r, reference, null, null, null, 150, 150, false, "native", "160");
        Bitmap retained = plan.sourcePixels(raster(192));
        assertEquals(192, retained.getWidth());
        assertEquals(192, retained.getHeight());
    }

    @Test
    public void adaptiveCompositionKeepsFullMaskAndHighDensityExtent() {
        Resources r = resources();
        Bitmap reference = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        reference.eraseColor(Color.WHITE);
        LauncherAppsIconRenderPlan plan =
                new LauncherAppsIconRenderPlan(
                        r, reference, null, null, null, 150, 150, false, "native", "160");
        Bitmap pixels =
                plan.sourcePixels(
                        new AdaptiveIconDrawable(new ColorDrawable(Color.RED), raster(432)));
        assertEquals(288, pixels.getWidth());
        assertEquals(288, pixels.getHeight());
        assertEquals(Color.GREEN, pixels.getPixel(144, 144));
        assertTrue(
                "Android adaptive mask remains applied", Color.alpha(pixels.getPixel(0, 0)) < 255);
    }

    @Test
    public void android9DensityOverrideReachesFullAdaptiveForeground() {
        Resources r = resources();
        int id = r.getIdentifier("color_resolution_adaptive", "mipmap", "com.qinggan.app.launcher");
        assertNotEquals(0, id);
        AdaptiveIconDrawable low = (AdaptiveIconDrawable) r.getDrawableForDensity(id, 160, null);
        AdaptiveIconDrawable high = (AdaptiveIconDrawable) r.getDrawableForDensity(id, 640, null);
        assertEquals(48, ((BitmapDrawable) low.getForeground()).getBitmap().getWidth());
        assertEquals(192, ((BitmapDrawable) high.getForeground()).getBitmap().getWidth());
        assertEquals(Color.MAGENTA, ((ColorDrawable) high.getBackground()).getColor());
    }

    @Test
    public void sourceRenderingRetainsTintInsteadOfCopyingBarePixels() {
        Resources r = resources();
        Bitmap reference = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        reference.eraseColor(Color.WHITE);
        LauncherAppsIconRenderPlan plan =
                new LauncherAppsIconRenderPlan(
                        r, reference, null, null, null, 150, 150, false, "native", "160");
        BitmapDrawable input = raster(192);
        input.setTint(Color.BLUE);
        Bitmap pixels = plan.sourcePixels(input);
        assertEquals(192, pixels.getWidth());
        assertEquals(Color.BLUE, pixels.getPixel(96, 96));
    }

    @Test
    public void statefulDrawableRetainsOriginalEvenWhenDensityVariantExists() {
        android.graphics.drawable.StateListDrawable state =
                new android.graphics.drawable.StateListDrawable();
        state.addState(new int[] {android.R.attr.state_pressed}, raster(192));
        state.addState(new int[] {}, raster(48));
        assertSame(state, LauncherAppsColorResolution.select(selected(raster(192)), 123, state));
    }

    @Test
    public void finalColoredPixelsIntegrateOriginal192ColumnsExactlyOnce() throws Throwable {
        Resources r = resources();
        Bitmap nativeBody = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        for (int y = 11; y < 139; y++)
            for (int x = 11; x < 139; x++) nativeBody.setPixel(x, y, Color.WHITE);
        Bitmap raw = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < 192; y++)
            for (int x = 0; x < 192; x++)
                raw.setPixel(x, y, (x & 1) == 0 ? Color.RED : Color.GREEN);
        LauncherAppsIconRenderPlan plan =
                new LauncherAppsIconRenderPlan(
                        r,
                        nativeBody,
                        nativeBody,
                        nativeBody,
                        nativeBody,
                        150,
                        150,
                        false,
                        "square128",
                        "160");
        LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
        try {
            LauncherAppsIconRenderPlan.Prepared prepared =
                    plan.prepare(
                            cache,
                            "192-columns",
                            () -> plan.sourcePixels(new BitmapDrawable(r, raw)),
                            () -> true);
            Bitmap output = prepared.getBitmap();
            assertEquals(150, output.getWidth());
            assertEquals(150, output.getHeight());
            for (int x = 15; x < 135; x++) {
                int pixel = output.getPixel(x, 75);
                boolean even = (((x - 11) / 2) & 1) == 0;
                assertEquals("alpha at " + x, 255, Color.alpha(pixel));
                assertEquals("red 1.5-column area at " + x, even ? 170 : 85, Color.red(pixel));
                assertEquals("green 1.5-column area at " + x, even ? 85 : 170, Color.green(pixel));
                assertEquals("no blue", 0, Color.blue(pixel));
            }
        } finally {
            cache.close();
        }
    }
}
