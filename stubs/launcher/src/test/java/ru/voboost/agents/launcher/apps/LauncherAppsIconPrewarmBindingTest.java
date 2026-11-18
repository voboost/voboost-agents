package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Locale;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.qinggan.launcher.base.adapter.AllAppAdapter;
import com.qinggan.launcher.base.allapp.AllAppDataManager;
import com.qinggan.launcher.base.bean.AppBean;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = LauncherAppsIconRenderPlanTest.LogShadow.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsIconPrewarmBindingTest {
    @Test
    public void speedyDashPreservesSourceColorAndClassicRestoresMetalWithDistinctCacheIdentity()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            int music =
                    fixture.application
                            .getResources()
                            .getIdentifier(
                                    "all_app_music_second",
                                    "drawable",
                                    fixture.application.getPackageName());
            AllAppDataManager.getAllApps(1)
                    .add(new AppBean(music, android.R.string.ok, "com.qinggan.app.music"));
            PackageInfo info = new PackageInfo();
            info.packageName = LauncherAppsOrderPersistenceTest.PACKAGE;
            info.versionCode = 1;
            info.lastUpdateTime = 42;
            info.applicationInfo = new ApplicationInfo();
            info.applicationInfo.packageName = info.packageName;
            info.applicationInfo.sourceDir = "fixture.apk";
            LauncherAppsPackageIconReadinessTest.activity(info);
            Shadows.shadowOf(fixture.application.getPackageManager()).installPackage(info);
            final android.graphics.drawable.Drawable source =
                    fixture.application
                            .getResources()
                            .getDrawable(
                                    fixture.application
                                            .getResources()
                                            .getIdentifier(
                                                    "fmplay_legacy_fixture",
                                                    "drawable",
                                                    fixture.application.getPackageName()));
            Shadows.shadowOf(fixture.application.getPackageManager())
                    .setApplicationIcon(info.packageName, source);
            final android.graphics.drawable.Drawable loaded =
                    fixture.application.getPackageManager().getApplicationIcon(info.packageName);
            final Bitmap sourcePixels = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
            loaded.setBounds(0, 0, 150, 150);
            loaded.draw(new Canvas(sourcePixels));
            LauncherAppsIconCache cache =
                    new LauncherAppsIconCache(
                            new java.io.File(
                                    fixture.application.getCacheDir(), "theme-transition-icons"));
            try {
                Bitmap[][] pixels = new Bitmap[3][2];
                String[][] keys = new String[3][2];
                String[] themes = {"default", "simple", "default"};
                for (int step = 0; step < themes.length; step++) {
                    com.qinggan.theme.ThemeManager.title = themes[step];
                    LauncherAppsIconRenderPlan[] plans = fixture.runtime.captureIconPlans();
                    assertNotNull(plans);
                    for (int screen = 0; screen < 2; screen++) {
                        LauncherAppsIconRenderPlan.Prepared prepared =
                                plans[screen].prepare(
                                        cache,
                                        "package-source",
                                        new LauncherAppsIconRenderPlan.Source() {
                                            @Override
                                            public Bitmap load() {
                                                return sourcePixels;
                                            }
                                        },
                                        new LauncherAppsIconCache.Publication() {
                                            @Override
                                            public boolean current() {
                                                return true;
                                            }
                                        });
                        assertNotNull(prepared);
                        Field key = prepared.getClass().getDeclaredField("cacheKey");
                        key.setAccessible(true);
                        keys[step][screen] = (String) key.get(prepared);
                        pixels[step][screen] =
                                Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
                        prepared.setBounds(0, 0, 150, 150);
                        prepared.draw(new Canvas(pixels[step][screen]));
                    }
                }
                assertFalse(
                        "Speedy Dash must preserve original multicolor artwork, not Classic metal",
                        pixels[0][0].sameAs(pixels[1][0]));
                assertTrue(
                        "right remains original color across themes with identical native fixtures",
                        pixels[0][1].sameAs(pixels[1][1]));
                assertTrue(
                        "Speedy left uses original-color treatment",
                        pixels[1][0].sameAs(pixels[1][1]));
                assertTrue("Classic restored exactly", pixels[0][0].sameAs(pixels[2][0]));
                assertEquals(
                        "identical colored pixels share one entry across physical screens",
                        keys[1][0],
                        keys[1][1]);
                assertNotEquals(keys[0][0], keys[1][0]);
                assertEquals(
                        "theme name alone does not change right pixels", keys[0][1], keys[1][1]);
                assertEquals(keys[0][0], keys[2][0]);
            } finally {
                cache.close();
            }
        } finally {
            com.qinggan.theme.ThemeManager.title = "default";
            fixture.runtime.stop();
        }
    }

    @Test
    public void nativePlansUseFixedMaterialWithoutLiveStockOrColoredCacheInvalidation()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        Field context = LauncherAppsRuntime.class.getDeclaredField("context");
        context.setAccessible(true);
        Object original = context.get(fixture.runtime);
        LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
        try {
            Bitmap pixels = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
            pixels.eraseColor(Color.RED);
            android.content.res.Resources resources = fixture.application.getResources();
            int cloud =
                    resources.getIdentifier(
                            "ic_app_cloudapp", "drawable", fixture.application.getPackageName());
            assertNotEquals(0, cloud);
            AppBean extraStock =
                    new AppBean(cloud, android.R.string.ok, "com.qinggan.app.launcher");
            extraStock.setSubType("stock.extra.palette");
            String[][] keys = new String[5][2];
            for (int step = 0; step < 5; step++) {
                if (step == 1)
                    com.qinggan.theme.SkinResourceManager.musicOverride =
                            new ColorDrawable(Color.GREEN);
                if (step == 2) {
                    android.content.res.Resources noMusic =
                            new android.content.res.Resources(
                                    resources.getAssets(),
                                    resources.getDisplayMetrics(),
                                    resources.getConfiguration()) {
                                @Override
                                public int getIdentifier(String name, String type, String pkg) {
                                    return name.startsWith("all_app_music")
                                            ? 0
                                            : super.getIdentifier(name, type, pkg);
                                }
                            };
                    context.set(
                            fixture.runtime,
                            new android.content.ContextWrapper(fixture.application) {
                                @Override
                                public android.content.res.Resources getResources() {
                                    return noMusic;
                                }
                            });
                }
                if (step == 3) AllAppDataManager.getAllApps(0).add(extraStock);
                if (step == 4) AllAppDataManager.getAllApps(0).remove(extraStock);
                fixture.application.sendBroadcast(
                        new android.content.Intent("action.qg.theme.changed"));
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                LauncherAppsIconRenderPlan[] plans = fixture.runtime.captureIconPlans();
                assertNotNull(
                        "complete native material does not require special Music lookup", plans);
                for (int screen = 0; screen < 2; screen++) {
                    LauncherAppsIconRenderPlan.Prepared prepared =
                            plans[screen].prepare(
                                    cache,
                                    "same-app",
                                    new LauncherAppsIconRenderPlan.Source() {
                                        @Override
                                        public Bitmap load() {
                                            return pixels;
                                        }
                                    },
                                    new LauncherAppsIconCache.Publication() {
                                        @Override
                                        public boolean current() {
                                            return true;
                                        }
                                    });
                    assertNotNull(prepared);
                    keys[step][screen] = prepared.cacheKey;
                }
            }
            for (int step = 1; step < 5; step++)
                assertEquals(
                        "stock material changes never invalidate colored cache",
                        keys[0][1],
                        keys[step][1]);
            assertEquals(
                    "unused Music override has no privileged influence", keys[0][0], keys[1][0]);
            assertEquals("absent Music lookup is not a metal dependency", keys[0][0], keys[2][0]);
            assertEquals(
                    "live stock changes cannot alter the fixed material", keys[0][0], keys[3][0]);
            assertEquals(
                    "restoring the stock set reproduces material cache identity",
                    keys[0][0],
                    keys[4][0]);
        } finally {
            cache.close();
            context.set(fixture.runtime, original);
            com.qinggan.theme.SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    @Test
    public void nativePlanThenWorkerPreparePublishesReadyPixelsAndBindDoesNotReloadIcon()
            throws Throwable {
        preparedBinding(false);
    }

    @Test
    public void preparedBindingDoesNotReadUnavailableThemeProvider() throws Throwable {
        preparedBinding(true);
    }

    private void preparedBinding(boolean failThemeAfterPreparation) throws Throwable {
        LauncherAppsIconRenderPlanTest.LogShadow.rows.clear();
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            int music =
                    fixture.application
                            .getResources()
                            .getIdentifier(
                                    "all_app_music_second",
                                    "drawable",
                                    fixture.application.getPackageName());
            AllAppDataManager.getAllApps(1)
                    .add(new AppBean(music, android.R.string.ok, "com.qinggan.app.music"));
            LauncherAppsIconRenderPlan[] plans = fixture.runtime.captureIconPlans();
            assertNotNull("actual symbolic layout and native frame resources produce plans", plans);
            PackageInfo info = new PackageInfo();
            info.packageName = LauncherAppsOrderPersistenceTest.PACKAGE;
            info.lastUpdateTime = 42;
            info.versionCode = 1;
            info.applicationInfo = new ApplicationInfo();
            info.applicationInfo.packageName = info.packageName;
            info.applicationInfo.sourceDir = "fixture.apk";
            info.applicationInfo.uid = 10001;
            LauncherAppsPackageIconReadinessTest.activity(info);
            Shadows.shadowOf(fixture.application.getPackageManager()).installPackage(info);
            Shadows.shadowOf(fixture.application.getPackageManager())
                    .setApplicationIcon(info.packageName, new ColorDrawable(Color.RED));
            LauncherAppsInstalledAppDescriptor descriptor =
                    new LauncherAppsInstalledAppDescriptor(
                            info.packageName, info.packageName + "/.Main", "FMPLAY", 42);
            LauncherAppsInstalledAppCatalog catalog =
                    LauncherAppsInstalledAppCatalog.create(
                            2, Collections.singletonList(descriptor), Locale.ROOT);
            // Independent resource Drawable has explicit source dimensions like a real APK icon.
            Shadows.shadowOf(fixture.application.getPackageManager())
                    .setApplicationIcon(
                            info.packageName,
                            fixture.application
                                    .getResources()
                                    .getDrawable(
                                            fixture.application
                                                    .getResources()
                                                    .getIdentifier(
                                                            "fmplay_legacy_fixture",
                                                            "drawable",
                                                            fixture.application.getPackageName())));
            Thread worker =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    fixture.runtime.prepareCatalogIcons(
                                            catalog,
                                            plans,
                                            new LauncherAppsIconCache.Publication() {
                                                @Override
                                                public boolean current() {
                                                    return true;
                                                }
                                            });
                                }
                            });
            worker.start();
            worker.join(10000);
            assertFalse(worker.isAlive());
            fixture.runtime.reconcile(new LauncherAppsConfig(), catalog, 2);
            int themeReadsBeforeBind = com.qinggan.theme.ThemeManager.titleReads;
            com.qinggan.theme.ThemeManager.failTitle = failThemeAfterPreparation;
            Shadows.shadowOf(fixture.application.getPackageManager())
                    .setApplicationIcon(info.packageName, new ColorDrawable(Color.TRANSPARENT));
            AppBean bean = new AppBean(0, 0, info.packageName);
            bean.setSubType(info.packageName);
            Field field = LauncherAppsRuntime.class.getDeclaredField("registry");
            field.setAccessible(true);
            LauncherAppsItemRegistry registry =
                    (LauncherAppsItemRegistry) field.get(fixture.runtime);
            long preparedBeforeBind = android.os.SystemClock.elapsedRealtime();
            LauncherAppsIconRenderPlanTest.LogShadow.rows.removeIf(
                    row -> "icon.ready".equals(row.optString("event")));
            for (int screen = 0; screen < 2; screen++) {
                registry.register(bean, descriptor, 2, screen);
                View item = new View(fixture.application), icon = new View(fixture.application);
                icon.setLayoutParams(new ViewGroup.LayoutParams(150, 150));
                icon.layout(0, 0, 150, 150);
                TextView label = new TextView(fixture.application);
                Class<?> holder =
                        Class.forName(
                                "com.qinggan.launcher.base.adapter.AllAppAdapter$AppViewHolder");
                Constructor<?> constructor =
                        holder.getDeclaredConstructor(View.class, View.class, TextView.class);
                constructor.setAccessible(true);
                fixture.callbacks
                        .get("onBindViewHolder/2")
                        .invoke(
                                new Object[] {
                                    new AllAppAdapter(Collections.singletonList(bean)),
                                    constructor.newInstance(item, icon, label),
                                    0
                                });
                assertTrue(icon.getBackground() instanceof LauncherAppsIconRenderPlan.Prepared);
                Bitmap bitmap = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
                icon.getBackground().setBounds(0, 0, 150, 150);
                icon.getBackground().draw(new Canvas(bitmap));
                int visible = 0;
                for (int y = 0; y < 150; y++)
                    for (int x = 0; x < 150; x++)
                        if (Color.alpha(bitmap.getPixel(x, y)) > 0) visible++;
                assertTrue(visible > 0);
                assertEquals("FMPLAY", label.getText().toString());
                org.json.JSONObject ready = null, draw = null, retained = null;
                for (org.json.JSONObject row : LauncherAppsIconRenderPlanTest.LogShadow.rows) {
                    org.json.JSONObject fields = row.getJSONObject("fields");
                    if (fields.getInt("screen") != screen) continue;
                    if ("icon.ready".equals(row.getString("event"))) ready = row;
                    if ("icon.draw".equals(row.getString("event"))) draw = row;
                    if ("icon.prepared-draw".equals(row.getString("event"))) retained = row;
                }
                assertNull("early ready was lost", ready);
                assertNotNull("original preparation survives binding and early log loss", retained);
                ready = retained;
                assertFalse(retained.optBoolean("truncated"));
                assertEquals(13, retained.getJSONObject("fields").length());
                assertTrue(
                        retained.getJSONObject("fields").getLong("prepared_at_boot_ms")
                                <= preparedBeforeBind);
                assertTrue(
                        retained.getJSONObject("fields").getLong("prepared_at_boot_ms")
                                <= retained.getJSONObject("fields")
                                        .getLong("draw_started_at_boot_ms"));
                assertNotNull("actual bound drawable emits first draw", draw);
                assertEquals(
                        info.packageName, ready.getJSONObject("fields").getString("package_name"));
                assertEquals(2, ready.getJSONObject("fields").getLong("generation"));
                assertEquals("render", ready.getJSONObject("fields").getString("cache_source"));
                for (String key :
                        new String[] {
                            "boot_id",
                            "target_pid",
                            "process_start_ticks",
                            "code_generation",
                            "package_name",
                            "generation",
                            "screen",
                            "cache_key",
                            "source_identity",
                            "style_identity"
                        })
                    assertEquals(
                            key,
                            ready.getJSONObject("fields").get(key),
                            draw.getJSONObject("fields").get(key));
            }
            assertEquals(
                    "prepared pixels never reread native theme providers",
                    themeReadsBeforeBind,
                    com.qinggan.theme.ThemeManager.titleReads);
        } finally {
            com.qinggan.theme.ThemeManager.failTitle = false;
            fixture.runtime.stop();
        }
    }

    @Test
    public void dynamicSelectorsAndLevelsRemainLiveWithoutDiskEntries() throws Throwable {
        android.app.Application app = org.robolectric.RuntimeEnvironment.getApplication();
        android.content.res.Resources resources = app.getResources();
        java.util.function.Function<String, Bitmap> image =
                new java.util.function.Function<String, Bitmap>() {
                    @Override
                    public Bitmap apply(String name) {
                        android.graphics.drawable.Drawable drawable =
                                resources.getDrawable(
                                        resources.getIdentifier(
                                                name, "drawable", app.getPackageName()));
                        Bitmap pixels = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
                        drawable.setBounds(0, 0, 150, 150);
                        drawable.draw(new Canvas(pixels));
                        return pixels;
                    }
                };
        LauncherAppsIconRenderPlan[] plans = new LauncherAppsIconRenderPlan[2];
        for (int n = 0; n < 2; n++)
            plans[n] =
                    new LauncherAppsIconRenderPlan(
                            resources,
                            image.apply("folder_hotseat"),
                            image.apply("folder_hotseat"),
                            image.apply("ic_app_cloudapp_main"),
                            image.apply("ic_app_cloudapp"),
                            150,
                            150,
                            n == 0,
                            "theme",
                            "density");
        android.graphics.drawable.StateListDrawable selector =
                new android.graphics.drawable.StateListDrawable();
        selector.addState(new int[] {android.R.attr.state_pressed}, new ColorDrawable(Color.GREEN));
        selector.addState(new int[0], new ColorDrawable(Color.RED));
        android.graphics.drawable.LevelListDrawable levels =
                new android.graphics.drawable.LevelListDrawable();
        levels.addLevel(0, 0, new ColorDrawable(Color.RED));
        levels.addLevel(1, 10000, new ColorDrawable(Color.GREEN));
        java.util.List<LauncherAppsInstalledAppDescriptor> items = new java.util.ArrayList<>();
        int n = 0;
        for (android.graphics.drawable.Drawable icon :
                new android.graphics.drawable.Drawable[] {selector, levels}) {
            String pkg = "dynamic.fixture" + n++;
            PackageInfo info = new PackageInfo();
            info.packageName = pkg;
            info.applicationInfo = new ApplicationInfo();
            info.applicationInfo.packageName = pkg;
            info.applicationInfo.sourceDir = "fixture.apk";
            LauncherAppsPackageIconReadinessTest.activity(info);
            Shadows.shadowOf(app.getPackageManager()).installPackage(info);
            Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(pkg, icon);
            items.add(new LauncherAppsInstalledAppDescriptor(pkg, pkg + "/.Main", pkg, 1));
        }
        // One missing package must not suppress either working dynamic item or erase its order.
        items.add(
                new LauncherAppsInstalledAppDescriptor(
                        "missing.fixture", "missing.fixture/.Main", "missing", 1));
        java.io.File directory =
                java.nio.file.Files.createTempDirectory(
                                new java.io.File(System.getProperty("java.io.tmpdir")).toPath(),
                                "dynamic-")
                        .toFile();
        LauncherAppsIconCache cache = new LauncherAppsIconCache(directory);
        LauncherAppsIconCatalog catalog =
                LauncherAppsIconCatalog.prepare(
                        app,
                        LauncherAppsInstalledAppCatalog.create(1, items, Locale.ROOT),
                        plans,
                        cache,
                        new LauncherAppsIconCache.Publication() {
                            @Override
                            public boolean current() {
                                return true;
                            }
                        });
        for (int item = 0; item < 2; item++) {
            String pkg = "dynamic.fixture" + item;
            assertTrue(catalog.ready(pkg, 1));
            android.graphics.drawable.Drawable icon = catalog.drawable(app, pkg, 1);
            Bitmap before = draw(icon);
            int red = before.getPixel(75, 75);
            if (item == 0) icon.setState(new int[] {android.R.attr.state_pressed});
            else icon.setLevel(1);
            int green = draw(icon).getPixel(75, 75);
            assertTrue(Color.red(red) > Color.green(red));
            assertTrue(Color.green(green) > Color.red(green));
            android.graphics.drawable.Drawable independent = catalog.drawable(app, pkg, 1);
            assertTrue(
                    Color.red(draw(independent).getPixel(75, 75))
                            > Color.green(draw(independent).getPixel(75, 75)));
        }
        assertFalse(catalog.ready("missing.fixture", 1));
        assertEquals(0, new java.io.File(directory, "icons").listFiles().length);
        cache.close();
    }

    @Test
    public void noncopyableSourceIsNeverRenderedOnWorkerAndRemainsUncached() throws Throwable {
        android.app.Application app = org.robolectric.RuntimeEnvironment.getApplication();
        android.content.res.Resources resources = app.getResources();
        android.graphics.drawable.Drawable nativeIcon =
                resources.getDrawable(
                        resources.getIdentifier(
                                "ic_app_cloudapp", "drawable", app.getPackageName()));
        Bitmap nativePixels = draw(nativeIcon);
        LauncherAppsIconRenderPlan plan =
                new LauncherAppsIconRenderPlan(
                        resources,
                        nativePixels,
                        nativePixels,
                        nativePixels,
                        nativePixels,
                        150,
                        150,
                        false,
                        "theme",
                        "density");
        final java.util.concurrent.atomic.AtomicInteger draws =
                new java.util.concurrent.atomic.AtomicInteger();
        android.graphics.drawable.Drawable source =
                new android.graphics.drawable.Drawable() {
                    @Override
                    public void draw(Canvas canvas) {
                        assertSame(android.os.Looper.getMainLooper(), android.os.Looper.myLooper());
                        draws.incrementAndGet();
                        android.graphics.Paint paint = new android.graphics.Paint();
                        paint.setColor(Color.GREEN);
                        canvas.drawRect(getBounds(), paint);
                    }

                    @Override
                    public void setAlpha(int alpha) {}

                    @Override
                    public void setColorFilter(android.graphics.ColorFilter filter) {}

                    @Override
                    public int getOpacity() {
                        return android.graphics.PixelFormat.OPAQUE;
                    }
                };
        PackageInfo info = new PackageInfo();
        info.packageName = "noncopyable.fixture";
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = info.packageName;
        info.applicationInfo.sourceDir = "fixture.apk";
        LauncherAppsPackageIconReadinessTest.activity(info);
        Shadows.shadowOf(app.getPackageManager()).installPackage(info);
        Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(info.packageName, source);
        LauncherAppsInstalledAppDescriptor descriptor =
                new LauncherAppsInstalledAppDescriptor(
                        info.packageName, info.packageName + "/.Main", "dynamic", 1);
        java.io.File directory =
                java.nio.file.Files.createTempDirectory(
                                new java.io.File(System.getProperty("java.io.tmpdir")).toPath(),
                                "noncopyable-")
                        .toFile();
        LauncherAppsIconCache cache = new LauncherAppsIconCache(directory);
        java.util.concurrent.atomic.AtomicReference<LauncherAppsIconCatalog> result =
                new java.util.concurrent.atomic.AtomicReference<>();
        Thread worker =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                result.set(
                                        LauncherAppsIconCatalog.prepare(
                                                app,
                                                LauncherAppsInstalledAppCatalog.create(
                                                        1,
                                                        Collections.singletonList(descriptor),
                                                        Locale.ROOT),
                                                new LauncherAppsIconRenderPlan[] {plan, plan},
                                                cache,
                                                new LauncherAppsIconCache.Publication() {
                                                    @Override
                                                    public boolean current() {
                                                        return true;
                                                    }
                                                }));
                            }
                        });
        worker.start();
        worker.join(10000);
        assertFalse(worker.isAlive());
        assertEquals(0, draws.get());
        assertTrue(result.get().ready(info.packageName, 1));
        draw(result.get().drawable(app, info.packageName, 1));
        assertTrue(draws.get() > 0);
        assertEquals(0, new java.io.File(directory, "icons").listFiles().length);
        cache.close();
    }

    @Test
    public void stopDrainsCacheConstructionAdmittedBeforeTheCacheFieldExists() throws Throwable {
        android.app.Application app = org.robolectric.RuntimeEnvironment.getApplication();
        java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1),
                release = new java.util.concurrent.CountDownLatch(1),
                closed = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean current =
                new java.util.concurrent.atomic.AtomicBoolean(true);
        java.util.concurrent.atomic.AtomicReference<Throwable> failure =
                new java.util.concurrent.atomic.AtomicReference<>();
        android.content.Context slow =
                new android.content.ContextWrapper(app) {
                    @Override
                    public java.io.File getCacheDir() {
                        entered.countDown();
                        try {
                            if (!release.await(2, java.util.concurrent.TimeUnit.SECONDS))
                                throw new AssertionError("release timeout");
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new AssertionError(interrupted);
                        }
                        return super.getCacheDir();
                    }
                };
        android.content.SharedPreferences preferences =
                app.getSharedPreferences("cache-constructor-race", 0);
        preferences.edit().clear().commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(preferences);
        com.qinggan.launcher.base.manager.AccountManager.updateAccount("owner");
        ru.voboost.agents.AgentContext context =
                ru.voboost.agents.AgentFixtureContexts.createWithHooks(
                        "launcher-apps",
                        new org.json.JSONObject(),
                        ru.voboost.agents.AgentRuntimeFacts.known(
                                "8155", "free", 9, "hybrid", "china"),
                        slow,
                        AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher",
                        new ru.voboost.agents.AgentFixtureContexts.Hooks() {
                            @Override
                            public java.lang.reflect.Method hook(
                                    java.lang.reflect.Member member,
                                    Object callback,
                                    java.lang.reflect.Method method) {
                                return (java.lang.reflect.Method) member;
                            }

                            @Override
                            public boolean unhook(java.lang.reflect.Member member) {
                                return true;
                            }
                        });
        LauncherAppsRuntime runtime =
                new LauncherAppsRuntime(
                        context,
                        slow,
                        new LauncherAppsCapabilities(
                                new LauncherAppsContractSelector().select(context)),
                        new LauncherAppsRuntime.ReconcileRequester() {
                            @Override
                            public void request() {}

                            @Override
                            public void fail(String reason) {
                                throw new AssertionError(reason);
                            }
                        });
        Thread worker =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    runtime.prepareCatalogIcons(
                                            LauncherAppsInstalledAppCatalog.create(
                                                    1, Collections.emptyList(), Locale.ROOT),
                                            null,
                                            new LauncherAppsIconCache.Publication() {
                                                @Override
                                                public boolean current() {
                                                    return current.get();
                                                }
                                            });
                                } catch (Throwable caught) {
                                    failure.set(caught);
                                }
                            }
                        });
        worker.start();
        assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS));
        current.set(false);
        Thread closer =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    runtime.stop();
                                } catch (Throwable caught) {
                                    failure.set(caught);
                                } finally {
                                    closed.countDown();
                                }
                            }
                        });
        closer.start();
        try {
            assertFalse(
                    "stop cannot report completion while an admitted cache constructor remains"
                            + " live",
                    closed.await(100, java.util.concurrent.TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
            worker.join(2000);
            closer.join(2000);
        }
        assertFalse(worker.isAlive());
        assertFalse(closer.isAlive());
        assertNull(failure.get());
    }

    @Test
    public void
            pendingNativePlanRetainsPriorProjectionAndLateLoadCompletionRequestsReconcileWithoutBroadcast()
                    throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        final java.util.concurrent.atomic.AtomicInteger requests =
                new java.util.concurrent.atomic.AtomicInteger();
        Field requester = LauncherAppsRuntime.class.getDeclaredField("reconcileRequester");
        requester.setAccessible(true);
        requester.set(
                fixture.runtime,
                new LauncherAppsRuntime.ReconcileRequester() {
                    @Override
                    public void request() {
                        requests.incrementAndGet();
                    }

                    @Override
                    public void fail(String reason) {
                        throw new AssertionError(reason);
                    }
                });
        try {
            Field snapshot = LauncherAppsRuntime.class.getDeclaredField("snapshot");
            snapshot.setAccessible(true);
            Object prior =
                    ((java.util.concurrent.atomic.AtomicReference<?>) snapshot.get(fixture.runtime))
                            .get();
            String priorOrder = fixture.preferences.getString("all_apps", null);
            LauncherAppsInstalledAppCatalog pending =
                    LauncherAppsInstalledAppCatalog.create(
                            2,
                            Collections.singletonList(
                                    new LauncherAppsInstalledAppDescriptor(
                                            LauncherAppsOrderPersistenceTest.PACKAGE,
                                            LauncherAppsOrderPersistenceTest.PACKAGE + "/.Main",
                                            "FMPLAY",
                                            1)),
                            Locale.ROOT);
            fixture.runtime.prepareCatalogIcons(
                    pending,
                    null,
                    new LauncherAppsIconCache.Publication() {
                        @Override
                        public boolean current() {
                            return true;
                        }
                    });
            assertFalse(
                    fixture.runtime
                            .reconcile(new LauncherAppsConfig(), pending, 2)
                            .projectionReady());
            assertSame(
                    prior,
                    ((java.util.concurrent.atomic.AtomicReference<?>) snapshot.get(fixture.runtime))
                            .get());
            assertEquals(priorOrder, fixture.preferences.getString("all_apps", null));
            Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(java.time.Duration.ofSeconds(30));
            assertEquals(0, requests.get());
            fixture.preferences
                    .edit()
                    .putString("second_all_apps", "stock.second,stock.music")
                    .commit();
            com.qinggan.launcher.base.utils.AppUtils.readyMusicResource =
                    fixture.application
                            .getResources()
                            .getIdentifier(
                                    "all_app_music_second",
                                    "drawable",
                                    fixture.application.getPackageName());
            Field instance = AllAppDataManager.class.getDeclaredField("INSTANCE");
            instance.setAccessible(true);
            fixture.callbacks.get("loadData").invoke(new Object[] {instance.get(null)});
            assertEquals(
                    "genuine OEM load completion wakes the pending icon catalog",
                    1,
                    requests.get());
            fixture.callbacks.get("loadData").invoke(new Object[] {instance.get(null)});
            assertEquals("one request per pending generation", 1, requests.get());
            assertNotNull(fixture.runtime.captureIconPlans());
        } finally {
            fixture.runtime.stop();
            com.qinggan.launcher.base.utils.AppUtils.readyMusicResource = 0;
        }
    }

    @Test
    public void lateSkinCompletionWakesPendingResourcesAndStopFencesTheCapturedCallback()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        final java.util.concurrent.atomic.AtomicInteger requests =
                new java.util.concurrent.atomic.AtomicInteger();
        Field requester = LauncherAppsRuntime.class.getDeclaredField("reconcileRequester");
        requester.setAccessible(true);
        requester.set(
                fixture.runtime,
                new LauncherAppsRuntime.ReconcileRequester() {
                    @Override
                    public void request() {
                        requests.incrementAndGet();
                    }

                    @Override
                    public void fail(String reason) {
                        throw new AssertionError(reason);
                    }
                });
        try {
            int music =
                    fixture.application
                            .getResources()
                            .getIdentifier(
                                    "all_app_music_second",
                                    "drawable",
                                    fixture.application.getPackageName());
            AllAppDataManager.getAllApps(1)
                    .add(new AppBean(music, android.R.string.ok, "com.qinggan.app.music"));
            com.qinggan.theme.ThemeManager.title = "simple";
            com.qinggan.theme.SportSkinPackageManager.loaded = false;
            assertNull(fixture.runtime.captureIconPlans());
            LauncherAppsInstalledAppDescriptor item =
                    new LauncherAppsInstalledAppDescriptor(
                            "theme.user", "theme.user/.Main", "Theme user", 1);
            LauncherAppsInstalledAppCatalog pending =
                    LauncherAppsInstalledAppCatalog.create(
                            2, Collections.singletonList(item), Locale.ROOT);
            fixture.runtime.prepareCatalogIcons(
                    pending,
                    null,
                    new LauncherAppsIconCache.Publication() {
                        @Override
                        public boolean current() {
                            return true;
                        }
                    });
            assertFalse(
                    fixture.runtime
                            .reconcile(new LauncherAppsConfig(), pending, 2)
                            .projectionReady());
            Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(java.time.Duration.ofSeconds(30));
            assertEquals(0, requests.get());
            com.qinggan.theme.SportSkinPackageManager.loaded = true;
            fixture.callbacks
                    .get("changeSkin")
                    .invoke(new Object[] {new com.qinggan.theme.SkinQGApplication()});
            assertEquals(1, requests.get());
            LauncherAppsIconRenderPlan[] ready = fixture.runtime.captureIconPlans();
            assertNotNull(ready);
            LauncherAppsInstalledAppCatalog next =
                    LauncherAppsInstalledAppCatalog.create(
                            3, Collections.singletonList(item), Locale.ROOT);
            fixture.runtime.prepareCatalogIcons(
                    next,
                    ready,
                    new LauncherAppsIconCache.Publication() {
                        @Override
                        public boolean current() {
                            return true;
                        }
                    });
            assertTrue(
                    fixture.runtime.reconcile(new LauncherAppsConfig(), next, 3).projectionReady());
            ru.voboost.agents.HookCallback captured = fixture.callbacks.get("changeSkin");
            fixture.runtime.stop();
            captured.invoke(new Object[] {new com.qinggan.theme.SkinQGApplication()});
            assertEquals(1, requests.get());
        } finally {
            com.qinggan.theme.ThemeManager.title = "default";
            com.qinggan.theme.SportSkinPackageManager.loaded = true;
            fixture.runtime.stop();
        }
    }

    @Test
    public void cacheOnlyQuiescenceRetainsHooksAndCannotRecreatePurgedFiles() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            int music =
                    fixture.application
                            .getResources()
                            .getIdentifier(
                                    "all_app_music_second",
                                    "drawable",
                                    fixture.application.getPackageName());
            AllAppDataManager.getAllApps(1)
                    .add(new AppBean(music, android.R.string.ok, "com.qinggan.app.music"));
            LauncherAppsIconRenderPlan[] plans = fixture.runtime.captureIconPlans();
            assertNotNull(plans);
            PackageInfo info = new PackageInfo();
            info.packageName = LauncherAppsOrderPersistenceTest.PACKAGE;
            info.applicationInfo = new ApplicationInfo();
            info.applicationInfo.packageName = info.packageName;
            info.applicationInfo.sourceDir = "fixture.apk";
            info.lastUpdateTime = 1;
            LauncherAppsPackageIconReadinessTest.activity(info);
            Shadows.shadowOf(fixture.application.getPackageManager()).installPackage(info);
            Shadows.shadowOf(fixture.application.getPackageManager())
                    .setApplicationIcon(
                            info.packageName,
                            fixture.application
                                    .getResources()
                                    .getDrawable(
                                            fixture.application
                                                    .getResources()
                                                    .getIdentifier(
                                                            "fmplay_legacy_fixture",
                                                            "drawable",
                                                            fixture.application.getPackageName())));
            LauncherAppsInstalledAppDescriptor descriptor =
                    new LauncherAppsInstalledAppDescriptor(
                            info.packageName, info.packageName + "/.Main", "FMPLAY", 1);
            LauncherAppsInstalledAppCatalog first =
                    LauncherAppsInstalledAppCatalog.create(
                            2, Collections.singletonList(descriptor), Locale.ROOT);
            LauncherAppsIconCache.Publication current =
                    new LauncherAppsIconCache.Publication() {
                        @Override
                        public boolean current() {
                            return true;
                        }
                    };
            fixture.runtime.prepareCatalogIcons(first, plans, current);
            assertTrue(
                    fixture.runtime
                            .reconcile(new LauncherAppsConfig(), first, 2)
                            .projectionReady());
            Field cacheField = LauncherAppsRuntime.class.getDeclaredField("iconCache");
            cacheField.setAccessible(true);
            LauncherAppsIconCache cache = (LauncherAppsIconCache) cacheField.get(fixture.runtime);
            java.io.File directory = new java.io.File(fixture.application.getCacheDir(), "icons");
            assertTrue(directory.listFiles().length > 0);
            fixture.runtime.quiesceIconCache();
            cache.clearOwnedFiles();
            assertEquals(0, directory.listFiles().length);
            LauncherAppsInstalledAppCatalog next =
                    LauncherAppsInstalledAppCatalog.create(
                            3, Collections.singletonList(descriptor), Locale.ROOT);
            fixture.runtime.prepareCatalogIcons(next, plans, current);
            assertTrue(
                    fixture.runtime.reconcile(new LauncherAppsConfig(), next, 3).projectionReady());
            assertEquals(0, directory.listFiles().length);
            Field stopped = LauncherAppsRuntime.class.getDeclaredField("stopped");
            stopped.setAccessible(true);
            assertFalse(stopped.getBoolean(fixture.runtime));
            AppBean bean = new AppBean(0, 0, info.packageName);
            bean.setSubType(info.packageName);
            Field registryField = LauncherAppsRuntime.class.getDeclaredField("registry");
            registryField.setAccessible(true);
            ((LauncherAppsItemRegistry) registryField.get(fixture.runtime))
                    .register(bean, descriptor, 3, 0);
            View item = new View(fixture.application), icon = new View(fixture.application);
            TextView label = new TextView(fixture.application);
            Constructor<?> holder =
                    Class.forName("com.qinggan.launcher.base.adapter.AllAppAdapter$AppViewHolder")
                            .getDeclaredConstructor(View.class, View.class, TextView.class);
            holder.setAccessible(true);
            fixture.callbacks
                    .get("onBindViewHolder/2")
                    .invoke(
                            new Object[] {
                                new AllAppAdapter(Collections.singletonList(bean)),
                                holder.newInstance(item, icon, label),
                                0
                            });
            assertTrue(icon.getBackground() instanceof LauncherAppsIconDrawable);
            assertEquals("FMPLAY", label.getText().toString());
            assertEquals(0, directory.listFiles().length);
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void aNewInstalledCodeGenerationCannotReuseOldRenderedDerivatives() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        Field generation = ru.voboost.agents.AgentEntry.class.getDeclaredField("generationId");
        generation.setAccessible(true);
        Object prior = generation.get(null);
        java.io.File root =
                java.nio.file.Files.createTempDirectory(
                                new java.io.File(System.getProperty("java.io.tmpdir")).toPath(),
                                "codegen-")
                        .toFile();
        LauncherAppsIconCache cache = new LauncherAppsIconCache(root);
        try {
            int music =
                    fixture.application
                            .getResources()
                            .getIdentifier(
                                    "all_app_music_second",
                                    "drawable",
                                    fixture.application.getPackageName());
            AllAppDataManager.getAllApps(1)
                    .add(new AppBean(music, android.R.string.ok, "com.qinggan.app.music"));
            final java.util.concurrent.atomic.AtomicInteger loads =
                    new java.util.concurrent.atomic.AtomicInteger();
            LauncherAppsIconCache.Publication current =
                    new LauncherAppsIconCache.Publication() {
                        @Override
                        public boolean current() {
                            return true;
                        }
                    };
            generation.set(null, "code-A");
            LauncherAppsIconRenderPlan first = fixture.runtime.captureIconPlans()[1];
            first.prepare(
                    cache,
                    "same-package-version-theme",
                    new LauncherAppsIconRenderPlan.Source() {
                        @Override
                        public Bitmap load() {
                            loads.incrementAndGet();
                            Bitmap b = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
                            b.eraseColor(Color.RED);
                            return b;
                        }
                    },
                    current);
            first.prepare(
                    cache,
                    "same-package-version-theme",
                    new LauncherAppsIconRenderPlan.Source() {
                        @Override
                        public Bitmap load() {
                            throw new AssertionError("same installed code must reuse cache");
                        }
                    },
                    current);
            generation.set(null, "code-B");
            LauncherAppsIconRenderPlan next = fixture.runtime.captureIconPlans()[1];
            LauncherAppsIconRenderPlan.Prepared rebuilt =
                    next.prepare(
                            cache,
                            "same-package-version-theme",
                            new LauncherAppsIconRenderPlan.Source() {
                                @Override
                                public Bitmap load() {
                                    loads.incrementAndGet();
                                    Bitmap b =
                                            Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
                                    b.eraseColor(Color.BLUE);
                                    return b;
                                }
                            },
                            current);
            assertEquals(2, loads.get());
            assertTrue(
                    Color.blue(draw(rebuilt).getPixel(75, 75))
                            > Color.red(draw(rebuilt).getPixel(75, 75)));
        } finally {
            cache.close();
            generation.set(null, prior);
            fixture.runtime.stop();
        }
    }

    @Test
    public void emptyUserCatalogIsReadyWithoutInventingNativeIconResources() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            LauncherAppsInstalledAppCatalog empty =
                    LauncherAppsInstalledAppCatalog.create(2, Collections.emptyList(), Locale.ROOT);
            fixture.runtime.prepareCatalogIcons(
                    empty,
                    null,
                    new LauncherAppsIconCache.Publication() {
                        @Override
                        public boolean current() {
                            return true;
                        }
                    });
            assertTrue(
                    "no managed icon is awaiting rendering",
                    fixture.runtime
                            .reconcile(new LauncherAppsConfig(), empty, 2)
                            .projectionReady());
        } finally {
            fixture.runtime.stop();
        }
    }

    private static Bitmap draw(android.graphics.drawable.Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, 150, 150);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
    }
}
