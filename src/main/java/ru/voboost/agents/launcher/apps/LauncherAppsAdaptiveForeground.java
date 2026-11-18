package ru.voboost.agents.launcher.apps;

import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.util.TypedValue;

import org.xmlpull.v1.XmlPullParser;

/** Validates author-separated symbols independently from their decorative background. */
final class LauncherAppsAdaptiveForeground {
    private LauncherAppsAdaptiveForeground() {}

    static LauncherAppsIconResolution.Selection select(Resources resources, int icon) {
        TypedValue value = new TypedValue();
        resources.getValue(icon, value, true);
        if (value.string == null || !value.string.toString().endsWith(".xml")) return null;
        int background = 0, foreground = 0, monochrome = 0;
        int backgroundCount = 0, foregroundCount = 0, monochromeCount = 0;
        try (XmlResourceParser parser = resources.getXml(icon)) {
            int events = 0;
            boolean adaptive = false;
            String inlineLayer = null;
            for (int event = parser.getEventType();
                    event != XmlPullParser.END_DOCUMENT;
                    event = parser.next()) {
                if (++events > 128 || parser.getDepth() > 4)
                    return unavailable("adaptive-xml-limit");
                if (event != XmlPullParser.START_TAG) continue;
                if (parser.getDepth() == 1) {
                    if (!"adaptive-icon".equals(parser.getName())) return null;
                    adaptive = true;
                } else if (parser.getDepth() == 2) {
                    inlineLayer = parser.getName();
                    int resource =
                            parser.getAttributeResourceValue(
                                    "http://schemas.android.com/apk/res/android", "drawable", 0);
                    if ("background".equals(parser.getName())) {
                        if (++backgroundCount > 1) return unavailable("adaptive-duplicate-layer");
                        background = resource;
                    } else if ("foreground".equals(parser.getName())) {
                        if (++foregroundCount > 1) return unavailable("adaptive-duplicate-layer");
                        foreground = resource;
                    } else if ("monochrome".equals(parser.getName())) {
                        if (++monochromeCount > 1) return unavailable("adaptive-duplicate-layer");
                        monochrome = resource;
                    } else return unavailable("adaptive-unsupported-layer");
                } else if (parser.getDepth() == 3 && "inset".equals(parser.getName())) {
                    int resource =
                            parser.getAttributeResourceValue(
                                    "http://schemas.android.com/apk/res/android", "drawable", 0);
                    if (resource == 0) return unavailable("adaptive-inline-layer-unsupported");
                    if ("foreground".equals(inlineLayer) && foreground == 0) foreground = resource;
                    else if ("background".equals(inlineLayer) && background == 0)
                        background = resource;
                    else if ("monochrome".equals(inlineLayer) && monochrome == 0)
                        monochrome = resource;
                    else return unavailable("adaptive-duplicate-layer");
                } else return unavailable("adaptive-inline-layer-unsupported");
            }
            if (!adaptive) return null;
        } catch (org.xmlpull.v1.XmlPullParserException | java.io.IOException invalid) {
            return unavailable("adaptive-xml-unavailable");
        }
        if (foreground == 0) return unavailable("adaptive-foreground-layer-required");
        LauncherAppsIconResolution.Selection rejectedMonochrome = null;
        if (monochrome != 0) {
            try {
                rejectedMonochrome = layer(resources, monochrome, "authored-adaptive-monochrome");
            } catch (Resources.NotFoundException invalidMonochrome) {
                rejectedMonochrome = unavailable("adaptive-monochrome-resource-unavailable");
            }
            if (rejectedMonochrome.pixels != null) {
                try {
                    LauncherAppsIconResolution.Selection detailed =
                            layer(
                                    resources,
                                    foreground,
                                    "authored-adaptive",
                                    rejectedMonochrome.pixels);
                    if (detailed.pixels != null) {
                        rejectedMonochrome.pixels.recycle();
                        return detailed;
                    }
                } catch (Resources.NotFoundException invalidForeground) {
                    // A valid author mask still works when its colour layer is unavailable.
                }
                return rejectedMonochrome;
            }
        }
        LauncherAppsIconResolution.Selection selected =
                layer(
                        resources,
                        foreground,
                        "authored-adaptive",
                        null,
                        flatBackground(resources, background));
        return rejectedMonochrome == null
                ? selected
                : new LauncherAppsIconResolution.Selection(
                        selected.pixels,
                        selected.quality,
                        selected.authoredCoverage,
                        rejectedMonochrome.quality);
    }

