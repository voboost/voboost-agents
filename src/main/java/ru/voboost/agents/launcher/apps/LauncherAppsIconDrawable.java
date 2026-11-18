package ru.voboost.agents.launcher.apps;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/** Uses the current OEM frame and colored icon silhouette without changing native geometry. */
final class LauncherAppsIconDrawable extends Drawable implements Drawable.Callback {
    private final Drawable icon;
    private final Drawable reference;
    private final Drawable frame;
    private final Drawable surface;
    private final Drawable silhouette;
    private final Drawable glyph;
    private final Bitmap material;
    private final boolean steelStyle;
    private final boolean authoredCoverage;
    private final boolean retainedBackground;
    private final boolean cacheable;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap pixels;
    private float scale = 1f;
    private float offsetX;
    private float offsetY;
    private boolean rendering;
    private boolean drawing;
    private boolean preparedWide;
    private boolean discardAfterDraw;

    LauncherAppsIconDrawable(Drawable icon, Drawable reference) {
        this(icon, reference, true);
    }

    LauncherAppsIconDrawable(Drawable icon, Drawable reference, boolean steelStyle) {
        this(icon, reference, steelStyle, null);
    }

    static final class NativeStyle {
        final Drawable frame;
        final Drawable surface;
        final Drawable silhouette;
        final Drawable glyph;
        final Bitmap material;

        NativeStyle(Drawable frame, Drawable surface, Drawable silhouette) {
            this(frame, surface, silhouette, null);
        }

        NativeStyle(Drawable frame, Drawable surface, Drawable silhouette, Drawable glyph) {
            this(frame, surface, silhouette, glyph, null);
        }

        NativeStyle(
                Drawable frame,
                Drawable surface,
                Drawable silhouette,
                Drawable glyph,
                Bitmap material) {
            this.material = material;
            this.glyph = glyph;
            this.frame = frame;
            this.surface = surface;
            this.silhouette = silhouette;
        }
    }

    LauncherAppsIconDrawable(
            Drawable icon, Drawable reference, boolean steelStyle, NativeStyle style) {
        this(icon, reference, steelStyle, style, false);
    }

    LauncherAppsIconDrawable(
            Drawable icon,
            Drawable reference,
            boolean steelStyle,
            NativeStyle style,
            boolean authoredCoverage) {
        this(icon, reference, steelStyle, style, authoredCoverage, false);
    }

    LauncherAppsIconDrawable(
            Drawable icon,
            Drawable reference,
            boolean steelStyle,
            NativeStyle style,
            boolean authoredCoverage,
            boolean retainedBackground) {
        this.retainedBackground = steelStyle && retainedBackground;
        this.authoredCoverage = steelStyle && authoredCoverage;
        if (icon == null || reference == null)
            throw new IllegalArgumentException("icon-reference-required");
        this.steelStyle = steelStyle;
        this.icon = copy(icon);
        this.reference = copy(reference);
        material = style == null ? null : style.material;
        frame = style == null ? null : copy(style.frame);
        surface = style == null ? null : copy(style.surface);
        silhouette = style == null ? null : copy(style.silhouette);
        glyph = !steelStyle || style == null || style.glyph == null ? null : copy(style.glyph);
        cacheable =
                this.icon != icon
                        && this.reference != reference
                        && (style == null
                                || (frame != style.frame
                                        && surface != style.surface
                                        && silhouette != style.silhouette
                                        && (!steelStyle
                                                || style.glyph == null
                                                || glyph != style.glyph)));
        if (this.icon != icon) this.icon.setCallback(this);
        if (this.reference != reference) this.reference.setCallback(this);
        if (style != null) {
            if (frame != style.frame) frame.setCallback(this);
            if (surface != style.surface) surface.setCallback(this);
            if (silhouette != style.silhouette) silhouette.setCallback(this);
            if (glyph != null && glyph != style.glyph) glyph.setCallback(this);
        }
    }

    private static Drawable copy(Drawable drawable) {
        ConstantState state = drawable.getConstantState();
        return state == null ? drawable : state.newDrawable().mutate();
    }

    @Override
    public synchronized void draw(Canvas canvas) {
        Rect bounds = new Rect(getBounds());
        if (bounds.isEmpty()) return;
        drawing = true;
        try {
            if (pixels == null || !cacheable) prepare(bounds.width(), bounds.height());
            int saved = canvas.save();
            try {
                canvas.translate(bounds.left + offsetX, bounds.top + offsetY);
                canvas.scale(scale, scale);
                canvas.drawBitmap(pixels, 0, 0, paint);
            } finally {
                canvas.restoreToCount(saved);
            }
        } finally {
            drawing = false;
            if (discardAfterDraw) {
                discardAfterDraw = false;
                releasePixels();
            }
        }
    }

