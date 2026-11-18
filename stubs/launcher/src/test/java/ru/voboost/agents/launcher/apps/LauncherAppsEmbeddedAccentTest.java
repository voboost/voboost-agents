package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Rect;
import java.lang.reflect.Method;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsEmbeddedAccentTest {
    @Test
    public void renderedEmbeddedMarkHasNativeFalloffAtBothScales() throws Exception {
        for (int size : new int[] {100, 200}) {
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            int unit = size / 100;
            for (int y = 10 * unit; y < 90 * unit; y++)
                for (int x = 10 * unit; x < 90 * unit; x++)
                    if (x < 20 * unit || x >= 80 * unit || y < 20 * unit || y >= 80 * unit)
                        bitmap.setPixel(x, y, 0xffffffff);
            for (int y = 35 * unit; y < 65 * unit; y++)
                for (int x = 43 * unit; x < 57 * unit; x++)
                    bitmap.setPixel(x, y, 0xffffffff);
            Method apply = LauncherAppsIconDrawable.class.getDeclaredMethod(
                    "applyMaterial", Bitmap.class, Rect.class, int.class);
            apply.setAccessible(true);
            apply.invoke(null, bitmap, new Rect(10 * unit, 10 * unit, 90 * unit, 90 * unit), 2);
            int upper = bitmap.getPixel(50 * unit, 38 * unit);
            int middle = bitmap.getPixel(50 * unit, 50 * unit);
            int lower = bitmap.getPixel(50 * unit, 61 * unit);
            assertEquals(255, upper >>> 24);
            assertEquals(255, lower >>> 24);
            assertEquals(0, bitmap.getPixel(30 * unit, 50 * unit));
            assertTrue(((upper >>> 8) & 255) - ((lower >>> 8) & 255) > 65);
            assertTrue(((middle >>> 8) & 255) < 205);
            bitmap.recycle();
        }
    }
}
