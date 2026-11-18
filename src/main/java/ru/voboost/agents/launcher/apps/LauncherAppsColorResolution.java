package ru.voboost.agents.launcher.apps;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;

/** Preserve Android's complete artwork and mask while deferring raster reduction to final fit. */
final class LauncherAppsColorResolution {
    private LauncherAppsColorResolution() {}

    static Drawable select(Resources resources, int resource, Drawable original) {
        if (!supported(original)) return original;
        try {
            Drawable candidate = resources.getDrawableForDensity(resource, 640, null);
            if (candidate == null
                    || candidate.getClass() != original.getClass()
                    || !supported(candidate)) return original;
            candidate.setState(original.getState());
            candidate.setLevel(original.getLevel());
            return extent(candidate, 0) >= extent(original, 0) ? candidate : original;
        } catch (Resources.NotFoundException unavailable) {
            return original;
        }
    }

    static int extent(Drawable drawable, int fallback) {
        if (!supported(drawable)) return fallback;
        if (drawable.getClass() == BitmapDrawable.class) {
            Bitmap bitmap = ((BitmapDrawable) drawable).getBitmap();
            return Math.max(bitmap.getWidth(), bitmap.getHeight());
        }
        if (drawable.getClass() == AdaptiveIconDrawable.class) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) drawable;
            int child =
                    Math.max(
                            extent(adaptive.getForeground(), 0),
                            extent(adaptive.getBackground(), 0));
            // Android expands each layer by its extra inset on both edges.
            return Math.max(
                    fallback,
                    Math.round(child / (1f + 2f * AdaptiveIconDrawable.getExtraInsetFraction())));
        }
        if (drawable.getClass() == VectorDrawable.class) return Math.max(fallback, 600);
        return fallback;
    }

    private static boolean supported(Drawable drawable) {
        if (drawable == null || drawable.isStateful() || drawable.getConstantState() == null)
            return false;
        Class<?> type = drawable.getClass();
        if (type == BitmapDrawable.class) {
            Bitmap bitmap = ((BitmapDrawable) drawable).getBitmap();
            return bitmap != null
                    && !bitmap.isRecycled()
                    && bitmap.getWidth() > 0
                    && bitmap.getHeight() > 0
                    && bitmap.getWidth() <= 1024
                    && bitmap.getHeight() <= 1024;
        }
        if (type == AdaptiveIconDrawable.class) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) drawable;
            return supported(adaptive.getBackground()) && supported(adaptive.getForeground());
        }
        return type == ColorDrawable.class || type == VectorDrawable.class;
    }
}