    private static LauncherAppsIconResolution.Selection layer(
            Resources resources, int foreground, String prefix) {
        return layer(resources, foreground, prefix, null);
    }

    private static LauncherAppsIconResolution.Selection layer(
            Resources resources, int foreground, String prefix, Bitmap monochrome) {
        return layer(resources, foreground, prefix, monochrome, false);
    }

    private static boolean flatBackground(Resources resources, int background) {
        if (background == 0) return false;
        try {
            Drawable drawable = resources.getDrawable(background, null);
            return drawable.getClass() == ColorDrawable.class
                    && (((ColorDrawable) drawable).getColor() >>> 24) == 255;
        } catch (Resources.NotFoundException unavailable) {
            return false;
        }
    }

    private static LauncherAppsIconResolution.Selection layer(
            Resources resources,
            int foreground,
            String prefix,
            Bitmap monochrome,
            boolean separateFlatBackground) {
        Drawable symbol = resources.getDrawable(foreground, null);
        // Android 9 marks referenced gradients as stateful. Render an owned vector in
        // its default state; genuinely stateful non-vector drawables remain unsupported.
        if (symbol.isStateful() && !(symbol instanceof VectorDrawable))
            return unavailable("adaptive-stateful-foreground");
        LauncherAppsIconResolution.Selection raw =
                LauncherAppsIconResolution.selectRaster(resources, foreground);
        if (raw.pixels != null)
            return coverage(raw.pixels, prefix + "-raw", monochrome, false, separateFlatBackground);
        if (!(symbol instanceof VectorDrawable))
            return unavailable("adaptive-foreground-not-raw-or-vector");
        symbol = copyVector(resources, symbol);
        if (symbol == null) return unavailable("adaptive-vector-copy-unavailable");
        int width = symbol.getIntrinsicWidth(), height = symbol.getIntrinsicHeight();
        if (width <= 0 || height <= 0) return unavailable("adaptive-vector-geometry-unavailable");
        if (width >= height) {
            height = Math.max(8, (int) ((long) height * 1024 / width));
            width = 1024;
        } else {
            width = Math.max(8, (int) ((long) width * 1024 / height));
            height = 1024;
        }
        Bitmap pixels = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        pixels.setDensity(Bitmap.DENSITY_NONE);
        Rect prior = new Rect(symbol.getBounds());
        boolean complete = false;
        try {
            symbol.setBounds(0, 0, width, height);
            symbol.draw(new Canvas(pixels));
            complete = true;
            return coverage(pixels, prefix + "-vector", monochrome, true, separateFlatBackground);
        } finally {
            symbol.setBounds(prior);
            if (!complete && !pixels.isRecycled()) pixels.recycle();
        }
    }

    static LauncherAppsIconResolution.Selection standalone(Resources resources, int resource) {
        Drawable drawable = resources.getDrawable(resource, null);
        if (!(drawable instanceof VectorDrawable)) return null;
        return layer(resources, resource, "standalone-vector");
    }

    private static Drawable copyVector(Resources resources, Drawable original) {
        Drawable.ConstantState state = original.getConstantState();
        if (state == null) return null;
        Drawable copy = state.newDrawable(resources).mutate();
        if (!(copy instanceof VectorDrawable)
                || copy == original
                || copy.getConstantState() == state) return null;
        copy.setState(new int[] {android.R.attr.state_enabled});
        copy.setState(new int[0]);
        return copy;
    }

    static LauncherAppsIconResolution.Selection coverage(Bitmap source, String quality) {
        return coverage(source, quality, null);
    }

    private static LauncherAppsIconResolution.Selection coverage(
            Bitmap source, String quality, Bitmap monochrome) {
        return coverage(source, quality, monochrome, false);
    }

    private static LauncherAppsIconResolution.Selection coverage(
            Bitmap source, String quality, Bitmap monochrome, boolean authoredVector) {
        return coverage(source, quality, monochrome, authoredVector, false);
    }