    synchronized Bitmap preparedPixels(int width, int height) {
        prepare(width, height, true);
        int preparedWidth = preparedWide ? pixels.getWidth() : width;
        Bitmap result = Bitmap.createBitmap(preparedWidth, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        canvas.translate(offsetX, offsetY);
        canvas.scale(scale, scale);
        canvas.drawBitmap(pixels, 0, 0, paint);
        return result;
    }

    private void prepare(int width, int height) {
        prepare(width, height, false);
    }

    private void prepare(int width, int height, boolean allowWide) {
        rendering = true;
        preparedWide = false;
        Bitmap source = null;
        Bitmap nativePixels = null;
        Bitmap styled = null;
        Bitmap framePixels = null;
        Bitmap surfacePixels = null;
        Bitmap glyphPixels = null;
        boolean frameless = false;
        boolean enlargeSparse = false;
        boolean enlargeTall = false;
        boolean enlargeWide = false;
        int outputWidth = width;
        try {
            int sourceWidth = width, sourceHeight = height;
            if (!steelStyle && frame != null && icon.getClass() == BitmapDrawable.class) {
                Bitmap raw = ((BitmapDrawable) icon).getBitmap();
                if (raw != null
                        && !raw.isRecycled()
                        && raw.getWidth() <= 1024
                        && raw.getHeight() <= 1024) {
                    sourceWidth = raw.getWidth();
                    sourceHeight = raw.getHeight();
                }
            }
            source = render(icon, sourceWidth, sourceHeight, true);
            nativePixels = render(reference, width, height, false);
            Rect sourceBounds = occupied(source);
            Rect nativeBounds = occupied(nativePixels);
            if (frame != null) {
                framePixels = render(steelStyle ? frame : silhouette, width, height, false);
                if (steelStyle) {
                    surfacePixels = render(surface, width, height, false);
                    nativeBounds = occupied(surfacePixels);
                } else nativeBounds = core(framePixels);
            }
            if (steelStyle && frame != null && glyph != null && !retainedBackground) {
                glyphPixels = render(glyph, width, height, false);
                Rect glyphBounds = core(glyphPixels);
                if (!glyphBounds.isEmpty()) {
                    Bitmap raw =
                            icon instanceof BitmapDrawable
                                    ? ((BitmapDrawable) icon).getBitmap()
                                    : null;
                    Bitmap candidate =
                            raw != null && raw.getWidth() <= 1024 && raw.getHeight() <= 1024
                                    ? raw
                                    : source;
                    Bitmap extracted = extractFigure(candidate, authoredCoverage, width, height);
                    if (extracted != null) {
                        source.recycle();
                        source = extracted;
                        sourceBounds =
                                source.getWidth() <= candidate.getWidth()
                                                && source.getHeight() <= candidate.getHeight()
                                        ? occupied(source)
                                        : core(source, Math.max(1, (alphaMode(source) + 1) / 2));
                        // Standalone OEM artwork uses a larger envelope than framed Cloud Space.
                        int bodyWidth = Math.max(1, Math.round(width * 127f / 150f));
                        if (sourceBounds.width() > sourceBounds.height())
                            bodyWidth = Math.max(bodyWidth, width - 2);
                        int bodyHeight = Math.max(1, Math.round(height * 120f / 150f));
                        enlargeTall = sourceBounds.height() > sourceBounds.width();
                        enlargeWide =
                                allowWide && sourceBounds.width() >= sourceBounds.height() * 2;
                        if (enlargeWide) outputWidth = Math.round(width * 202f / 150f);
                        enlargeSparse = sparseEnclosedFigure(source, sourceBounds);
                        int left = (width - bodyWidth) / 2;
                        int top = (height - bodyHeight) / 2;
                        nativeBounds = new Rect(left, top, left + bodyWidth, top + bodyHeight);
                        frameless = true;
                    }
                }
            }
            if (steelStyle && framePixels != null && !frameless)
                nativeBounds = occupied(framePixels);
            if (steelStyle && frame == null)
                steel(source, nativePixels, sourceBounds, nativeBounds);
            scale = 1f;
            offsetX = offsetY = 0f;
            if (!sourceBounds.isEmpty() && !nativeBounds.isEmpty()) {
                scale =
                        (float) Math.max(nativeBounds.width(), nativeBounds.height())
                                / Math.max(sourceBounds.width(), sourceBounds.height());
                offsetX = nativeBounds.exactCenterX() - scale * sourceBounds.exactCenterX();
                offsetY = nativeBounds.exactCenterY() - scale * sourceBounds.exactCenterY();
            }
            if (frame != null && !sourceBounds.isEmpty() && !nativeBounds.isEmpty()) {
                if (steelStyle && frameless && authoredCoverage)
                    LauncherAppsMonochromeAlpha.normalize(source, sourceBounds);
                // Work at twice the target size only when authored pixels support it.
                int sampling =
                        steelStyle
                                        && frameless
                                        && authoredCoverage
                                        && sourceBounds.width()
                                                >= (enlargeWide
                                                                ? outputWidth
                                                                : nativeBounds.width())
                                                        * 2
                                        && (enlargeWide
                                                || sourceBounds.height()
                                                        >= nativeBounds.height() * 2)
                                ? 2
                                : 1;
                Rect sampledBounds =
                        new Rect(
                                nativeBounds.left * sampling,
                                nativeBounds.top * sampling,
                                nativeBounds.right * sampling,
                                nativeBounds.bottom * sampling);
                styled =
                        fit(
                                source,
                                sourceBounds,
                                sampledBounds,
                                width * sampling,
                                height * sampling,
                                !frameless);
                if (steelStyle) {
                    if (frameless) applyMaterial(styled, occupied(styled), 2 * sampling);
                    else nativeSteel(styled, framePixels, surfacePixels, material);
                } else {
                    // The captured colored silhouette supplies size and corner coverage.
                    nativeRound(styled, framePixels, nativeBounds);
                }
                if (enlargeSparse || enlargeTall) {
                    // Preserve the accepted lighting classification at its nominal geometry.
                    Bitmap enlarged =
                            fit(
                                    styled,
                                    occupied(styled),
                                    new Rect(
                                            sampling,
                                            sampling,
                                            (width - 1) * sampling,
                                            (height - 1) * sampling),
                                    width * sampling,
                                    height * sampling,
                                    true);
                    styled.recycle();
                    styled = enlarged;
                }
                if (enlargeWide) {
                    preparedWide = true;
                    Rect figure = occupied(styled);
                    int targetWidth = Math.round(width * 200f / 150f) * sampling;
                    int targetHeight =
                            Math.round(targetWidth * (float) figure.height() / figure.width());
                    Rect target =
                            new Rect(
                                    (outputWidth * sampling - targetWidth) / 2,
                                    (height * sampling - targetHeight) / 2,
                                    (outputWidth * sampling + targetWidth) / 2,
                                    (height * sampling + targetHeight) / 2);
                    Bitmap expanded =
                            fit(
                                    styled,
                                    figure,
                                    target,
                                    outputWidth * sampling,
                                    height * sampling,
                                    true);
                    styled.recycle();
                    styled = expanded;
                }
                if (steelStyle && frameless) {
                    Bitmap cleared = labelClearance(styled);
                    if (cleared != styled) {
                        styled.recycle();
                        styled = cleared;
                    }
                }
                if (sampling > 1) {
                    Bitmap reduced =
                            fit(
                                    styled,
                                    new Rect(0, 0, styled.getWidth(), styled.getHeight()),
                                    new Rect(0, 0, outputWidth, height),
                                    outputWidth,
                                    height,
                                    false);
                    styled.recycle();
                    styled = reduced;
                }
                source.recycle();
                source = styled;
                styled = null;
                scale = 1f;
                offsetX = offsetY = 0f;
            }
            releasePixels();
            pixels = source;
            source = null;
        } finally {
            if (source != null) source.recycle();
            if (nativePixels != null) nativePixels.recycle();
            if (styled != null) styled.recycle();
            if (framePixels != null) framePixels.recycle();
            if (surfacePixels != null) surfacePixels.recycle();
            if (glyphPixels != null) glyphPixels.recycle();
            rendering = false;
        }
    }

    /** Keep the native Music clearance while retaining figures that already fit. */
    static Bitmap labelClearance(Bitmap source) {
        int width = source.getWidth(), height = source.getHeight();
        Rect bounds = core(source, 32);
        if (bounds.isEmpty()) return source;
        // Native viewport: 150; label starts at 155; Music leaves 19 to its area.
        int top = Math.max(1, Math.round(height / 150f));
        int bottom = Math.round(height * (155f - 19f) / 150f);
        if (bounds.bottom <= bottom) return source;
        float scale = Math.min(1f, (float) (bottom - top) / bounds.height());
        float offsetX = width / 2f - scale * bounds.exactCenterX();
        float offsetY = bottom - scale * bounds.bottom;
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        if (scale < 1f) {
            int[] pixels = new int[width * height];
            source.getPixels(pixels, 0, width, 0, 0, width, height);
            result.setPixels(
                    LauncherAppsIconSampling.reduce(
                            pixels, width, height, width, height, scale, offsetX, offsetY, 0, 0,
                            width, height),
                    0,
                    width,
                    0,
                    0,
                    width,
                    height);
        } else {
            new Canvas(result).drawBitmap(source, offsetX, offsetY, null);
        }
        return result;
    }

    /** A thin enclosing contour needs more extent than a solid body of the same bounds. */
    private static boolean sparseEnclosedFigure(Bitmap source, Rect bounds) {
        int width = bounds.width(), height = bounds.height();
        if (width < 3 || height < 3 || width * 100 < height * 85 || height * 100 < width * 85)
            return false;
        int count = width * height;
        int[] pixels = new int[count];
        source.getPixels(pixels, 0, width, bounds.left, bounds.top, width, height);
        int filled = 0;
        for (int pixel : pixels) if ((pixel >>> 24) >= 128) filled++;
        if (filled * 100 >= count * 35) return false;
        boolean[] exterior = new boolean[count];
        int[] queue = new int[count];
        int end = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if ((x == 0 || x == width - 1 || y == 0 || y == height - 1)
                        && (pixels[index] >>> 24) < 128) {
                    exterior[index] = true;
                    queue[end++] = index;
                }
            }
        for (int start = 0; start < end; start++) {
            int index = queue[start], x = index % width, y = index / width;
            for (int direction = 0; direction < 4; direction++) {
                int nx = x + (direction == 0 ? -1 : direction == 1 ? 1 : 0);
                int ny = y + (direction == 2 ? -1 : direction == 3 ? 1 : 0);
                if (nx < 0 || nx >= width || ny < 0 || ny >= height) continue;
                int next = ny * width + nx;
                if (!exterior[next] && (pixels[next] >>> 24) < 128) {
                    exterior[next] = true;
                    queue[end++] = next;
                }
            }
        }
        int enclosed = count - filled - end;
        return enclosed * 100 >= count * 20;
    }

