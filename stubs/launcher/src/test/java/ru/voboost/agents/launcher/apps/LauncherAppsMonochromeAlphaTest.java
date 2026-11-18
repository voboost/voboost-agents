package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Rect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsMonochromeAlphaTest {
    private Bitmap fixture(int body, int detail) {
        Bitmap b = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        for (int y = 4; y < 44; y++) for (int x = 4; x < 44; x++) b.setPixel(x, y, body << 24);
        for (int y = 14; y < 34; y++) for (int x = 14; x < 34; x++) b.setPixel(x, y, detail << 24);
        return b;
    }

    private boolean normalize(Bitmap b) {
        return LauncherAppsMonochromeAlpha.normalize(b, new Rect(4, 4, 44, 44));
    }

    @Test
    public void alphaEncodedGlyphBecomesLightBodyDarkDetail() {
        Bitmap b = fixture(51, 193);
        assertTrue(normalize(b));
        assertEquals(255, b.getPixel(8, 8) >>> 24);
        assertEquals(255, b.getPixel(20, 20) >>> 24);
        assertTrue((b.getPixel(8, 8) & 255) > (b.getPixel(20, 20) & 255));
        assertEquals(0, b.getPixel(0, 0));
        b.recycle();
    }

    @Test
    public void exteriorAntialiasIsContinuousNotOpaque() {
        Bitmap b = fixture(51, 193);
        b.setPixel(4, 4, 25 << 24);
        assertTrue(normalize(b));
        assertEquals(125, b.getPixel(4, 4) >>> 24);
        assertEquals(b.getPixel(8, 8) & 255, b.getPixel(4, 4) & 255);
        b.recycle();
    }

    @Test
    public void opaqueMaskAndItsEdgeAntialiasStayUntouched() {
        Bitmap b = fixture(255, 255);
        b.setPixel(4, 4, 51 << 24);
        assertFalse(normalize(b));
        assertEquals(51, b.getPixel(4, 4) >>> 24);
        b.recycle();
    }

    @Test
    public void uniformTranslucentShadowStaysUntouched() {
        Bitmap b = fixture(51, 51);
        assertFalse(normalize(b));
        assertEquals(51, b.getPixel(8, 8) >>> 24);
        b.recycle();
    }

    @Test
    public void SmoothShadowGradientStaysUntouched() {
        Bitmap b = fixture(51, 51);
        for (int y = 4; y < 44; y++)
            for (int x = 4; x < 44; x++) b.setPixel(x, y, (20 + (x - 4) * 5) << 24);
        assertFalse(normalize(b));
        b.recycle();
    }

    @Test
    public void colorAndRgbDetailStayUntouched() {
        Bitmap b = fixture(51, 193);
        b.setPixel(20, 20, 0xc1000001);
        assertFalse(normalize(b));
        assertEquals(0xc1000001, b.getPixel(20, 20));
        b.recycle();
    }

    @Test
    public void OpaqueInternalGlyphMakesNormalShadowSafe() {
        Bitmap b = fixture(51, 255);
        assertFalse(normalize(b));
        b.recycle();
    }
}
