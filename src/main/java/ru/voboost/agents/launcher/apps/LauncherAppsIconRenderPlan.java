package ru.voboost.agents.launcher.apps;

import java.security.MessageDigest;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/** Immutable OEM pixel snapshots; theme Drawable callbacks never cross to the catalog worker. */
final class LauncherAppsIconRenderPlan {
    interface Source {
        Bitmap load() throws Throwable;

        default boolean authoredCoverage() {
            return false;
        }

        default boolean retainedBackground() {
            return false;
        }
    }

    private final Resources resources;
    private final Bitmap reference, frame, surface, silhouette, glyph, material;
    private final int width, height;
    private final boolean steel;
    private final String identity;

    LauncherAppsIconRenderPlan(
            Resources resources,
            Bitmap reference,
            Bitmap frame,
            Bitmap surface,
            Bitmap silhouette,
            int width,
            int height,
            boolean steel,
            String themeIdentity,
            String densityIdentity) {
        this(
                resources,
                reference,
                frame,
                surface,
                silhouette,
                width,
                height,
                steel,
                themeIdentity,
                densityIdentity,
                steel ? 0 : 1);
    }

    LauncherAppsIconRenderPlan(
            Resources resources,
            Bitmap reference,
            Bitmap frame,
            Bitmap surface,
            Bitmap silhouette,
            int width,
            int height,
            boolean steel,
            String themeIdentity,
            String densityIdentity,
            int screenId) {
        this(
                resources,
                reference,
                frame,
                surface,
                silhouette,
                width,
                height,
                steel,
                themeIdentity,
                densityIdentity,
                screenId,
                null);
    }

    LauncherAppsIconRenderPlan(
            Resources resources,
            Bitmap reference,
            Bitmap frame,
            Bitmap surface,
            Bitmap silhouette,
            int width,
            int height,
            boolean steel,
            String themeIdentity,
            String densityIdentity,
            int screenId,
            Bitmap glyph) {
        this(
                resources,
                reference,
                frame,
                surface,
                silhouette,
                width,
                height,
                steel,
                themeIdentity,
                densityIdentity,
                screenId,
                glyph,
                null);
    }

    LauncherAppsIconRenderPlan(
            Resources resources,
            Bitmap reference,
            Bitmap frame,
            Bitmap surface,
            Bitmap silhouette,
            int width,
            int height,
            boolean steel,
            String themeIdentity,
            String densityIdentity,
            int screenId,
            Bitmap glyph,
            Bitmap ignoredMaterial) {
        if (screenId != 0 && screenId != 1)
            throw new IllegalArgumentException("physical-screen-required");
        if (resources == null
                || reference == null
                || ((frame != null || surface != null || silhouette != null)
                        && (frame == null || surface == null || silhouette == null))
                || width <= 0
                || height <= 0)
            throw new IllegalArgumentException("complete-native-icon-plan-required");
        this.resources = resources;
        this.reference = freeze(reference);
        this.frame = frame == null ? null : freeze(frame);
        this.surface = surface == null ? null : freeze(surface);
        this.silhouette = silhouette == null ? null : freeze(silhouette);
        this.glyph = !steel || glyph == null ? null : freeze(glyph);
        this.material =
                !steel || this.frame == null ? null : prepareMaterial(this.frame, this.surface);
        this.width = width;
        this.height = height;
        this.steel = steel;
        // Names and physical screens are publication metadata, not pixel inputs.
        // A native frame replaces reference geometry; color uses only its silhouette.
        identity =
                LauncherAppsIconCache.key(
                        width + "x" + height,
                        String.valueOf(ru.voboost.agents.AgentEntry.codeGenerationId()),
                        steel ? "metal-stock-fixed-material-v47" : "color",
                        fingerprint(steel && this.frame == null ? this.reference : null),
                        fingerprint(steel ? this.frame : null),
                        fingerprint(steel && this.frame != null ? this.surface : null),
                        steel ? "no-color-mask" : colorMaskFingerprint(),
                        fingerprint(steel && this.frame != null ? this.glyph : null),
                        steel ? LauncherAppsStockMetalPalette.VERSION : fingerprint(null));
    }