    private static Bitmap extractFigure(Bitmap candidate, boolean authored, int width, int height) {
        Bitmap first =
                authored
                        ? candidate.copy(Bitmap.Config.ARGB_8888, true)
                        : LauncherAppsAdaptiveForeground.coverage(
                                        candidate.copy(Bitmap.Config.ARGB_8888, false),
                                        "direct-icon")
                                .pixels;
        if (first == null) return null;
        Rect figure = core(first, Math.max(1, (alphaMode(first) + 1) / 2));
        float required =
                Math.min(
                        width * 127f / 150f / Math.max(1, figure.width()),
                        (figure.height() > figure.width() ? height - 2 : height * 120f / 150f)
                                / Math.max(1, figure.height()));
        if (required <= 1) return first;
        int extent = Math.max(candidate.getWidth(), candidate.getHeight());
        int workingExtent = Math.min(1024, Math.max(extent, Math.round(extent * required * 2)));
        Bitmap working =
                Bitmap.createScaledBitmap(
                        candidate,
                        Math.max(
                                1,
                                Math.round(candidate.getWidth() * (float) workingExtent / extent)),
                        Math.max(
                                1,
                                Math.round(candidate.getHeight() * (float) workingExtent / extent)),
                        true);
        try {
            Bitmap second =
                    authored
                            ? working.copy(Bitmap.Config.ARGB_8888, true)
                            : LauncherAppsAdaptiveForeground.coverage(
                                            working.copy(Bitmap.Config.ARGB_8888, false),
                                            "direct-icon-large")
                                    .pixels;
            if (second == null) return first;
            first.recycle();
            return second;
        } finally {
            working.recycle();
        }
    }