    private static LauncherAppsIconResolution.Selection coverage(
            Bitmap source,
            String quality,
            Bitmap monochrome,
            boolean authoredVector,
            boolean separateFlatBackground) {
        try {
            int width = source.getWidth(), height = source.getHeight();
            Rect bounds = new Rect(width, height, 0, 0);
            int[] row = new int[width];
            for (int y = 0; y < height; y++) {
                source.getPixels(row, 0, width, 0, y, width, 1);
                for (int x = 0; x < width; x++)
                    // Sub-visible export noise must not turn transparent padding into a field.
                    if ((row[x] >>> 24) >= 4) {
                        bounds.left = Math.min(bounds.left, x);
                        bounds.top = Math.min(bounds.top, y);
                        bounds.right = Math.max(bounds.right, x + 1);
                        bounds.bottom = Math.max(bounds.bottom, y + 1);
                    }
            }
            if (bounds.isEmpty()) return unavailable("adaptive-empty-foreground");
            int w = bounds.width(), h = bounds.height();
            int[] pixels = new int[w * h];
            source.getPixels(pixels, 0, w, bounds.left, bounds.top, w, h);
            boolean opaque = true;
            for (int pixel : pixels)
                if ((pixel >>> 24) != 255) {
                    opaque = false;
                    break;
                }
            boolean details = false;
            if (monochrome != null) {
                int mw = monochrome.getWidth(), mh = monochrome.getHeight();
                int[] mono = new int[mw * mh];
                monochrome.getPixels(mono, 0, mw, 0, 0, mw, mh);
                details = LauncherAppsMonochromeDetails.lost(pixels, w, h, mono, mw, mh);
                if (!details) return unavailable("adaptive-monochrome-detail-not-proven");
            }
            boolean separate =
                    separateFlatBackground
                            && !opaque
                            && bounds.left >= Math.max(1, width / 8)
                            && bounds.top >= Math.max(1, height / 8)
                            && width - bounds.right >= Math.max(1, width / 8)
                            && height - bounds.bottom >= Math.max(1, height / 8)
                            && rectangularField(pixels, w, h)
                            && !filledInterior(pixels, w, h, Math.max(1, Math.min(w, h) / 64), 1)
                            && !filledInterior(pixels, w, h, Math.max(1, Math.min(w, h) / 16), 240);
            // Explicit separate layers preserve the complete inset foreground artwork.
            // A standalone rounded tile has no such author-declared background boundary.
            boolean preserve = details || separate;
            int[] matte = preserve ? null : LauncherAppsIconMatte.silhouette(pixels, w, h);
            if (!preserve && matte == null)
                matte = LauncherAppsIconMatte.uniformField(pixels, w, h);
            if (!preserve && matte == null)
                matte = LauncherAppsIconMatte.gradientField(pixels, w, h);
            if (!preserve && matte == null) {
                matte = LauncherAppsIconMatte.dominantField(pixels, w, h);
                if (matte != null) LauncherAppsIconMatte.removeCornerBadges(matte, w, h);
            }
            if (!preserve && (opaque || rectangularField(pixels, w, h)) && matte == null)
                matte = LauncherAppsIconMatte.multicolorField(pixels, w, h);
            if (!preserve && opaque && matte == null)
                matte = LauncherAppsIconMatte.splitField(pixels, w, h);
            if (!preserve && opaque && matte == null)
                matte = LauncherAppsIconMatte.darkField(pixels, w, h);
            if (!preserve && (opaque || rectangularField(pixels, w, h)) && matte == null)
                matte = LauncherAppsIconMatte.chromaticField(pixels, w, h);
            if (matte != null) {
                pixels = matte;
                quality += "-matte";
            } else if (!preserve && (opaque || rectangularField(pixels, w, h)))
                return unavailable("adaptive-opaque-foreground-ambiguous");
            else {
                for (int i = 0; i < pixels.length; i++)
                    pixels[i] = (pixels[i] >>> 24) == 0 ? 0 : pixels[i];
                quality += separate ? "-separate-alpha" : "-alpha";
            }
            Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            result.setDensity(Bitmap.DENSITY_NONE);
            result.setPixels(pixels, 0, w, 0, 0, w, h);
            return new LauncherAppsIconResolution.Selection(
                    result,
                    quality,
                    true,
                    details ? "adaptive-monochrome-loses-opaque-detail" : null);
        } finally {
            source.recycle();
        }
    }

    private static boolean rectangularField(int[] pixels, int width, int height) {
        int inset = Math.max(1, Math.min(width, height) / 64);
        if (filledInterior(pixels, width, height, inset, 1)) return true;
        // Rounded tile corners/shadows do not prove that an inner field was removed.
        inset = Math.max(1, Math.min(width, height) / 8);
        return filledInterior(pixels, width, height, inset, 240);
    }

    private static boolean filledInterior(
            int[] pixels, int width, int height, int inset, int minimumAlpha) {
        for (int y = inset; y < height - inset; y++)
            for (int x = inset; x < width - inset; x++)
                if ((pixels[y * width + x] >>> 24) < minimumAlpha) return false;
        return true;
    }

    private static LauncherAppsIconResolution.Selection unavailable(String reason) {
        return new LauncherAppsIconResolution.Selection(null, reason);
    }
}