    private String colorMaskFingerprint() {
        Bitmap white = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        white.eraseColor(0xffffffff);
        Bitmap mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        LauncherAppsIconDrawable drawable =
                new LauncherAppsIconDrawable(
                        new BitmapDrawable(resources, white),
                        new BitmapDrawable(resources, reference),
                        false,
                        nativeStyle());
        try {
            drawable.setBounds(0, 0, width, height);
            drawable.draw(new Canvas(mask));
            return fingerprint(mask);
        } finally {
            drawable.release();
            white.recycle();
            mask.recycle();
        }
    }

    void invalidate(
            LauncherAppsIconCache cache,
            String packageIdentity,
            LauncherAppsIconCache.Publication publication) {
        cache.invalidate(LauncherAppsIconCache.key(packageIdentity, identity), publication);
    }

    Prepared prepare(
            LauncherAppsIconCache cache,
            String packageComponentVersionUpdateIconIdentity,
            final Source source,
            LauncherAppsIconCache.Publication publication)
            throws Throwable {
        String key = LauncherAppsIconCache.key(packageComponentVersionUpdateIconIdentity, identity);
        LauncherAppsIconCache.Result result =
                cache.prepare(
                        key,
                        new LauncherAppsIconCache.Renderer() {
                            @Override
                            public Bitmap render() throws Throwable {
                                Bitmap bitmap = source.load();
                                if (bitmap == null || bitmap.isRecycled() || !occupied(bitmap))
                                    throw new IllegalStateException("icon-source-unavailable");
                                LauncherAppsIconDrawable drawable =
                                        new LauncherAppsIconDrawable(
                                                new BitmapDrawable(resources, freeze(bitmap)),
                                                new BitmapDrawable(resources, reference),
                                                steel,
                                                nativeStyle(),
                                                source.authoredCoverage(),
                                                source.retainedBackground());
                                Bitmap pixels;
                                try {
                                    pixels = drawable.preparedPixels(width, height);
                                } finally {
                                    drawable.release();
                                }
                                if (!occupied(pixels)) {
                                    pixels.recycle();
                                    throw new IllegalStateException("empty-rendered-icon");
                                }
                                return pixels;
                            }
                        },
                        publication);
        return result == null
                ? null
                : new Prepared(
                        resources,
                        result.pixels,
                        key,
                        result.source,
                        packageComponentVersionUpdateIconIdentity,
                        identity,
                        result.elapsedNanos);
    }

    boolean metal() {
        return steel && glyph != null;
    }

    Bitmap metalSourcePixels(Drawable drawable) {
        if (drawable instanceof BitmapDrawable) {
            Bitmap raw = ((BitmapDrawable) drawable).getBitmap();
            if (raw.getWidth() <= 1024
                    && raw.getHeight() <= 1024
                    && raw.getDensity() == Bitmap.DENSITY_NONE)
                return raw.copy(Bitmap.Config.ARGB_8888, false);
        }
        return null;
    }

    Bitmap sourcePixels(Drawable drawable) {
        int drawnWidth = width, drawnHeight = height;
        int intrinsicWidth = drawable.getIntrinsicWidth(),
                intrinsicHeight = drawable.getIntrinsicHeight();
        if (intrinsicWidth > 0 && intrinsicHeight > 0) {
            if ((long) intrinsicWidth * height > (long) intrinsicHeight * width)
                drawnHeight =
                        Math.max(1, Math.round((float) width * intrinsicHeight / intrinsicWidth));
            else
                drawnWidth =
                        Math.max(1, Math.round((float) height * intrinsicWidth / intrinsicHeight));
        }
        int resolution = LauncherAppsColorResolution.extent(drawable, Math.max(width, height));
        if (resolution > Math.max(width, height)) {
            drawnWidth =
                    Math.max(
                            1,
                            Math.round(drawnWidth * (float) resolution / Math.max(width, height)));
            drawnHeight =
                    Math.max(
                            1,
                            Math.round(drawnHeight * (float) resolution / Math.max(width, height)));
        }
        Bitmap pixels =
                Bitmap.createBitmap(
                        Math.max(width, drawnWidth),
                        Math.max(height, drawnHeight),
                        Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, drawnWidth, drawnHeight);
        drawable.draw(new Canvas(pixels));
        return pixels;
    }

