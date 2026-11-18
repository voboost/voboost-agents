package ru.voboost.agents.launcher.apps;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentDiagnostics;

/** One generation's fully prepared pixels. Package failures never abort unrelated icons. */
final class LauncherAppsIconCatalog {
    final long generation;
    private final Map<String, Bitmap[]> pixels;
    private final Map<String, LauncherAppsIconRenderPlan.Prepared[]> receipts;
    private final Map<String, DynamicSource> dynamic;
    private final LauncherAppsIconRenderPlan[] plans;
    private final int total;

    LauncherAppsIconCatalog(long generation, Map<String, Bitmap[]> pixels, int total) {
        this(
                generation,
                pixels,
                Collections.<String, DynamicSource>emptyMap(),
                null,
                total,
                Collections.<String, LauncherAppsIconRenderPlan.Prepared[]>emptyMap());
    }

    private LauncherAppsIconCatalog(
            long generation,
            Map<String, Bitmap[]> pixels,
            Map<String, DynamicSource> dynamic,
            LauncherAppsIconRenderPlan[] plans,
            int total,
            Map<String, LauncherAppsIconRenderPlan.Prepared[]> receipts) {
        this.receipts = Collections.unmodifiableMap(new LinkedHashMap<>(receipts));
        this.generation = generation;
        this.pixels = Collections.unmodifiableMap(new LinkedHashMap<>(pixels));
        this.dynamic = Collections.unmodifiableMap(new LinkedHashMap<>(dynamic));
        this.plans = plans;
        this.total = total;
    }

    static LauncherAppsIconCatalog prepare(
            final Context context,
            LauncherAppsInstalledAppCatalog catalog,
            LauncherAppsIconRenderPlan[] plans,
            LauncherAppsIconCache cache,
            LauncherAppsIconCache.Publication publication) {
        return prepare(context, catalog, plans, cache, publication, Collections.<String>emptySet());
    }

