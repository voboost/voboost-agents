package ru.voboost.agents.launcher.apps;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import android.content.res.AssetManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.TypedValue;

/** Selects bounded raw raster variants without Android density upscaling. */
final class LauncherAppsIconResolution {
    private static final int[] DENSITIES = {160, 240, 320, 480, 640};

    private LauncherAppsIconResolution() {}

    static final class Selection {
        final Bitmap pixels;
        final String quality;
        final boolean authoredCoverage;
        final String rejectedMonochrome;

        Selection(Bitmap pixels, String quality) {
            this(pixels, quality, false);
        }

        Selection(Bitmap pixels, String quality, boolean authoredCoverage) {
            this(pixels, quality, authoredCoverage, null);
        }

        Selection(
                Bitmap pixels,
                String quality,
                boolean authoredCoverage,
                String rejectedMonochrome) {
            this.rejectedMonochrome = rejectedMonochrome;
            this.authoredCoverage = authoredCoverage;
            this.pixels = pixels;
            this.quality = quality;
        }
    }

    static Bitmap load(Resources resources, int resource) {
        return select(resources, resource).pixels;
    }

    static Selection select(Resources resources, int resource) {
        Selection adaptive = LauncherAppsAdaptiveForeground.select(resources, resource);
        if (adaptive != null) return adaptive;
        Selection raster = selectRaster(resources, resource);
        if (raster.pixels != null) {
            if (raster.pixels.hasAlpha()) {
                Selection figure =
                        LauncherAppsAdaptiveForeground.coverage(
                                raster.pixels.copy(Bitmap.Config.ARGB_8888, false),
                                "transparent-icon");
                if (figure.pixels != null) {
                    raster.pixels.recycle();
                    return figure;
                }
            }
            return raster;
        }
        Selection vector = LauncherAppsAdaptiveForeground.standalone(resources, resource);
        return vector == null ? raster : vector;
    }

    private static InputStream openRaster(AssetManager assets, int cookie, String path)
            throws java.io.IOException {
        try {
            java.lang.reflect.Method open =
                    AssetManager.class.getMethod(
                            "openNonAsset", int.class, String.class, int.class);
            return (InputStream) open.invoke(assets, cookie, path, AssetManager.ACCESS_STREAMING);
        } catch (ReflectiveOperationException unavailable) {
            return assets.openNonAssetFd(cookie, path).createInputStream();
        }
    }

    private static byte[] encodedRaster(InputStream stream) throws java.io.IOException {
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int count;
        while ((count = stream.read(chunk)) != -1) {
            if (encoded.size() + count > 8 * 1024 * 1024) return null;
            encoded.write(chunk, 0, count);
        }
        return encoded.toByteArray();
    }

    static Selection selectRaster(Resources resources, int resource) {
        Bitmap best = null;
        String fallback = "resource-unavailable";
        Set<String> seen = new HashSet<>();
        for (int density : DENSITIES) {
            TypedValue value = new TypedValue();
            try {
                resources.getValueForDensity(resource, density, value, true);
                if (value.string == null) {
                    fallback = "non-raster-resource";
                    continue;
                }
                String path = value.string.toString();
                if (!(path.endsWith(".png")
                        || path.endsWith(".webp")
                        || path.endsWith(".jpg")
                        || path.endsWith(".jpeg"))) {
                    fallback = "non-raster-or-adaptive";
                    continue;
                }
                if (!seen.add(value.assetCookie + ":" + path)) continue;
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                byte[] encoded;
                try (InputStream stream =
                        openRaster(resources.getAssets(), value.assetCookie, path)) {
                    encoded = encodedRaster(stream);
                }
                if (encoded == null) {
                    fallback = "raw-encoded-extent-outside-limit";
                    continue;
                }
                BitmapFactory.decodeByteArray(encoded, 0, encoded.length, bounds);
                if (bounds.outWidth < 8
                        || bounds.outHeight < 8
                        || bounds.outWidth > 1024
                        || bounds.outHeight > 1024) {
                    fallback = "raw-dimensions-outside-limit";
                    continue;
                }
                if (best != null
                        && (long) bounds.outWidth * bounds.outHeight
                                <= (long) best.getWidth() * best.getHeight()) continue;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                Bitmap candidate;
                candidate = BitmapFactory.decodeByteArray(encoded, 0, encoded.length, options);
                if (candidate == null) continue;
                if (candidate.getWidth() != bounds.outWidth
                        || candidate.getHeight() != bounds.outHeight) {
                    candidate.recycle();
                    continue;
                }
                candidate.setDensity(Bitmap.DENSITY_NONE);
                if (best != null) best.recycle();
                best = candidate;
            } catch (java.io.IOException | Resources.NotFoundException unavailable) {
                fallback = "raw-compressed-or-unavailable";
                // Unavailable assets retain the existing loader.
            }
        }
        return new Selection(best, best == null ? fallback : "raw-unscaled");
    }
}