    private LauncherAppsIconDrawable.NativeStyle nativeStyle() {
        return frame == null
                ? null
                : new LauncherAppsIconDrawable.NativeStyle(
                        new BitmapDrawable(resources, frame),
                        new BitmapDrawable(resources, surface),
                        new BitmapDrawable(resources, silhouette),
                        glyph == null ? null : new BitmapDrawable(resources, glyph),
                        material);
    }

    Drawable dynamic(Drawable source) {
        return new LauncherAppsIconDrawable(
                source, new BitmapDrawable(resources, reference), steel, nativeStyle());
    }

    /** Marker prevents the bind target from transforming pixels a second time. */
    static final class Prepared extends BitmapDrawable {
        private final String packageName;
        private final long generation;
        private final int screen;
        final String cacheKey, cacheSource, sourceIdentity, styleIdentity;
        final long prepareNanos;
        private boolean firstDraw = true;

        Prepared(Resources resources, Bitmap pixels) {
            this(resources, pixels, null, -1, -1, null, null, null, null, 0);
        }

        Prepared(
                Resources resources,
                Bitmap pixels,
                String packageName,
                long generation,
                int screen) {
            this(resources, pixels, packageName, generation, screen, null, null, null, null, 0);
        }

        Prepared(
                Resources resources,
                Bitmap pixels,
                String cacheKey,
                String cacheSource,
                String sourceIdentity,
                String styleIdentity,
                long prepareNanos) {
            this(
                    resources,
                    pixels,
                    null,
                    -1,
                    -1,
                    cacheKey,
                    cacheSource,
                    sourceIdentity,
                    styleIdentity,
                    prepareNanos);
        }

        private final Receipt receipt;

        private static final class Receipt {
            final long preparedAt, generation;
            final int screen, pid;
            final String boot, start, code, packageName;

            Receipt(String packageName, long generation, int screen, long preparedAt) {
                this.packageName = packageName;
                this.generation = generation;
                this.screen = screen;
                this.preparedAt = preparedAt;
                boot = LauncherAppsIconProcess.BOOT_ID;
                start = LauncherAppsIconProcess.START_TICKS;
                pid = android.os.Process.myPid();
                code = ru.voboost.agents.AgentEntry.codeGenerationId();
            }
        }

        private Prepared(
                Resources resources,
                Bitmap pixels,
                String packageName,
                long generation,
                int screen,
                String cacheKey,
                String cacheSource,
                String sourceIdentity,
                String styleIdentity,
                long prepareNanos) {
            this(
                    resources,
                    pixels,
                    packageName,
                    generation,
                    screen,
                    cacheKey,
                    cacheSource,
                    sourceIdentity,
                    styleIdentity,
                    prepareNanos,
                    null);
        }

        private Prepared(
                Resources resources,
                Bitmap pixels,
                String packageName,
                long generation,
                int screen,
                String cacheKey,
                String cacheSource,
                String sourceIdentity,
                String styleIdentity,
                long prepareNanos,
                Receipt receipt) {
            super(resources, pixels);
            this.receipt = receipt;
            this.cacheKey = cacheKey;
            this.cacheSource = cacheSource;
            this.sourceIdentity = sourceIdentity;
            this.styleIdentity = styleIdentity;
            this.prepareNanos = prepareNanos;
            this.packageName = packageName;
            this.generation = generation;
            this.screen = screen;
        }

        Prepared bound(Resources resources, String packageName, long generation, int screen) {
            return new Prepared(
                    resources,
                    getBitmap(),
                    packageName,
                    generation,
                    screen,
                    cacheKey,
                    cacheSource,
                    sourceIdentity,
                    styleIdentity,
                    prepareNanos,
                    receipt);
        }

        Prepared published(
                Resources resources,
                String packageName,
                long generation,
                int screen,
                long preparedAt) {
            return new Prepared(
                    resources,
                    getBitmap(),
                    packageName,
                    generation,
                    screen,
                    cacheKey,
                    cacheSource,
                    sourceIdentity,
                    styleIdentity,
                    prepareNanos,
                    new Receipt(packageName, generation, screen, preparedAt));
        }