    static LauncherAppsIconCatalog prepare(
            final Context context,
            LauncherAppsInstalledAppCatalog catalog,
            LauncherAppsIconRenderPlan[] plans,
            LauncherAppsIconCache cache,
            LauncherAppsIconCache.Publication publication,
            java.util.Set<String> invalidatedPackages) {
        java.util.Set<String> invalidated = new java.util.HashSet<>();
        Map<String, Bitmap[]> prepared = new LinkedHashMap<>();
        Map<String, DynamicSource> dynamic = new LinkedHashMap<>();
        Map<String, LauncherAppsIconRenderPlan.Prepared[]> receipts = new LinkedHashMap<>();
        if (plans == null || cache == null)
            return new LauncherAppsIconCatalog(
                    catalog.generation(), prepared, catalog.ordered().size());
        long started = System.nanoTime();
        for (int attempt = 0; attempt < 5 && publication.current(); attempt++) {
            if (attempt > 0 && !awaitPackagePixels(publication, 100L << (attempt - 1))) break;
            boolean retrySource = false;
            for (final LauncherAppsInstalledAppDescriptor descriptor : catalog.ordered()) {
                Bitmap[] previous = prepared.get(descriptor.packageName());
                if ((previous != null && previous[0] != null && previous[1] != null)
                        || dynamic.containsKey(descriptor.packageName())) continue;
                if (!publication.current()) break;
                try {
                    PackageInfo info =
                            context.getPackageManager().getPackageInfo(descriptor.packageName(), 0);
                    ApplicationInfo application = info.applicationInfo;
                    if (application == null) throw new IllegalStateException("icon-package-info");
                    final ActivityInfo activity;
                    try {
                        activity =
                                context.getPackageManager()
                                        .getActivityInfo(
                                                ComponentName.unflattenFromString(
                                                        descriptor.componentName()),
                                                0);
                    } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
                        throw new IllegalStateException("icon-source-unavailable", missing);
                    }
                    final int iconResource = activity.icon != 0 ? activity.icon : application.icon;
                    final String iconOwner = activity.icon != 0 ? "activity" : "application";
                    String identity =
                            LauncherAppsIconCache.key(
                                    descriptor.packageName(),
                                    descriptor.componentName(),
                                    Long.toString(info.getLongVersionCode()),
                                    Long.toString(info.lastUpdateTime),
                                    "activity-source-v2",
                                    iconOwner,
                                    Integer.toString(iconResource),
                                    sourceIdentity(application));
                    if (invalidatedPackages.contains(descriptor.packageName())
                            && invalidated.add(descriptor.packageName())) {
                        for (LauncherAppsIconRenderPlan plan : plans)
                            plan.invalidate(cache, identity, publication);
                    }
                    Bitmap[] variants = previous == null ? new Bitmap[2] : previous;
                    LauncherAppsIconRenderPlan.Prepared[] observations =
                            receipts.get(descriptor.packageName());
                    if (observations == null)
                        observations = new LauncherAppsIconRenderPlan.Prepared[2];
                    final Bitmap[] source = new Bitmap[1];
                    LauncherAppsIconRenderPlan.Source loader =
                            new LauncherAppsIconRenderPlan.Source() {
                                @Override
                                public Bitmap load() throws Throwable {
                                    if (source[0] == null) {
                                        long loadStarted = System.nanoTime();
                                        Drawable original =
                                                LauncherAppsAndroidInstalledMetadataProvider
                                                        .loadResourceIcon(
                                                                context.getPackageManager(),
                                                                descriptor.packageName(),
                                                                application,
                                                                iconResource);
                                        if (original == null)
                                            throw new IllegalStateException(
                                                    "icon-source-unavailable");
                                        AgentDiagnostics.debug(
                                                "launcher-apps",
                                                "icon.source",
                                                "loaded",
                                                "package_name",
                                                descriptor.packageName(),
                                                "elapsed_us",
                                                (System.nanoTime() - loadStarted) / 1000L);
                                        Drawable.ConstantState state = original.getConstantState();
                                        if (state == null || isDynamic(original))
                                            throw new DynamicSource(
                                                    state,
                                                    original.getClass().getName(),
                                                    application,
                                                    iconResource);
                                        Drawable drawable = state.newDrawable().mutate();
                                        if (drawable == original)
                                            throw new DynamicSource(
                                                    null,
                                                    original.getClass().getName(),
                                                    application,
                                                    iconResource);
                                        source[0] = plans[0].sourcePixels(drawable);
                                    }
                                    return source[0];
                                }
                            };
                    LauncherAppsIconRenderPlan.Source metalLoader =
                            createMetalSource(
                                    context,
                                    application,
                                    iconResource,
                                    descriptor.packageName(),
                                    plans[0],
                                    loader);
                    for (int screen = 0; screen < 2; screen++) {
                        if (variants[screen] != null) continue;
                        try {
                            LauncherAppsIconRenderPlan.Prepared icon =
                                    prepareVariant(
                                            plans[screen],
                                            cache,
                                            identity,
                                            screen == 0 && plans[0].metal() ? metalLoader : loader,
                                            loader,
                                            screen == 0 && plans[0].metal(),
                                            publication,
                                            descriptor.packageName(),
                                            screen);
                            if (icon == null) break;
                            variants[screen] = icon.getBitmap();
                            observations[screen] = icon;
                        } catch (DynamicSource live) {
                            if (!publication.current()) break;
                            // A live colored drawable must not replace separately validated metal.
                            dynamic.put(descriptor.packageName(), live);
                            AgentDiagnostics.debug(
                                    "launcher-apps",
                                    "icon.prepare",
                                    "dynamic-source",
                                    "package_name",
                                    descriptor.packageName(),
                                    "screen",
                                    screen,
                                    "copyable",
                                    live.state != null);
                        } catch (IllegalStateException unavailable) {
                            retrySource |=
                                    "icon-source-unavailable".equals(unavailable.getMessage());
                        }
                    }
                    if ((variants[0] != null
                                    || variants[1] != null
                                    || dynamic.containsKey(descriptor.packageName()))
                            && publication.current()) {
                        long preparedAt = android.os.SystemClock.elapsedRealtime();
                        for (int screen = 0; screen < 2; screen++) {
                            if (observations[screen] == null) continue;
                            observations[screen] =
                                    observations[screen].published(
                                            context.getResources(),
                                            descriptor.packageName(),
                                            catalog.generation(),
                                            screen,
                                            preparedAt);
                        }
                        if (variants[0] != null || variants[1] != null)
                            prepared.put(descriptor.packageName(), variants);
                        receipts.put(descriptor.packageName(), observations);
                        for (int screen = 0; screen < 2; screen++) {
                            LauncherAppsIconRenderPlan.Prepared icon = observations[screen];
                            if (icon == null) continue;
                            AgentDiagnostics.info(
                                    "launcher-apps",
                                    "icon.ready",
                                    icon.cacheSource,
                                    "boot_id",
                                    LauncherAppsIconProcess.BOOT_ID,
                                    "target_pid",
                                    android.os.Process.myPid(),
                                    "process_start_ticks",
                                    LauncherAppsIconProcess.START_TICKS,
                                    "code_generation",
                                    ru.voboost.agents.AgentEntry.codeGenerationId(),
                                    "package_name",
                                    descriptor.packageName(),
                                    "generation",
                                    catalog.generation(),
                                    "screen",
                                    screen,
                                    "cache_key",
                                    icon.cacheKey,
                                    "source_identity",
                                    icon.sourceIdentity,
                                    "style_identity",
                                    icon.styleIdentity,
                                    "elapsed_us",
                                    icon.prepareNanos / 1000L);
                        }
                    }
                } catch (DynamicSource source) {
                    dynamic.put(descriptor.packageName(), source);
                    AgentDiagnostics.debug(
                            "launcher-apps",
                            "icon.prepare",
                            "dynamic-source",
                            "package_name",
                            descriptor.packageName(),
                            "copyable",
                            source.state != null);
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                    retrySource |=
                            failure instanceof IllegalStateException
                                    && "icon-source-unavailable".equals(failure.getMessage());
                    AgentDiagnostics.debug(
                            "launcher-apps",
                            "icon.prepare",
                            "package-failed",
                            "package_name",
                            descriptor.packageName(),
                            "error_type",
                            failure.getClass().getSimpleName());
                }
            }
            if (!retrySource) break;
        }
        AgentDiagnostics.info(
                "launcher-apps",
                "icon.prepare",
                "complete",
                "generation",
                catalog.generation(),
                "ready",
                readyPackages(prepared, dynamic),
                "dynamic",
                dynamic.size(),
                "total",
                catalog.ordered().size(),
                "elapsed_us",
                (System.nanoTime() - started) / 1000L);
        return new LauncherAppsIconCatalog(
                catalog.generation(), prepared, dynamic, plans, catalog.ordered().size(), receipts);
    }

    private static int readyPackages(
            Map<String, Bitmap[]> prepared, Map<String, DynamicSource> dynamic) {
        java.util.Set<String> packages = new java.util.HashSet<>(prepared.keySet());
        packages.addAll(dynamic.keySet());
        return packages.size();
    }

    /** Only the serialized catalog worker waits; cancellation bounds every sleep slice. */
    private static boolean awaitPackagePixels(
            LauncherAppsIconCache.Publication publication, long delayMillis) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return false;
        long deadline = System.nanoTime() + delayMillis * 1_000_000L;
        while (publication.current()) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) return true;
            try {
                Thread.sleep(Math.min(25L, Math.max(1L, remaining / 1_000_000L)));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private enum Stage {
        OPTIONAL_SOURCE,
        OPTIONAL_RENDER,
        NORMAL_SOURCE,
        NORMAL_RENDER
    }

    static LauncherAppsIconRenderPlan.Prepared prepareVariant(
            LauncherAppsIconRenderPlan plan,
            LauncherAppsIconCache cache,
            String identity,
            LauncherAppsIconRenderPlan.Source source,
            final LauncherAppsIconRenderPlan.Source normal,
            boolean optional,
            LauncherAppsIconCache.Publication publication,
            String packageName,
            int screen)
            throws Throwable {
        final Stage[] stage = {optional ? Stage.OPTIONAL_SOURCE : Stage.NORMAL_SOURCE};
        try {
            return plan.prepare(cache, identity, tracked(source, stage, optional), publication);
        } catch (IllegalStateException failure) {
            Throwable cause = failure;
            for (int depth = 0; cause != null && depth < 16; depth++, cause = cause.getCause()) {
                AgentContractFailures.rethrowIfFatal(cause);
                if (cause instanceof SecurityException) throw cause;
                if (cause.getCause() == cause) break;
            }
            logFailure(packageName, screen, stage[0], failure);
            if (!optional) throw failure;
            if (!publication.current()) return null;
            LauncherAppsIconRenderPlan.Source fallback =
                    new LauncherAppsIconRenderPlan.Source() {
                        @Override
                        public Bitmap load() throws Throwable {
                            return normal.load();
                        }

                        @Override
                        public boolean retainedBackground() {
                            return true;
                        }
                    };
            stage[0] = Stage.NORMAL_SOURCE;
            try {
                return plan.prepare(cache, identity, tracked(fallback, stage, false), publication);
            } catch (IllegalStateException unavailable) {
                logFailure(packageName, screen, stage[0], unavailable);
                throw unavailable;
            }
        }
    }

    private static LauncherAppsIconRenderPlan.Source tracked(
            final LauncherAppsIconRenderPlan.Source source,
            final Stage[] stage,
            final boolean optional) {
        return new LauncherAppsIconRenderPlan.Source() {
            @Override
            public Bitmap load() throws Throwable {
                Bitmap pixels = source.load();
                stage[0] = optional ? Stage.OPTIONAL_RENDER : Stage.NORMAL_RENDER;
                return pixels;
            }

            @Override
            public boolean authoredCoverage() {
                return source.authoredCoverage();
            }

            @Override
            public boolean retainedBackground() {
                return source.retainedBackground();
            }
        };
    }

    private static void logFailure(String packageName, int screen, Stage stage, Throwable failure) {
        String reason = failure.getMessage();
        if (!("icon-source-unavailable".equals(reason)
                || "empty-rendered-icon".equals(reason)
                || "icon-pixel-copy".equals(reason))) reason = "render-state-unavailable";
        AgentDiagnostics.debug(
                "launcher-apps",
                "icon.prepare",
                "package-failed",
                "package_name",
                packageName,
                "screen",
                screen,
                "stage",
                stage.name().toLowerCase(java.util.Locale.ROOT),
                "reason",
                reason,
                "error_type",
                failure.getClass().getSimpleName(),
                "failure_site",
                failureSite(failure));
    }

    private static String failureSite(Throwable failure) {
        for (StackTraceElement frame : failure.getStackTrace()) {
            String owner = frame.getClassName();
            if (owner.startsWith("ru.voboost.agents.launcher.apps.")
                    && owner.matches("[A-Za-z0-9_.$]+")
                    && frame.getMethodName().matches("[A-Za-z0-9_$<>]+"))
                return owner.substring(owner.lastIndexOf('.') + 1)
                        + "."
                        + frame.getMethodName()
                        + ":"
                        + frame.getLineNumber();
        }
        return "unavailable";
    }

    private static final class DynamicSource extends Exception {
        final Drawable.ConstantState state;
        final String drawableClass;
        final ApplicationInfo application;
        final int resource;

        DynamicSource(
                Drawable.ConstantState state,
                String drawableClass,
                ApplicationInfo application,
                int resource) {
            super("dynamic-source", null, false, false);
            this.state = state;
            this.drawableClass = drawableClass;
            this.application = application;
            this.resource = resource;
        }
    }

    static LauncherAppsIconRenderPlan.Source createMetalSource(
            final Context context,
            final ApplicationInfo application,
            final int iconResource,
            final String packageName,
            final LauncherAppsIconRenderPlan plan,
            final LauncherAppsIconRenderPlan.Source loader) {
        return new LauncherAppsIconRenderPlan.Source() {
            private boolean authored;
            private boolean retained;

            @Override
            public boolean authoredCoverage() {
                return authored;
            }

            @Override
            public boolean retainedBackground() {
                return retained;
            }

            @Override
            public Bitmap load() throws Throwable {
                authored = false;
                retained = false;
                try {
                    if (iconResource != 0) {
                        Resources resources =
                                context.getPackageManager().getResourcesForApplication(application);
                        LauncherAppsIconResolution.Selection selection =
                                LauncherAppsIconResolution.select(resources, iconResource);
                        AgentDiagnostics.debug(
                                "launcher-apps",
                                "icon.matte.source",
                                selection.pixels == null ? "fallback-current-render" : "selected",
                                "package_name",
                                packageName,
                                "source_quality",
                                selection.quality,
                                "monochrome_fallback",
                                selection.rejectedMonochrome);
                        Bitmap raw = selection.pixels;
                        authored = selection.authoredCoverage;
                        if (raw != null) {
                            try {
                                Drawable badged =
                                        context.getPackageManager()
                                                .getUserBadgedIcon(
                                                        new BitmapDrawable(resources, raw),
                                                        android.os.Process.myUserHandle());
                                Bitmap input = plan.metalSourcePixels(badged);
                                if (input != null
                                        && input.getWidth() <= raw.getWidth()
                                        && input.getHeight() <= raw.getHeight()) return input;
                                if (input != null) input.recycle();
                                authored = false;
                                AgentDiagnostics.debug(
                                        "launcher-apps",
                                        "icon.matte.source",
                                        "fallback-current-render",
                                        "package_name",
                                        packageName,
                                        "source_quality",
                                        "layered-or-scaled-user-badge");
                            } finally {
                                raw.recycle();
                            }
                        }
                    }
                } catch (PackageManager.NameNotFoundException
                        | Resources.NotFoundException unavailable) {
                    AgentDiagnostics.debug(
                            "launcher-apps",
                            "icon.matte.source",
                            "fallback-current-render",
                            "package_name",
                            packageName,
                            "source_quality",
                            "package-resources-unavailable");
                    // The optional raw source never suppresses the normal icon.
                }
                authored = false;
                retained = true;
                return loader.load();
            }
        };
    }

    private static boolean isDynamic(Drawable drawable) {
        if (drawable == null) return false;
        if (drawable.isStateful() || drawable instanceof android.graphics.drawable.Animatable)
            return true;
        if (drawable.getClass() == android.graphics.drawable.AdaptiveIconDrawable.class) {
            android.graphics.drawable.AdaptiveIconDrawable icon =
                    (android.graphics.drawable.AdaptiveIconDrawable) drawable;
            return isDynamic(icon.getBackground()) || isDynamic(icon.getForeground());
        }
        if (drawable.getClass() == android.graphics.drawable.LayerDrawable.class) {
            android.graphics.drawable.LayerDrawable layer =
                    (android.graphics.drawable.LayerDrawable) drawable;
            for (int n = 0; n < layer.getNumberOfLayers(); n++)
                if (isDynamic(layer.getDrawable(n))) return true;
            return false;
        }
        if (drawable.getClass() == android.graphics.drawable.GradientDrawable.class)
            return ((android.graphics.drawable.GradientDrawable) drawable).getUseLevel();
        return !(drawable.getClass() == android.graphics.drawable.BitmapDrawable.class
                || drawable.getClass() == android.graphics.drawable.VectorDrawable.class
                || drawable.getClass() == android.graphics.drawable.ColorDrawable.class
                || drawable.getClass() == android.graphics.drawable.NinePatchDrawable.class);
    }

    private static String sourceIdentity(ApplicationInfo application) {
        if (application.sourceDir == null)
            throw new IllegalArgumentException("icon-source-apk-required");
        StringBuilder result = new StringBuilder();
        java.util.List<String> paths = new java.util.ArrayList<>();
        paths.add(application.sourceDir);
        if (application.splitSourceDirs != null)
            java.util.Collections.addAll(paths, application.splitSourceDirs);
        for (String path : paths) {
            java.io.File file = new java.io.File(path);
            result.append(path.length())
                    .append(':')
                    .append(path)
                    .append(':')
                    .append(file.length())
                    .append(':')
                    .append(file.lastModified())
                    .append(';');
        }
        return result.toString();
    }

    boolean resourcesReady() {
        return plans != null || total == 0;
    }

    boolean ready(String packageName, int screen) {
        return screen >= 0
                && screen < 2
                && ((pixels.containsKey(packageName) && pixels.get(packageName)[screen] != null)
                        || dynamic.containsKey(packageName));
    }

    Drawable drawable(Context context, String packageName, int screen) {
        DynamicSource source = dynamic.get(packageName);
        Bitmap[] variants = pixels.get(packageName);
        if (source != null
                && screen >= 0
                && screen < 2
                && (variants == null || variants[screen] == null)) {
            try {
                Drawable drawable =
                        source.state == null
                                ? LauncherAppsAndroidInstalledMetadataProvider.loadResourceIcon(
                                        context.getPackageManager(),
                                        packageName,
                                        source.application,
                                        source.resource)
                                : source.state.newDrawable().mutate();
                return plans[screen].dynamic(drawable);
            } catch (android.content.pm.PackageManager.NameNotFoundException failure) {
                return null;
            }
        }
        if (variants == null || screen < 0 || screen > 1 || variants[screen] == null) return null;
        LauncherAppsIconRenderPlan.Prepared[] observations = receipts.get(packageName);
        if (observations != null)
            return observations[screen].bound(
                    context.getResources(), packageName, generation, screen);
        return new LauncherAppsIconRenderPlan.Prepared(
                context.getResources(), variants[screen], packageName, generation, screen);
    }
}