    private static Bitmap fit(Bitmap source, Rect bounds, Rect target) {
        return fit(source, bounds, target, source.getWidth(), source.getHeight(), true);
    }

    private static Bitmap fit(
            Bitmap source, Rect bounds, Rect target, int width, int height, boolean upscale) {
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        if (bounds.isEmpty() || target.isEmpty()) return result;
        boolean complete = false;
        try {
            float extent = Math.max(target.width(), target.height());
            float scale = extent / Math.max(bounds.width(), bounds.height());
            if (!upscale)
                scale =
                        Math.min(
                                1,
                                Math.min(
                                        (float) target.width() / bounds.width(),
                                        (float) target.height() / bounds.height()));
            float centerX = upscale ? target.exactCenterX() : width / 2f;
            float centerY = upscale ? target.exactCenterY() : height / 2f;
            float clipWidth = upscale ? extent : target.width();
            float clipHeight = upscale ? extent : target.height();
            if (scale < 1f) {
                int[] input = new int[source.getWidth() * source.getHeight()];
                source.getPixels(
                        input, 0, source.getWidth(), 0, 0, source.getWidth(), source.getHeight());
                int[] reduced =
                        LauncherAppsIconSampling.reduce(
                                input,
                                source.getWidth(),
                                source.getHeight(),
                                width,
                                height,
                                scale,
                                centerX - scale * bounds.exactCenterX(),
                                centerY - scale * bounds.exactCenterY(),
                                centerX - clipWidth / 2,
                                centerY - clipHeight / 2,
                                centerX + clipWidth / 2,
                                centerY + clipHeight / 2);
                result.setPixels(reduced, 0, width, 0, 0, width, height);
                complete = true;
                return result;
            }
            Canvas canvas = new Canvas(result);
            canvas.clipRect(
                    centerX - clipWidth / 2,
                    centerY - clipHeight / 2,
                    centerX + clipWidth / 2,
                    centerY + clipHeight / 2);
            canvas.translate(
                    centerX - scale * bounds.exactCenterX(),
                    centerY - scale * bounds.exactCenterY());
            canvas.scale(scale, scale);
            canvas.drawBitmap(
                    source, 0, 0, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            complete = true;
            return result;
        } finally {
            if (!complete) result.recycle();
        }
    }

    /** Native alpha defines the radius; the app's RGB remains untouched. */
    private static void nativeRound(Bitmap source, Bitmap nativePixels, Rect target) {
        int threshold = Math.max(1, (alphaMode(nativePixels) + 3) / 4);
        Rect body = core(nativePixels);
        int width = nativePixels.getWidth(), height = nativePixels.getHeight();
        int[] nativeCoverage = new int[width * height];
        nativePixels.getPixels(nativeCoverage, 0, width, 0, 0, width, height);
        int[] edgeCoverage =
                LauncherAppsIconSampling.cornerCoverage(nativeCoverage, width, height, threshold);
        Bitmap coverage = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        coverage.setPixels(edgeCoverage, 0, width, 0, 0, width, height);
        Bitmap mask;
        try {
            // Preserve the body geometry while retaining its original subpixel corner coverage.
            mask = fit(coverage, body, target);
        } finally {
            coverage.recycle();
        }
        try {
            for (int y = 0; y < source.getHeight(); y++) {
                for (int x = 0; x < source.getWidth(); x++) {
                    int pixel = source.getPixel(x, y);
                    int alpha = (pixel >>> 24) * (mask.getPixel(x, y) >>> 24) / 255;
                    source.setPixel(x, y, (alpha << 24) | (pixel & 0xffffff));
                }
            }
        } finally {
            mask.recycle();
        }
    }

    /** Keeps the OEM frame's actual light, rim and texture instead of synthesizing a gradient. */
    private static void nativeSteel(Bitmap source, Bitmap nativeFrame, Bitmap nativeSurface) {
        nativeSteel(source, nativeFrame, nativeSurface, null);
    }

    private static void nativeSteel(
            Bitmap source, Bitmap nativeFrame, Bitmap nativeSurface, Bitmap preparedMaterial) {
        Bitmap material =
                (preparedMaterial != null
                                        && preparedMaterial.getWidth() == nativeFrame.getWidth()
                                        && preparedMaterial.getHeight() == nativeFrame.getHeight()
                                ? preparedMaterial
                                : nativeFrame)
                        .copy(Bitmap.Config.ARGB_8888, true);
        Bitmap coverage = null;
        try {
            int surfaceAlpha = alphaMode(nativeSurface);
            int materialAlpha = Math.max(1, alphaMode(nativeFrame));
            // Folder artwork has translucent reflection alpha; the app surface owns coverage.
            for (int y = 0; y < nativeSurface.getHeight(); y++) {
                for (int x = 0; x < nativeSurface.getWidth(); x++) {
                    int pixel = nativeSurface.getPixel(x, y);
                    int alpha = Math.min(surfaceAlpha, pixel >>> 24);
                    nativeSurface.setPixel(x, y, (alpha << 24) | (pixel & 0xffffff));
                }
            }
            coverage = nativeSurface.copy(Bitmap.Config.ARGB_8888, true);
            int symbol = 0;
            double brightest = -1;
            for (int y = 0; y < nativeSurface.getHeight(); y++) {
                for (int x = 0; x < nativeSurface.getWidth(); x++) {
                    int pixel = nativeSurface.getPixel(x, y);
                    if ((pixel >>> 24) < surfaceAlpha) continue;
                    if (luminance(pixel) > brightest) {
                        brightest = luminance(pixel);
                        symbol = pixel;
                    }
                }
            }
            // Retained icon backgrounds must not paint over the OEM material.
            // Opaque modal tone excludes antialiased corners and minority logo details.
            int[] counts = new int[32];
            double[] totals = new double[32];
            double minimum = 255, maximum = 0;
            for (int y = 0; y < source.getHeight(); y++) {
                for (int x = 0; x < source.getWidth(); x++) {
                    int pixel = source.getPixel(x, y);
                    if ((pixel >>> 24) < 240) continue;
                    double value = luminance(pixel);
                    int bin = Math.min(31, (int) value / 8);
                    counts[bin]++;
                    totals[bin] += value;
                    maximum = Math.max(maximum, value);
                    minimum = Math.min(minimum, value);
                }
            }
            int background = 0;
            for (int bin = 1; bin < counts.length; bin++)
                if (counts[bin] > counts[background]) background = bin;
            double field = counts[background] == 0 ? 0 : totals[background] / counts[background];
            boolean hasFigure = maximum - field > 16;
            if (hasFigure) minimum = field;
            for (int y = 0; y < source.getHeight(); y++) {
                for (int x = 0; x < source.getWidth(); x++) {
                    int base = material.getPixel(x, y);
                    int baseAlpha = nativeFrame.getPixel(x, y) >>> 24;
                    if (baseAlpha == 0) {
                        source.setPixel(x, y, 0);
                        continue;
                    }
                    int pixel = source.getPixel(x, y);
                    double value = luminance(pixel);
                    double detail =
                            maximum > minimum
                                    ? Math.max(0, (value - minimum - 0.001) / (maximum - minimum))
                                    : value / 255;
                    detail = Math.max(0, Math.min(1, detail)) * (pixel >>> 24) / 255.0;
                    // The authored mark may change the interior, never the native outer rim.
                    if (!insideContour(nativeFrame, x, y)) detail = 0;
                    int alpha = coverage.getPixel(x, y) >>> 24;
                    // Dark authored details are contrast below the modal field, not background.
                    // Preserve the native rim and soften antialiased author coverage; retain
                    // some metal light even for a fully black internal detail.
                    double dark =
                            insideContour(nativeFrame, x, y)
                                    ? Math.min(
                                                    .75,
                                                    Math.max(
                                                            0,
                                                            (field - value - 16)
                                                                    / Math.max(48, field)))
                                            * (pixel >>> 24)
                                            / 255.0
                                    : 0;
                    // The folder reflection and app surface have different corner extents.
                    // Normalize its translucent body before combining coverage so no dark
                    // inner arc remains between the bright rim and the opaque app surface.
                    // Low-alpha edge samples keep their native proportional antialiasing.
                    int bodyAlpha =
                            Math.min(surfaceAlpha, baseAlpha * surfaceAlpha / materialAlpha);
                    alpha =
                            Math.max(
                                    Math.max(baseAlpha, bodyAlpha),
                                    channel(alpha + (255 - alpha) * detail));
                    source.setPixel(
                            x,
                            y,
                            (alpha << 24)
                                    | (blend(base, symbol, 16, detail, dark) << 16)
                                    | (blend(base, symbol, 8, detail, dark) << 8)
                                    | blend(base, symbol, 0, detail, dark));
                }
            }
        } finally {
            material.recycle();
            if (coverage != null) coverage.recycle();
        }
    }

    /** Applies the generated fixed OEM material; native resources only supply geometry. */
    private static void applyMaterial(
            Bitmap source,
            Bitmap ignoredMaterial,
            Rect bounds,
            Rect ignoredBounds,
            Bitmap ignoredAtlas) {
        applyMaterial(source, bounds, 2);
    }

    private static void applyMaterial(Bitmap source, Rect bounds, int edgePixels) {
        if (bounds.isEmpty()) return;
        double low = LauncherAppsStockMetalPalette.LOW;
        double middle = LauncherAppsStockMetalPalette.MIDDLE;
        double high = LauncherAppsStockMetalPalette.HIGH;
        double flatValue = LauncherAppsStockMetalPalette.FLAT;
        int width = source.getWidth(), height = source.getHeight();
        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        double minimum = 255, maximum = 0;
        int dominant = alphaMode(source);
        for (int y = bounds.top; y < bounds.bottom; y++)
            for (int x = bounds.left; x < bounds.right; x++) {
                int pixel = pixels[y * width + x];
                int alpha = pixel >>> 24;
                // Stable translucent interiors can encode authored folds. Modal alpha alone
                // discards those planes, while a changing edge alpha is only silhouette AA.
                if (alpha < Math.max(1, dominant / 4)
                        || x == 0
                        || x == width - 1
                        || y == 0
                        || y == height - 1
                        || Math.abs((pixels[y * width + x - 1] >>> 24) - alpha) > 2
                        || Math.abs((pixels[y * width + x + 1] >>> 24) - alpha) > 2
                        || Math.abs((pixels[(y - 1) * width + x] >>> 24) - alpha) > 2
                        || Math.abs((pixels[(y + 1) * width + x] >>> 24) - alpha) > 2) continue;
                minimum = Math.min(minimum, luminance(pixel));
                maximum = Math.max(maximum, luminance(pixel));
            }
        if (minimum > maximum)
            for (int pixel : pixels)
                if ((pixel >>> 24) >= dominant) {
                    minimum = Math.min(minimum, luminance(pixel));
                    maximum = Math.max(maximum, luminance(pixel));
                }
        // Two encoded luminance levels can be round-trip premultiplication noise. A flat
        // authored fill must not amplify that noise into the complete OEM detail range.
        boolean authoredDetail = maximum - minimum > 2;
        LauncherAppsMetalLighting.Field lighting =
                LauncherAppsMetalLighting.capture(pixels, width, height, edgePixels);
        LauncherAppsMetalAccents.Selection selection =
                LauncherAppsMetalAccents.select(pixels, width, height);
        double accentMass = 0;
        for (float weight : selection.mask) accentMass += weight;
        ru.voboost.agents.AgentDiagnostics.debug(
                "launcher-apps",
                "icon.material",
                "source",
                "width",
                width,
                "height",
                height,
                "source_hash",
                Integer.toHexString(java.util.Arrays.hashCode(pixels)),
                "minimum_y",
                minimum,
                "maximum_y",
                maximum,
                "authored_detail",
                authoredDetail,
                "accent_mass",
                accentMass,
                "authored_planes",
                selection.planes,
                "alpha_mode",
                dominant,
                "low_y",
                low,
                "high_y",
                high,
                "flat_y",
                flatValue);
        double coverageMass = 0, rimMass = 0, broadMass = 0, flatMass = 0;
        for (int i = 0; i < pixels.length; i++) {
            coverageMass += lighting.coverage[i];
            rimMass += lighting.rim[i];
            broadMass += lighting.broad[i];
            flatMass += selection.flat[i];
        }
        ru.voboost.agents.AgentDiagnostics.debug(
                "launcher-apps",
                "icon.material.light",
                "source",
                "source_hash",
                Integer.toHexString(java.util.Arrays.hashCode(pixels)),
                "edge_pixels",
                edgePixels,
                "coverage_mass",
                coverageMass,
                "rim_mass",
                rimMass,
                "broad_mass",
                broadMass,
                "flat_mass",
                flatMass);
        int flatTop = height, flatBottom = -1;
        for (int i = 0; i < selection.flat.length; i++) {
            if (selection.flat[i] <= 0) continue;
            flatTop = Math.min(flatTop, i / width);
            flatBottom = Math.max(flatBottom, i / width);
        }
        float[] accents = selection.mask;
        float[] accentLight = LauncherAppsMetalAccents.light(accents, width, height);
        for (int y = bounds.top; y < bounds.bottom; y++)
            for (int x = bounds.left; x < bounds.right; x++) {
                int index = y * width + x, pixel = pixels[index];
                if ((pixel >>> 24) == 0) continue;
                double value = flatValue;
                double reflection = 1;
                if (authoredDetail) {
                    double normalized =
                            Math.max(
                                    0,
                                    Math.min(
                                            1, (luminance(pixel) - minimum) / (maximum - minimum)));
                    value = high > low ? low + (high - low) * normalized : middle * normalized;
                    // The author's dark planes face away from the source; a silhouette rim
                    // must not paint them white merely because their outer contour faces left.
                    if (selection.planes) {
                        double facing = Math.max(0, Math.min(1, (normalized - .55) / .35));
                        reflection = facing * facing * (3 - 2 * facing);
                    }
                }
                double bodyFactor = lighting.body(x, y);
                double faceShadow = lighting.shadow[index];
                // One continuous material owns brightness; shadow changes its chroma only.
                double materialShadow = faceShadow;
                double body = value * bodyFactor;
                if (authoredDetail && high > 0 && body > .75 * high) {
                    double shoulder = .25 * high;
                    body = .75 * high + shoulder * -Math.expm1(-(body - .75 * high) / shoulder);
                }
                // Authored white artwork already occupies the bright end of the range.
                // Give it a soft shoulder instead of multiplying it into clipped white;
                // dark/mid-tone details retain the accepted OEM material unchanged.
                double lightSource = Math.max(0, Math.min(1, (luminance(pixel) - 180) / 32));
                double lightGain = 1 - .18 * lightSource * lightSource;

                double accent = accents[index];
                // An authored faceted object already carries its plane geometry; do not
                // inflate that plane with another contour-derived relief.
                double accentValue =
                        selection.planes
                                ? 232 * Math.max(.74, Math.min(1.14, bodyFactor)) / 1.14
                                : accentLight[index];
                // One exterior reflection. A raised detail owns its own surface normals
                // and must not receive another white silhouette on top of that relief.
                double rim =
                        (1 - (1 - .70 * lighting.rim[index]) * (1 - .46 * lighting.broad[index]))
                                * reflection
                                * (1 - accent);
                double sourceWeight = (pixel >>> 24) / 255.0 * (1 - rim);
                double whiteWeight = lighting.coverage[index] * rim;
                double outOpacity = sourceWeight + whiteWeight;
                double whiteFraction = outOpacity == 0 ? 0 : whiteWeight / outOpacity;
                int color = channel(255 * outOpacity) << 24;
                for (int c = 0; c < 3; c++) {
                    double base = body * lightGain;
                    // A restrained metal reflection continues down the side; white rim
                    // remains independently bounded to the upper part of the surface.
                    double edge = lighting.edge[index] * reflection * (1 - accent);
                    base += (Math.max(base, 152) - base) * edge;
                    double reflected =
                            outOpacity == 0
                                    ? 0
                                    : (base * sourceWeight + 255 * whiteWeight) / outOpacity;
                    // Do not clamp to the old body's brightness: the lower hemisphere
                    // must be allowed to become darker as well as brighter.
                    double surface = reflected + (accentValue - reflected) * accent;
                    surface = LauncherAppsMetalAccents.emphasize(surface, selection.bright[index]);
                    color |= channel(surface) << (16 - c * 8);
                }
                double accentHighlight = Math.max(0, Math.min(1, (accentValue - 145) / 90));
                accentHighlight *= accentHighlight * (3 - 2 * accentHighlight);
                double accentShade = Math.max(0, Math.min(1, (175 - accentValue) / 85));
                accentShade *= accentShade * (3 - 2 * accentShade);
                double highlight = 1 - (1 - whiteFraction) * (1 - accent * accentHighlight);
                double shade = materialShadow * (1 - accent) + accent * accentShade;
                int shaded =
                        LauncherAppsMetalPalette.tint(color, shade * (1 - highlight), highlight);
                if (accent > 0 && !selection.planes) {
                    int reference = LauncherAppsMetalAccents.tint(shaded);
                    int colored = shaded & 0xff000000;
                    for (int shift = 16; shift >= 0; shift -= 8) {
                        int from = (shaded >>> shift) & 255;
                        int to = (reference >>> shift) & 255;
                        colored |= channel(from + (to - from) * accent) << shift;
                    }
                    shaded = colored;
                }
                double flat = selection.flat[index];
                if (flat > 0) {
                    int white = shaded & 0xff000000;
                    int detailColor =
                            LauncherAppsMetalAccents.flatColor(
                                    flatBottom > flatTop
                                            ? (double) (y - flatTop) / (flatBottom - flatTop)
                                            : 0);
                    for (int shift = 16; shift >= 0; shift -= 8) {
                        int from = (shaded >>> shift) & 255;
                        int to = (detailColor >>> shift) & 255;
                        white |= channel(from + (to - from) * flat) << shift;
                    }
                    shaded = white;
                }
                pixels[index] = shaded;
            }
        source.setPixels(pixels, 0, width, 0, 0, width, height);
    }

    private static boolean insideContour(Bitmap frame, int x, int y) {
        return x > 0
                && y > 0
                && x + 1 < frame.getWidth()
                && y + 1 < frame.getHeight()
                && (frame.getPixel(x - 1, y) >>> 24) != 0
                && (frame.getPixel(x + 1, y) >>> 24) != 0
                && (frame.getPixel(x, y - 1) >>> 24) != 0
                && (frame.getPixel(x, y + 1) >>> 24) != 0;
    }

    private static int blend(int base, int symbol, int shift, double detail, double dark) {
        double channel = ((base >> shift) & 255) * (1 - dark);
        return channel(channel + (((symbol >> shift) & 255) - channel) * detail);
    }

    private static int alphaMode(Bitmap bitmap) {
        int[] count = new int[256];
        for (int y = 0; y < bitmap.getHeight(); y++) {
            for (int x = 0; x < bitmap.getWidth(); x++) count[bitmap.getPixel(x, y) >>> 24]++;
        }
        int mode = 1;
        for (int alpha = 2; alpha < count.length; alpha++) {
            if (count[alpha] > count[mode]) mode = alpha;
        }
        return mode;
    }

    private Bitmap render(Drawable drawable, int width, int height, boolean preserveAspect) {
        Rect previousBounds = new Rect(drawable.getBounds());
        int[] previousState = drawable.getState();
        int previousLevel = drawable.getLevel();
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        boolean complete = false;
        try {
            int drawnWidth = width;
            int drawnHeight = height;
            int intrinsicWidth = drawable.getIntrinsicWidth();
            int intrinsicHeight = drawable.getIntrinsicHeight();
            if (preserveAspect && intrinsicWidth > 0 && intrinsicHeight > 0) {
                if ((long) intrinsicWidth * height > (long) intrinsicHeight * width) {
                    drawnHeight =
                            Math.max(
                                    1,
                                    Math.round((float) width * intrinsicHeight / intrinsicWidth));
                } else {
                    drawnWidth =
                            Math.max(
                                    1,
                                    Math.round((float) height * intrinsicWidth / intrinsicHeight));
                }
            }
            try {
                drawable.setBounds(0, 0, drawnWidth, drawnHeight);
                drawable.setState(getState());
                drawable.setLevel(getLevel());
                drawable.draw(new Canvas(bitmap));
            } finally {
                drawable.setBounds(previousBounds);
                drawable.setState(previousState);
                drawable.setLevel(previousLevel);
            }
            complete = true;
            return bitmap;
        } finally {
            if (!complete) bitmap.recycle();
        }
    }

    /** Ignore the OEM shadow while retaining the actual colored tile body. */
    private static Rect core(Bitmap bitmap) {
        return core(bitmap, Math.max(1, (alphaMode(bitmap) + 3) / 4));
    }

    private static Rect core(Bitmap bitmap, int threshold) {
        Rect bounds = new Rect(bitmap.getWidth(), bitmap.getHeight(), 0, 0);
        for (int y = 0; y < bitmap.getHeight(); y++) {
            for (int x = 0; x < bitmap.getWidth(); x++) {
                if ((bitmap.getPixel(x, y) >>> 24) < threshold) continue;
                bounds.left = Math.min(bounds.left, x);
                bounds.top = Math.min(bounds.top, y);
                bounds.right = Math.max(bounds.right, x + 1);
                bounds.bottom = Math.max(bounds.bottom, y + 1);
            }
        }
        return bounds;
    }

    private static Rect occupied(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] row = new int[width];
        Rect bounds = new Rect(width, height, 0, 0);
        for (int y = 0; y < height; y++) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1);
            for (int x = 0; x < width; x++) {
                if ((row[x] >>> 24) == 0) continue;
                bounds.left = Math.min(bounds.left, x);
                bounds.top = Math.min(bounds.top, y);
                bounds.right = Math.max(bounds.right, x + 1);
                bounds.bottom = Math.max(bounds.bottom, y + 1);
            }
        }
        return bounds;
    }

    /** Uses fixed material when no native authored frame is available. */
    private static void steel(
            Bitmap source, Bitmap nativePixels, Rect sourceBounds, Rect nativeBounds) {
        if (sourceBounds.isEmpty() || nativeBounds.isEmpty()) return;
        applyMaterial(source, sourceBounds, 2);
    }

    private static double luminance(int pixel) {
        return 0.2126 * ((pixel >> 16) & 255)
                + 0.7152 * ((pixel >> 8) & 255)
                + 0.0722 * (pixel & 255);
    }

    private static int channel(double value) {
        return Math.max(0, Math.min(255, (int) Math.round(value)));
    }

    private synchronized void invalidatePixels() {
        if (drawing) discardAfterDraw = true;
        else releasePixels();
        invalidateSelf();
    }

    synchronized void release() {
        if (icon.getCallback() == this) icon.setCallback(null);
        if (reference.getCallback() == this) reference.setCallback(null);
        if (frame != null) {
            if (frame.getCallback() == this) frame.setCallback(null);
            if (surface.getCallback() == this) surface.setCallback(null);
            if (silhouette.getCallback() == this) silhouette.setCallback(null);
            if (glyph != null && glyph.getCallback() == this) glyph.setCallback(null);
        }
        invalidatePixels();
    }

    private void releasePixels() {
        if (pixels != null) {
            pixels.recycle();
            pixels = null;
        }
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        invalidatePixels();
    }

    @Override
    protected boolean onStateChange(int[] state) {
        invalidatePixels();
        return isStateful();
    }

    @Override
    protected boolean onLevelChange(int level) {
        invalidatePixels();
        return true;
    }

    @Override
    public boolean isStateful() {
        return icon.isStateful()
                || reference.isStateful()
                || (frame != null
                        && (frame.isStateful()
                                || surface.isStateful()
                                || silhouette.isStateful()
                                || (glyph != null && glyph.isStateful())));
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return paint.getAlpha();
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public void invalidateDrawable(Drawable who) {
        if (!rendering) invalidatePixels();
    }

    @Override
    public void scheduleDrawable(Drawable who, Runnable what, long when) {
        scheduleSelf(what, when);
    }

    @Override
    public void unscheduleDrawable(Drawable who, Runnable what) {
        unscheduleSelf(what);
    }
}