        @Override
        public void draw(Canvas canvas) {
            long started = System.nanoTime();
            long drawStarted = android.os.SystemClock.elapsedRealtime();
            super.draw(canvas);
            if (firstDraw && packageName != null) {
                firstDraw = false;
                if (receipt != null)
                    ru.voboost.agents.AgentDiagnostics.launcherPreparedDraw(
                            "boot_id",
                            receipt.boot,
                            "target_pid",
                            receipt.pid,
                            "process_start_ticks",
                            receipt.start,
                            "code_generation",
                            receipt.code,
                            "package_name",
                            receipt.packageName,
                            "generation",
                            receipt.generation,
                            "screen",
                            receipt.screen,
                            "cache_key",
                            cacheKey,
                            "cache_source",
                            cacheSource,
                            "source_identity",
                            sourceIdentity,
                            "style_identity",
                            styleIdentity,
                            "prepared_at_boot_ms",
                            receipt.preparedAt,
                            "draw_started_at_boot_ms",
                            drawStarted);
                ru.voboost.agents.AgentDiagnostics.debug(
                        "launcher-apps",
                        "icon.draw",
                        "first-draw",
                        "boot_id",
                        LauncherAppsIconProcess.BOOT_ID,
                        "target_pid",
                        android.os.Process.myPid(),
                        "process_start_ticks",
                        LauncherAppsIconProcess.START_TICKS,
                        "code_generation",
                        ru.voboost.agents.AgentEntry.codeGenerationId(),
                        "package_name",
                        packageName,
                        "generation",
                        generation,
                        "screen",
                        screen,
                        "cache_key",
                        cacheKey,
                        "cache_source",
                        cacheSource,
                        "source_identity",
                        sourceIdentity,
                        "style_identity",
                        styleIdentity,
                        "elapsed_us",
                        (System.nanoTime() - started) / 1000L);
            }
        }
    }

    private static Bitmap prepareMaterial(Bitmap frame, Bitmap surface) {
        int width = frame.getWidth(), height = frame.getHeight();
        int[] pixels = new int[width * height];
        frame.getPixels(pixels, 0, width, 0, 0, width, height);
        int[] reference = new int[pixels.length];
        surface.getPixels(reference, 0, width, 0, 0, width, height);
        int[] material = LauncherAppsMetalMaterial.prepare(pixels, reference, width, height);
        // Store RGB without low-alpha premultiplication quantizing the restored tones again.
        // The original frame, not this material, owns all output coverage.
        for (int index = 0; index < material.length; index++) material[index] |= 0xff000000;
        return Bitmap.createBitmap(material, width, height, Bitmap.Config.ARGB_8888);
    }

    private static Bitmap freeze(Bitmap bitmap) {
        if (bitmap.isRecycled()) throw new IllegalArgumentException("recycled-icon-pixels");
        Bitmap result = bitmap.copy(Bitmap.Config.ARGB_8888, false);
        if (result == null) throw new IllegalStateException("icon-pixel-copy");
        return result;
    }

    private static boolean occupied(Bitmap bitmap) {
        int[] row = new int[bitmap.getWidth()];
        for (int y = 0; y < bitmap.getHeight(); y++) {
            bitmap.getPixels(row, 0, row.length, 0, y, row.length, 1);
            for (int pixel : row) if ((pixel >>> 24) != 0) return true;
        }
        return false;
    }

    private static String fingerprint(Bitmap bitmap) {
        if (bitmap == null) return "native-reference-fit";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            int[] row = new int[bitmap.getWidth()];
            byte[] bytes = new byte[row.length * 4];
            for (int y = 0; y < bitmap.getHeight(); y++) {
                bitmap.getPixels(row, 0, row.length, 0, y, row.length, 1);
                for (int x = 0; x < row.length; x++) {
                    int pixel = row[x], offset = x * 4;
                    bytes[offset] = (byte) (pixel >>> 24);
                    bytes[offset + 1] = (byte) (pixel >>> 16);
                    bytes[offset + 2] = (byte) (pixel >>> 8);
                    bytes[offset + 3] = (byte) pixel;
                }
                digest.update(bytes);
            }
            StringBuilder result = new StringBuilder();
            result.append(bitmap.getWidth()).append('x').append(bitmap.getHeight()).append(':');
            for (byte value : digest.digest())
                result.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
