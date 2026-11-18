package ru.voboost.agents.launcher.apps;

import android.graphics.Bitmap;
import android.graphics.Rect;

/** Separates interior alpha artwork from edge coverage in a narrowly validated black mask. */
final class LauncherAppsMonochromeAlpha {
    private LauncherAppsMonochromeAlpha() {}

    static boolean normalize(Bitmap pixels, Rect bounds) {
        if (bounds.width() < 8 || bounds.height() < 8) return false;
        int[] interior = new int[256];
        int visible = 0, opaque = 0, stable = 0;
        for (int y = bounds.top; y < bounds.bottom; y++)
            for (int x = bounds.left; x < bounds.right; x++) {
                int pixel = pixels.getPixel(x, y), a = pixel >>> 24;
                if (a == 0) continue;
                visible++;
                // Colored sources and authored RGB detail must retain their original appearance.
                if ((pixel & 0xffffff) != 0) return false;
                if (a >= 240) opaque++;
                if (x <= bounds.left
                        || x >= bounds.right - 1
                        || y <= bounds.top
                        || y >= bounds.bottom - 1) continue;
                if (sameAlpha(pixels, x - 1, y, a)
                        && sameAlpha(pixels, x + 1, y, a)
                        && sameAlpha(pixels, x, y - 1, a)
                        && sameAlpha(pixels, x, y + 1, a)) {
                    interior[a]++;
                    stable++;
                }
            }
        if (visible == 0 || opaque * 100L > visible * 3L || stable * 2L < visible) return false;
        int mode = 0;
        for (int a = 1; a < 256; a++) if (interior[a] > interior[mode]) mode = a;
        // At most half the native body contrast survives this interior opacity.
        if (mode < 16 || mode > 127 || interior[mode] * 100L < stable * 55L) return false;
        int detail = 0;
        for (int a = mode + 32; a < 240; a++) detail += interior[a];
        if (detail * 100L < stable * 8L || detail * 100L > stable * 40L) return false;
        for (int y = bounds.top; y < bounds.bottom; y++)
            for (int x = bounds.left; x < bounds.right; x++) {
                int a = pixels.getPixel(x, y) >>> 24;
                if (a == 0) continue;
                int coverage = Math.min(255, (a * 255 + mode / 2) / mode);
                // Light body, darker internal glyph; exterior antialias has the body RGB.
                int value = 255 - Math.max(mode, a);
                pixels.setPixel(x, y, (coverage << 24) | (value << 16) | (value << 8) | value);
            }
        return true;
    }

    private static boolean sameAlpha(Bitmap pixels, int x, int y, int alpha) {
        return Math.abs((pixels.getPixel(x, y) >>> 24) - alpha) <= 2;
    }
}
