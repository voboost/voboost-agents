package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.content.ContextWrapper;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.qinggan.launcher.base.adapter.AllAppAdapter;
import com.qinggan.launcher.base.bean.AppBean;
import com.qinggan.theme.SkinResourceManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

/** Final application Drawable pixels through production metadata, registry and captured OEM bind. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsIconRenderingTest {
    @Test
    public void missingOrChangedMusicDoesNotAffectNativeFrameOrColoredIcons() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        Field context = LauncherAppsRuntime.class.getDeclaredField("context");
        context.setAccessible(true);
        Object originalContext = context.get(fixture.runtime);
        try {
            Bitmap[] baseline = new Bitmap[2];
            for (int screen = 0; screen < 2; screen++)
                baseline[screen] =
                        render(
                                bind(fixture, new ColorDrawable(Color.RED), null, screen)
                                        .getBackground());
            for (Drawable music :
                    new Drawable[] {
                        new ColorDrawable(Color.TRANSPARENT),
                        new ColorDrawable(Color.GREEN),
                        resource(fixture, "all_app_music_second")
                    }) {
                SkinResourceManager.musicOverride = music;
                for (int screen = 0; screen < 2; screen++)
                    assertTrue(
                            "Music artwork cannot change native treatment",
                            baseline[screen].sameAs(
                                    render(
                                            bind(
                                                            fixture,
                                                            new ColorDrawable(Color.RED),
                                                            null,
                                                            screen)
                                                    .getBackground())));
            }
            Resources resources = fixture.application.getResources();
            Resources noMusic =
                    new Resources(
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
                    new ContextWrapper(fixture.application) {
                        @Override
                        public Resources getResources() {
                            return noMusic;
                        }
                    });
            for (int screen = 0; screen < 2; screen++)
                assertTrue(
                        "Missing Music is not a rendering capability failure",
                        baseline[screen].sameAs(
                                render(
                                        bind(fixture, new ColorDrawable(Color.RED), null, screen)
                                                .getBackground())));
        } finally {
            context.set(fixture.runtime, originalContext);
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    @Test
    public void adaptiveAndLegacyDrawablesUseNativeShapeGeometryWithoutChangingViews()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            for (Drawable icon :
                    new Drawable[] {
                        new AdaptiveIconDrawable(
                                new ColorDrawable(Color.TRANSPARENT),
                                resource(fixture, "fmplay_foreground_fixture")),
                        resource(fixture, "fmplay_legacy_fixture")
                    }) {
                icon.setBounds(9, 12, 85, 94);
                Rect original = new Rect(icon.getBounds());
                View view = bind(fixture, icon, null);
                assertStandaloneBounds(fixture, view.getBackground());
                assertEquals(original, icon.getBounds());
                assertEquals(150, view.getWidth());
                assertEquals(150, view.getHeight());
                assertEquals(2, view.getPaddingLeft());
                assertEquals(3, view.getPaddingTop());
                assertEquals(4, view.getPaddingRight());
                assertEquals(5, view.getPaddingBottom());
            }
        } finally {
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    @Test
    public void rebindUsesCurrentNativeFrameAndStateChangesInvalidateRenderedPixels()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            StateListDrawable icon = new StateListDrawable();
            icon.addState(new int[] {android.R.attr.state_pressed}, new ColorDrawable(Color.GREEN));
            icon.addState(new int[0], new ColorDrawable(Color.RED));
            View view = bind(fixture, icon, null);
            assertNativeExtent(fixture, view.getBackground());
            int previousColor = render(view.getBackground()).getPixel(75, 75);
            view.getBackground().setState(new int[] {android.R.attr.state_pressed});
            int pressedColor = render(view.getBackground()).getPixel(75, 75);
            assertTrue(brightness(pressedColor) > brightness(previousColor));
            SkinResourceManager.musicOverride = resource(fixture, "music_theme_fixture");
            Bitmap changedFrame = render(resource(fixture, "folder_hotseat"));
            for (int y = 0; y < changedFrame.getHeight(); y++)
                for (int x = 0; x < changedFrame.getWidth(); x++) {
                    int pixel = changedFrame.getPixel(x, y);
                    changedFrame.setPixel(
                            x,
                            y,
                            Color.argb(
                                    Color.alpha(pixel),
                                    Color.blue(pixel),
                                    Color.green(pixel),
                                    Color.red(pixel)));
                }
            SkinResourceManager.frameOverride =
                    new BitmapDrawable(fixture.application.getResources(), changedFrame);
            bind(fixture, new ColorDrawable(Color.BLUE), view);
            assertNativeExtent(fixture, view.getBackground());
            assertNotEquals(pressedColor, render(view.getBackground()).getPixel(75, 76));
            int themed = render(view.getBackground()).getPixel(75, 76);
            assertTrue(
                    "rebind must obtain the current native frame theme",
                    Color.red(themed) > Color.blue(themed));
        } finally {
            SkinResourceManager.musicOverride = null;
            SkinResourceManager.frameOverride = null;
            fixture.runtime.stop();
        }
    }

    @Test
    public void unregisteredNativeBeanKeepsTheActualOemDrawable() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Drawable nativeIcon = resource(fixture, "all_app_music");
            SkinResourceManager.musicOverride = nativeIcon;
            View view = nativeView(fixture);
            AppBean bean =
                    new AppBean(
                            resourceId(fixture, "all_app_music"),
                            android.R.string.ok,
                            "native.music");
            bindBean(fixture, bean, view);
            assertSame(nativeIcon, view.getBackground());
            assertEquals(2, view.getPaddingLeft());
            assertEquals(150, view.getWidth());
        } finally {
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    @Test
    public void nonSquareBoundaryContentAndTransparentIconsRemainUncropped() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Bitmap content = Bitmap.createBitmap(160, 80, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(content);
            Paint paint = new Paint();
            int[] colors = {Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW};
            for (int index = 0; index < 4; index++) {
                paint.setColor(colors[index]);
                int x = index % 2 == 0 ? 0 : content.getWidth() - 8;
                int y = index < 2 ? 0 : content.getHeight() - 8;
                canvas.drawRect(x, y, x + 8, y + 8, paint);
            }
            View view =
                    bind(
                            fixture,
                            new BitmapDrawable(fixture.application.getResources(), content),
                            null,
                            1);
            Bitmap output = render(view.getBackground());
            Rect bounds = occupied(output);
            assertNativeExtent(fixture, view.getBackground());
            assertEquals(
                    "aspect fitting permits only one antialias raster row",
                    bounds.width() / 2f,
                    bounds.height(),
                    1f);
            int left = bounds.left + 3, right = bounds.right - 4;
            int top = bounds.top + 3, bottom = bounds.bottom - 4;
            for (int[] point :
                    new int[][] {{left, top}, {right, top}, {left, bottom}, {right, bottom}}) {
                assertTrue(
                        "all four boundary contents must survive fitting",
                        Color.alpha(output.getPixel(point[0], point[1])) > 0);
            }
            assertTrue(
                    brightness(output.getPixel(left, top))
                            < brightness(output.getPixel(right, top)));
            assertTrue(
                    brightness(output.getPixel(left, bottom))
                            < brightness(output.getPixel(right, bottom)));
            bind(fixture, new ColorDrawable(Color.TRANSPARENT), view, 1);
            assertTrue(occupied(render(view.getBackground())).isEmpty());
            bind(fixture, new ColorDrawable(Color.TRANSPARENT), view, 0);
            assertTrue(
                    "an empty app icon does not add a native plate",
                    occupied(render(view.getBackground())).isEmpty());
        } finally {
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    @Test
    public void repeatedDrawsCachePixelsAndLevelChangesRefreshWithoutLeakingSourceBounds()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            AtomicInteger draws = new AtomicInteger();
            Drawable icon = new CountingDrawable(draws);
            icon.setBounds(11, 12, 31, 39);
            View view = bind(fixture, icon, null);
            Drawable fitted = view.getBackground();
            fitted.setBounds(0, 0, 150, 150);
            int cachedColor = render(fitted).getPixel(75, 75);
            assertEquals(cachedColor, render(fitted).getPixel(75, 75));
            assertEquals(1, draws.get());
            Field pixelsField = fitted.getClass().getDeclaredField("pixels");
            pixelsField.setAccessible(true);
            Bitmap priorPixels = (Bitmap) pixelsField.get(fitted);
            fitted.setLevel(1);
            assertTrue(
                    "owned pixels must be released when state invalidates the cache",
                    priorPixels.isRecycled());
            assertTrue(brightness(render(fitted).getPixel(75, 75)) > brightness(cachedColor));
            assertEquals(2, draws.get());
            Bitmap levelPixels = (Bitmap) pixelsField.get(fitted);
            fitted.setBounds(0, 0, 160, 140);
            assertTrue("bounds changes release the prior owned frame", levelPixels.isRecycled());
            fitted.setBounds(0, 0, 150, 150);
            final Bitmap[] activePixels = new Bitmap[1];
            fitted.draw(
                    new Canvas(Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888)) {
                        @Override
                        public void drawBitmap(Bitmap bitmap, float left, float top, Paint paint) {
                            activePixels[0] = bitmap;
                            fitted.setLevel(fitted.getLevel() + 1);
                            assertFalse(
                                    "invalidation cannot recycle a bitmap while Canvas consumes it",
                                    bitmap.isRecycled());
                            super.drawBitmap(bitmap, left, top, paint);
                        }
                    });
            assertTrue(
                    "deferred invalidation releases after drawing completes",
                    activePixels[0].isRecycled());
            assertEquals(new Rect(11, 12, 31, 39), icon.getBounds());
            assertEquals(0, icon.getLevel());
            Drawable privateIcon =
                    new Drawable() {
                        @Override
                        public void draw(Canvas canvas) {
                            Paint p = new Paint();
                            p.setColor(Color.YELLOW);
                            canvas.drawRect(getBounds(), p);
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
            privateIcon.setBounds(3, 7, 15, 19);
            Bitmap replaced = (Bitmap) pixelsField.get(view.getBackground());
            bind(fixture, privateIcon, view);
            if (replaced != null)
                assertTrue("recycling a holder releases its old raster", replaced.isRecycled());
            view.getBackground().setBounds(0, 0, 150, 150);
            assertNotEquals(Color.YELLOW, render(view.getBackground()).getPixel(75, 75));
            Bitmap uncachedPixels = (Bitmap) pixelsField.get(view.getBackground());
            render(view.getBackground());
            assertTrue(
                    "no-ConstantState replacement releases its previous frame",
                    uncachedPixels.isRecycled());
            assertEquals(new Rect(3, 7, 15, 19), privateIcon.getBounds());
            final Bitmap[] failedPixels = new Bitmap[1];
            Drawable failing =
                    new Drawable() {
                        @Override
                        public void draw(Canvas canvas) {
                            try {
                                Field bitmap = Canvas.class.getDeclaredField("mBitmap");
                                bitmap.setAccessible(true);
                                failedPixels[0] = (Bitmap) bitmap.get(canvas);
                            } catch (ReflectiveOperationException error) {
                                throw new AssertionError(error);
                            }
                            throw new IllegalStateException("fixture-render-failure");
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
            failing.setBounds(6, 7, 13, 17);
            bind(fixture, failing, view);
            try {
                render(view.getBackground());
                fail("render failure must propagate");
            } catch (IllegalStateException expected) {
                assertEquals("fixture-render-failure", expected.getMessage());
            }
            assertNotNull(failedPixels[0]);
            assertTrue(
                    "failed render releases its unreturned owned bitmap",
                    failedPixels[0].isRecycled());
            assertEquals(new Rect(6, 7, 13, 17), failing.getBounds());
        } finally {
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    @Test
    public void actualCanvasComparisonShowsNativeFrameRoundingAndLightInversion() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Drawable music = resource(fixture, "all_app_music");
            Drawable raw =
                    new AdaptiveIconDrawable(
                            new ColorDrawable(Color.TRANSPARENT),
                            resource(fixture, "fmplay_foreground_fixture"));
            Bitmap nativePixels = render(music), rawPixels = render(raw);
            Bitmap steel = render(bind(fixture, raw, null).getBackground());
            String destination = System.getenv("VOBOOST_LAUNCHER_ICON_PREVIEW_DIR");
            if (destination == null) return;
            File directory = new File(destination);
            assertTrue(directory.isDirectory() || directory.mkdirs());
            save(directory, "native-music.png", nativePixels);
            save(directory, "fmplay-actual-adaptive.png", rawPixels);
            save(directory, "fmplay-steel-music-fit.png", steel);
            save(directory, "native-frame.png", render(resource(fixture, "folder_hotseat")));
            save(
                    directory,
                    "native-left-cloud.png",
                    render(resource(fixture, "ic_app_cloudapp_main")));
            save(directory, "native-left-hicar.png", render(resource(fixture, "all_app_hicar")));
            save(directory, "native-right-cloud.png", render(resource(fixture, "ic_app_cloudapp")));
            Bitmap light = lightIcon();
            Drawable lightDrawable = new BitmapDrawable(fixture.application.getResources(), light);
            save(directory, "light-original.png", light);
            save(
                    directory,
                    "light-native-steel-inverted.png",
                    render(bind(fixture, lightDrawable, null).getBackground()));
            save(
                    directory,
                    "light-right-rounded-original.png",
                    render(bind(fixture, lightDrawable, null, 1).getBackground()));
            String inputs = System.getenv("VOBOOST_LAUNCHER_ICON_PREVIEW_INPUTS");
            if (inputs != null)
                for (File file : new File(inputs).listFiles()) {
                    if (!file.getName().endsWith(".png")) continue;
                    Drawable app = Drawable.createFromPath(file.getAbsolutePath());
                    assertNotNull(app);
                    save(directory, file.getName() + "-original.png", render(app));
                    save(
                            directory,
                            file.getName() + "-left.png",
                            render(bind(fixture, app, null).getBackground()));
                    save(
                            directory,
                            file.getName() + "-right.png",
                            render(bind(fixture, app, null, 1).getBackground()));
                }
            java.util.List<String> previewFailures = new java.util.ArrayList<>();
            String apks = System.getenv("VOBOOST_LAUNCHER_ICON_PREVIEW_APKS");
            if (apks != null)
                for (String path :
                        Files.readAllLines(new File(apks).toPath(), StandardCharsets.UTF_8)) {
                    if (!path.trim().isEmpty()) {
                        try {
                            previewApk(fixture, new File(path), directory);
                        } catch (Throwable failure) {
                            java.io.StringWriter trace = new java.io.StringWriter();
                            failure.printStackTrace(new java.io.PrintWriter(trace));
                            Files.write(
                                    new File(
                                                    directory,
                                                    new File(path).getParentFile().getName()
                                                            + "-preview-error.txt")
                                            .toPath(),
                                    trace.toString().getBytes(StandardCharsets.UTF_8));
                            previewFailures.add(path + ": " + failure);
                        }
                    }
                }
            assertTrue("APK previews failed: " + previewFailures, previewFailures.isEmpty());
        } finally {
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    @Test
    public void retainedAdaptiveApkPreservesItsEntireAuthorForegroundWithoutExternalFrame()
            throws Throwable {
        String path = System.getenv("VOBOOST_AUTHORED_ADAPTIVE_APK");
        org.junit.Assume.assumeNotNull(path);
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        AssetManager assets = AssetManager.class.getDeclaredConstructor().newInstance();
        try {
            Method add = AssetManager.class.getDeclaredMethod("addAssetPath", String.class);
            add.setAccessible(true);
            int cookie = (Integer) add.invoke(assets, path);
            assertTrue(cookie != 0);
            Resources resources = new Resources(assets,
                    fixture.application.getResources().getDisplayMetrics(),
                    fixture.application.getResources().getConfiguration());
            int icon = previewIcon(assets, cookie);
            LauncherAppsIconResolution.Selection selected =
                    LauncherAppsIconResolution.select(resources, icon);
            assertNotNull("declared flat background and inset figure", selected.pixels);
            assertTrue(selected.authoredCoverage);
            assertEquals("authored-adaptive-vector-separate-alpha", selected.quality);
            Bitmap original = previewSelectedInput(resources, icon, selected,
                    resources.getDrawable(icon));
            int width = original.getWidth(), height = original.getHeight();
            int left = width, top = height, right = 0, bottom = 0;
            for (int y = 0; y < height; y++)
                for (int x = 0; x < width; x++)
                    if (Color.alpha(original.getPixel(x, y)) >= 4) {
                        left = Math.min(left, x);
                        top = Math.min(top, y);
                        right = Math.max(right, x + 1);
                        bottom = Math.max(bottom, y + 1);
                    }
            Bitmap expected = Bitmap.createBitmap(original, left, top, right-left, bottom-top);
            assertTrue("every body, screen, control and antialias pixel is preserved",
                    expected.sameAs(selected.pixels));
            Bitmap actual = LauncherAppsFramelessIconTest.render(selected.pixels, true, true,
                    LauncherAppsFramelessIconTest.material(false));
            assertEquals("external native frame is omitted", 0, Color.alpha(actual.getPixel(0, 0)));
            expected.recycle();
            original.recycle();
            selected.pixels.recycle();
            actual.recycle();
        } finally {
            assets.close();
            fixture.runtime.stop();
        }
    }

    private static int previewIcon(AssetManager assets, int cookie) throws Exception {
        int application = 0, candidate = 0, componentDepth = -1;
        boolean main = false, launcher = false, enabled = true;
        String android = "http://schemas.android.com/apk/res/android";
        try (XmlResourceParser manifest =
                assets.openXmlResourceParser(cookie, "AndroidManifest.xml")) {
            for (int event = manifest.getEventType();
                    event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT;
                    event = manifest.next()) {
                String name = manifest.getName();
                if (event == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    if ("application".equals(name))
                        application = manifest.getAttributeResourceValue(android, "icon", 0);
                    else if ("activity".equals(name) || "activity-alias".equals(name)) {
                        componentDepth = manifest.getDepth();
                        candidate =
                                manifest.getAttributeResourceValue(android, "icon", application);
                        enabled = manifest.getAttributeBooleanValue(android, "enabled", true);
                    } else if (componentDepth > 0 && "intent-filter".equals(name)) {
                        main = launcher = false;
                    } else if (componentDepth > 0 && "action".equals(name)) {
                        main |=
                                "android.intent.action.MAIN"
                                        .equals(manifest.getAttributeValue(android, "name"));
                    } else if (componentDepth > 0 && "category".equals(name)) {
                        launcher |=
                                "android.intent.category.LAUNCHER"
                                        .equals(manifest.getAttributeValue(android, "name"));
                    }
                } else if (event == org.xmlpull.v1.XmlPullParser.END_TAG) {
                    if ("intent-filter".equals(name)
                            && componentDepth > 0
                            && main
                            && launcher
                            && enabled) return candidate;
                    if (manifest.getDepth() == componentDepth) componentDepth = -1;
                }
            }
        }
        return application;
    }

    private static Bitmap previewSelectedInput(
            Resources resources,
            int icon,
            LauncherAppsIconResolution.Selection selected,
            Drawable fallback)
            throws Exception {
        if (selected.pixels == null) return render(fallback);
        int resource = icon;
        String target = selected.quality.contains("monochrome") ? "monochrome" : "foreground";
        android.util.TypedValue value = new android.util.TypedValue();
        resources.getValue(icon, value, true);
        if (value.string != null && value.string.toString().endsWith(".xml")) {
            try (android.content.res.XmlResourceParser parser = resources.getXml(icon)) {
                String layer = null;
                for (int event = parser.getEventType();
                        event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT;
                        event = parser.next()) {
                    if (event != org.xmlpull.v1.XmlPullParser.START_TAG) continue;
                    if (parser.getDepth() == 2) layer = parser.getName();
                    if (target.equals(layer)) {
                        int candidate =
                                parser.getAttributeResourceValue(
                                        "http://schemas.android.com/apk/res/android",
                                        "drawable",
                                        0);
                        if (candidate != 0) {
                            resource = candidate;
                            break;
                        }
                    }
                }
            }
        }
        LauncherAppsIconResolution.Selection raw =
                LauncherAppsIconResolution.selectRaster(resources, resource);
        if (raw.pixels != null) return raw.pixels;
        Drawable drawable = resources.getDrawable(resource, null).mutate();
        drawable.setState(new int[0]);
        Bitmap input = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, 1024, 1024);
        drawable.draw(new Canvas(input));
        return input;
    }

    private static void previewApk(
            LauncherAppsOrderPersistenceTest.Fixture fixture, File apk, File directory)
            throws Throwable {
        String name =
                apk.getName().equals("base.apk")
                        ? apk.getParentFile().getName() + "-base.apk"
                        : apk.getName();
        AssetManager assets = AssetManager.class.getDeclaredConstructor().newInstance();
        try {
            Method addAssetPath =
                    AssetManager.class.getDeclaredMethod("addAssetPath", String.class);
            addAssetPath.setAccessible(true);
            int cookie = (Integer) addAssetPath.invoke(assets, apk.getAbsolutePath());
            assertTrue("APK must have a readable resource table: " + apk, cookie != 0);
            int icon = previewIcon(assets, cookie);
            assertTrue("APK application icon must be declared: " + apk, icon != 0);
            Resources resources =
                    new Resources(
                            assets,
                            fixture.application.getResources().getDisplayMetrics(),
                            fixture.application.getResources().getConfiguration());
            Drawable drawable = resources.getDrawableForDensity(icon, 640, null);
            assertNotNull(drawable);
            save(directory, name + "-original.png", render(drawable));
            if (drawable instanceof AdaptiveIconDrawable)
                save(
                        directory,
                        name + "-foreground.png",
                        render(((AdaptiveIconDrawable) drawable).getForeground()));
            save(
                    directory,
                    name + "-left.png",
                    render(bind(fixture, drawable, null).getBackground()));
            save(
                    directory,
                    name + "-right.png",
                    render(bind(fixture, drawable, null, 1).getBackground()));
            final LauncherAppsIconResolution.Selection rawSelection =
                    LauncherAppsIconResolution.select(resources, icon);
            Bitmap input = previewSelectedInput(resources, icon, rawSelection, drawable);
            save(directory, name + "-input.png", input);
            input.recycle();
            Files.write(
                    new File(directory, name + "-source-quality.txt").toPath(),
                    (rawSelection.quality + "; authored=" + rawSelection.authoredCoverage)
                            .getBytes(StandardCharsets.UTF_8));
            if (rawSelection.pixels != null) {
                save(directory, name + "-source.png", rawSelection.pixels);
                LauncherAppsIconResolution.Selection cut =
                        LauncherAppsAdaptiveForeground.coverage(
                                rawSelection.pixels.copy(Bitmap.Config.ARGB_8888, false),
                                "archive");
                if (cut.pixels != null) {
                    save(directory, name + "-cutout.png", cut.pixels);
                    cut.pixels.recycle();
                }
            }
            Bitmap nativeFrame = render(resource(fixture, "folder_hotseat"));
            final LauncherAppsIconRenderPlan plan =
                    new LauncherAppsIconRenderPlan(
                            fixture.application.getResources(),
                            nativeFrame,
                            nativeFrame,
                            render(resource(fixture, "ic_app_cloudapp_main")),
                            render(resource(fixture, "ic_app_cloudapp")),
                            150,
                            150,
                            true,
                            "retained-preview",
                            "native",
                            0,
                            render(resource(fixture, "all_app_music")));
            Field materialField = LauncherAppsIconRenderPlan.class.getDeclaredField("material");
            materialField.setAccessible(true);
            save(directory, name + "-material.png", (Bitmap) materialField.get(plan));
            final Bitmap retained = render(drawable);
            LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
            try {
                LauncherAppsIconRenderPlan.Prepared prepared =
                        plan.prepare(
                                cache,
                                name,
                                new LauncherAppsIconRenderPlan.Source() {
                                    @Override
                                    public Bitmap load() {
                                        return retained;
                                    }

                                    @Override
                                    public boolean retainedBackground() {
                                        return true;
                                    }
                                },
                                new LauncherAppsIconCache.Publication() {
                                    @Override
                                    public boolean current() {
                                        return true;
                                    }
                                });
                save(directory, name + "-retained-plan.png", render(prepared));
                if (rawSelection.pixels != null) {
                    LauncherAppsIconRenderPlan.Prepared selected =
                            plan.prepare(
                                    cache,
                                    name + "-selected",
                                    new LauncherAppsIconRenderPlan.Source() {
                                        @Override
                                        public Bitmap load() {
                                            return rawSelection.pixels;
                                        }

                                        @Override
                                        public boolean authoredCoverage() {
                                            return rawSelection.authoredCoverage;
                                        }
                                    },
                                    new LauncherAppsIconCache.Publication() {
                                        @Override
                                        public boolean current() {
                                            return true;
                                        }
                                    });
                    save(directory, name + "-left.png", render(selected));
                    rawSelection.pixels.recycle();
                } else {
                    save(directory, name + "-left.png", render(prepared));
                }
            } finally {
                cache.close();
            }

        } finally {
            assets.close();
        }
    }

    private static void save(File directory, String name, Bitmap pixels) throws Exception {
        try (FileOutputStream stream = new FileOutputStream(new File(directory, name))) {
            assertTrue(pixels.compress(Bitmap.CompressFormat.PNG, 100, stream));
        }
    }

    private static final class CountingDrawable extends Drawable {
        private final AtomicInteger draws;

        CountingDrawable(AtomicInteger draws) {
            this.draws = draws;
        }

        @Override
        public void draw(Canvas canvas) {
            draws.incrementAndGet();
            Paint paint = new Paint();
            paint.setColor(getLevel() == 0 ? Color.BLUE : Color.RED);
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

        @Override
        public ConstantState getConstantState() {
            return new ConstantState() {
                @Override
                public Drawable newDrawable() {
                    return new CountingDrawable(draws);
                }

                @Override
                public int getChangingConfigurations() {
                    return 0;
                }
            };
        }
    }

    @Test
    public void steelRenderingReusesNativeFrameRimAndTopLightWithRecognizableDetail()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Bitmap retained = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
            for (int y = 0; y < 150; y++)
                for (int x = 0; x < 150; x++)
                    retained.setPixel(
                            x,
                            y,
                            Color.rgb(
                                    30 + x / 2 + ((x / 7 + y / 9) % 2) * 20,
                                    10 + y / 4,
                                    70 + (x + y) / 4));
            Paint white = new Paint();
            white.setColor(Color.WHITE);
            new Canvas(retained).drawCircle(75, 75, 16, white);
            assertNull(
                    "textured field cannot be safely separated from its symbol",
                    LauncherAppsAdaptiveForeground.coverage(
                                    retained.copy(Bitmap.Config.ARGB_8888, false),
                                    "ambiguous-frame-fixture")
                            .pixels);
            Drawable input = new BitmapDrawable(fixture.application.getResources(), retained);
            Bitmap steel = render(bind(fixture, input, null).getBackground());
            Rect bounds = occupied(steel);
            assertNativeExtent(fixture, bind(fixture, input, null).getBackground());
            boolean cool = false;
            float darkest = 255, lightest = 0;
            for (int y = 0; y < steel.getHeight(); y++)
                for (int x = 0; x < steel.getWidth(); x++) {
                    int pixel = steel.getPixel(x, y);
                    if (Color.alpha(pixel) == 0) continue;
                    assertTrue(
                            "steel pixels are blue-gray",
                            Color.blue(pixel) >= Color.green(pixel)
                                    && Color.green(pixel) >= Color.red(pixel));
                    cool |= Color.blue(pixel) > Color.red(pixel);
                    darkest = Math.min(darkest, brightness(pixel));
                    lightest = Math.max(lightest, brightness(pixel));
                }
            assertTrue("actual native frame retains a cool steel tint", cool);
            assertTrue(
                    "the logo's bright dots remain distinct from the dark field",
                    lightest - darkest > 100);
            assertEquals(occupied(render(resource(fixture, "folder_hotseat"))), bounds);
            Bitmap reflection =
                    render(bind(fixture, new ColorDrawable(Color.BLACK), null).getBackground());
            Bitmap frame = render(resource(fixture, "folder_hotseat"));
            Bitmap surface = render(resource(fixture, "ic_app_cloudapp_main"));
            for (int y = 0; y < frame.getHeight(); y++)
                for (int x = 0; x < frame.getWidth(); x++) {
                    if (Color.alpha(surface.getPixel(x, y)) != 0) continue;
                    assertEquals(
                            "native rim keeps its antialiased footprint",
                            Color.alpha(frame.getPixel(x, y)) == 0,
                            Color.alpha(reflection.getPixel(x, y)) == 0);
                    if (Color.alpha(frame.getPixel(x, y)) >= 100)
                        for (int shift : new int[] {16, 8, 0})
                            assertEquals(
                                    "the unscaled native rim preserves lighting",
                                    (frame.getPixel(x, y) >>> shift) & 255,
                                    (reflection.getPixel(x, y) >>> shift) & 255,
                                    2);
                }
            for (int y = bounds.top; y < bounds.bottom; y++)
                for (int x = bounds.left; x < bounds.right; x++) {
                    int actual = reflection.getPixel(x, y), expected = frame.getPixel(x, y);
                    assertEquals(
                            "native frame alpha footprint",
                            Color.alpha(expected) == 0,
                            Color.alpha(actual) == 0);
                    if (Color.alpha(expected) < 100) continue;
                    assertEquals("native frame red", Color.red(expected), Color.red(actual), 2);
                    assertEquals(
                            "native frame green", Color.green(expected), Color.green(actual), 2);
                    assertEquals("native frame blue", Color.blue(expected), Color.blue(actual), 2);
                }
            int center = Math.round(bounds.exactCenterX());
            assertTrue(
                    "the actual native top light is retained",
                    brightness(reflection.getPixel(center, bounds.top + bounds.height() / 8))
                            > brightness(
                                            reflection.getPixel(
                                                    center, bounds.bottom - bounds.height() / 8))
                                    + 20);
            assertTrue(
                    "lit rim is brighter than the material below it",
                    brightness(reflection.getPixel(center, bounds.top + 1))
                            > brightness(
                                    reflection.getPixel(center, bounds.top + bounds.height() / 4)));
        } finally {
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    @Test
    public void retainedBackgroundDoesNotWashOutNativeFrameLighting() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Bitmap source = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
            source.eraseColor(Color.rgb(0, 181, 230));
            Paint paint = new Paint();
            paint.setColor(Color.rgb(60, 100, 145));
            new Canvas(source).drawRect(115, 0, 150, 35, paint);
            paint.setColor(Color.WHITE);
            new Canvas(source).drawCircle(75, 75, 20, paint);
            Bitmap frame = render(resource(fixture, "folder_hotseat"));
            Bitmap surface = render(resource(fixture, "ic_app_cloudapp_main"));
            Method compose =
                    LauncherAppsIconDrawable.class.getDeclaredMethod(
                            "nativeSteel", Bitmap.class, Bitmap.class, Bitmap.class);
            compose.setAccessible(true);
            compose.invoke(null, source, frame, surface);
            for (int[] point : new int[][] {{26, 30}, {28, 70}, {120, 70}, {75, 30}, {75, 115}}) {
                int expected = frame.getPixel(point[0], point[1]);
                int actual = source.getPixel(point[0], point[1]);
                for (int shift : new int[] {16, 8, 0})
                    assertEquals(
                            "retained field preserves OEM light at " + point[0] + "," + point[1],
                            (expected >>> shift) & 255,
                            (actual >>> shift) & 255,
                            2);
            }
            assertEquals(
                    "corner coverage does not leave a dark arc behind the rim",
                    230,
                    Color.alpha(source.getPixel(30, 28)));
            assertTrue(
                    "outer corner remains antialiased",
                    Color.alpha(source.getPixel(31, 25)) > 0
                            && Color.alpha(source.getPixel(31, 25)) < 230);
            assertEquals("nothing is painted outside the OEM corner", 0, source.getPixel(26, 25));
            assertTrue(
                    "author symbol stays recognizable",
                    brightness(source.getPixel(75, 75)) > brightness(frame.getPixel(75, 75)) + 80);
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void retainedBackgroundPreservesDarkAuthoredBandAndInternalDetails() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Bitmap source = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
            source.eraseColor(Color.rgb(0, 181, 230));
            Canvas canvas = new Canvas(source);
            Paint paint = new Paint();
            paint.setColor(Color.rgb(55, 90, 125));
            canvas.drawRect(95, 0, 150, 60, paint);
            canvas.drawRect(65, 80, 80, 90, paint);
            paint.setColor(Color.WHITE);
            canvas.drawRect(100, 44, 106, 50, paint);
            canvas.drawCircle(75, 65, 10, paint);
            Bitmap frame = render(resource(fixture, "folder_hotseat"));
            Bitmap surface = render(resource(fixture, "ic_app_cloudapp_main"));
            Method compose =
                    LauncherAppsIconDrawable.class.getDeclaredMethod(
                            "nativeSteel", Bitmap.class, Bitmap.class, Bitmap.class);
            compose.setAccessible(true);
            compose.invoke(null, source, frame, surface);
            assertTrue(
                    "authored corner band stays darker than the native field",
                    brightness(source.getPixel(110, 50))
                            < brightness(frame.getPixel(110, 50)) - 20);
            for (int[] endpoint : new int[][] {{123, 50}, {100, 27}})
                assertTrue(
                        "authored band reaches the inner side of the native contour",
                        brightness(source.getPixel(endpoint[0], endpoint[1]))
                                < brightness(frame.getPixel(endpoint[0], endpoint[1])) - 15);
            assertTrue(
                    "bright lettering stays visible on its dark band",
                    brightness(source.getPixel(103, 47))
                            > brightness(frame.getPixel(103, 47)) + 50);
            assertTrue(
                    "dark internal author detail is not discarded with the background",
                    brightness(source.getPixel(75, 85)) < brightness(frame.getPixel(75, 85)) - 15);
            for (int shift : new int[] {16, 8, 0})
                assertEquals(
                        "authored darkness does not recolor the native rim",
                        (frame.getPixel(124, 50) >>> shift) & 255,
                        (source.getPixel(124, 50) >>> shift) & 255,
                        2);
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void nativeFrameLightingDoesNotDependOnMusic() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Bitmap nativePixels = render(resource(fixture, "all_app_music"));
            Rect nativeBounds = occupied(nativePixels);
            Bitmap baseline = null;
            for (boolean extraSymbol : new boolean[] {false, true}) {
                if (extraSymbol) {
                    Bitmap modified = nativePixels.copy(Bitmap.Config.ARGB_8888, true);
                    Paint white = new Paint();
                    white.setColor(Color.WHITE);
                    int extent = Math.max(nativeBounds.width(), nativeBounds.height());
                    new Canvas(modified)
                            .drawRect(
                                    nativeBounds.exactCenterX() + extent / 4f,
                                    nativeBounds.exactCenterY() - extent / 3f,
                                    nativeBounds.exactCenterX() + extent / 3f,
                                    nativeBounds.exactCenterY() - extent / 4f,
                                    white);
                    SkinResourceManager.musicOverride =
                            new BitmapDrawable(fixture.application.getResources(), modified);
                }
                Bitmap result =
                        render(bind(fixture, new ColorDrawable(Color.BLACK), null).getBackground());
                if (baseline == null) baseline = result;
                else
                    assertTrue(
                            "the actual frame light is independent of Music's white symbols",
                            baseline.sameAs(result));
            }
        } finally {
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    private static float brightness(int color) {
        return 0.2126f * Color.red(color)
                + 0.7152f * Color.green(color)
                + 0.0722f * Color.blue(color);
    }

    @Test
    public void flatBackgroundMattePreservesPolarityAndOmitsFrame() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Bitmap light = lightIcon();
            Bitmap dark = light.copy(Bitmap.Config.ARGB_8888, true);
            for (int y = 0; y < dark.getHeight(); y++)
                for (int x = 0; x < dark.getWidth(); x++) {
                    int pixel = dark.getPixel(x, y);
                    dark.setPixel(
                            x,
                            y,
                            Color.argb(
                                    Color.alpha(pixel),
                                    255 - Color.red(pixel),
                                    255 - Color.green(pixel),
                                    255 - Color.blue(pixel)));
                }
            Drawable source = new BitmapDrawable(fixture.application.getResources(), light);
            Drawable inverse = new BitmapDrawable(fixture.application.getResources(), dark);
            Bitmap result = render(bind(fixture, source, null).getBackground());
            Bitmap expected = render(bind(fixture, inverse, null).getBackground());
            int maximum = 0;
            for (int y = 0; y < result.getHeight(); y++)
                for (int x = 0; x < result.getWidth(); x++) {
                    int actual = result.getPixel(x, y), wanted = expected.getPixel(x, y);
                    for (int shift : new int[] {0, 8, 16, 24})
                        maximum =
                                Math.max(
                                        maximum,
                                        Math.abs(
                                                ((actual >>> shift) & 255)
                                                        - ((wanted >>> shift) & 255)));
                }
            String destination = System.getenv("VOBOOST_LAUNCHER_ICON_PREVIEW_DIR");
            if (destination != null) {
                save(new File(destination), "inversion-light-source-result.png", result);
                save(new File(destination), "inversion-dark-source-result.png", expected);
                Files.write(
                        new File(destination, "inversion-channel-difference.txt").toPath(),
                        Collections.singletonList("maximum ARGB channel difference=" + maximum),
                        StandardCharsets.UTF_8);
            }
            assertTrue(
                    "two matte/resampling passes preserve polarity within bounded raster"
                            + " quantization; maximum channel error="
                            + maximum,
                    maximum <= 8);
            assertEquals(
                    "separated foreground retains opaque coverage",
                    255,
                    Color.alpha(result.getPixel(75, 75)));
            assertTrue(
                    "separated foreground uses visible native material without a brightness boost",
                    brightness(result.getPixel(75, 75)) > 0);
            Bitmap nativeField =
                    render(bind(fixture, new ColorDrawable(Color.BLACK), null).getBackground());
            assertEquals(
                    "the removed white field remains transparent",
                    0,
                    Color.alpha(result.getPixel(75, 145)));
            assertStandaloneBounds(fixture, bind(fixture, source, null).getBackground());
            Bitmap right = render(bind(fixture, source, null, 1).getBackground());
            assertEquals(
                    "right-side colors keep the dark symbol",
                    Color.rgb(40, 40, 40),
                    right.getPixel(75, 75));
            assertEquals(
                    "right-side colors keep the light field", Color.WHITE, right.getPixel(75, 110));
        } finally {
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    private static Bitmap lightIcon() {
        Bitmap icon = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(icon);
        canvas.drawColor(Color.WHITE);
        Paint symbol = new Paint();
        symbol.setColor(Color.rgb(40, 40, 40));
        canvas.drawRect(50, 50, 100, 100, symbol);
        return icon;
    }

    @Test
    public void incompleteNativeStylePreservesOriginalDrawable() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        Field context = LauncherAppsRuntime.class.getDeclaredField("context");
        context.setAccessible(true);
        Object original = context.get(fixture.runtime);
        try {
            for (String missing :
                    new String[] {
                        "folder_hotseat", "ic_app_cloudapp_main", "ic_app_cloudapp", "all"
                    }) {
                Resources originalResources = fixture.application.getResources();
                Resources limited =
                        new Resources(
                                originalResources.getAssets(),
                                originalResources.getDisplayMetrics(),
                                originalResources.getConfiguration()) {
                            @Override
                            public int getIdentifier(String name, String type, String packageName) {
                                if (name.equals(missing)
                                        || ("all".equals(missing)
                                                && ("folder_hotseat".equals(name)
                                                        || "ic_app_cloudapp_main".equals(name)
                                                        || "ic_app_cloudapp".equals(name))))
                                    return 0;
                                return super.getIdentifier(name, type, packageName);
                            }
                        };
                context.set(
                        fixture.runtime,
                        new ContextWrapper(fixture.application) {
                            @Override
                            public Resources getResources() {
                                return limited;
                            }
                        });
                for (int screen : new int[] {0, 1}) {
                    Drawable source = new ColorDrawable(Color.RED);
                    Bitmap actual = render(bind(fixture, source, null, screen).getBackground());
                    Bitmap expected = render(source);
                    assertTrue(
                            "missing "
                                    + missing
                                    + " retains the complete prior branch on screen "
                                    + screen,
                            expected.sameAs(actual));
                }
            }
        } finally {
            context.set(fixture.runtime, original);
            fixture.runtime.stop();
        }
    }

    @Test
    public void unavailableNativeThemePreservesOriginalAppDrawable() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            for (String resource :
                    new String[] {"folder_hotseat", "ic_app_cloudapp_main", "ic_app_cloudapp"})
                for (boolean nullValue : new boolean[] {false, true}) {
                    SkinResourceManager.unavailableResource = resource;
                    SkinResourceManager.returnNull = nullValue;
                    assertNull(
                            "transient theme failure leaves prewarm pending",
                            fixture.runtime.captureIconPlans());
                    for (int screen = 0; screen < 2; screen++) {
                        Drawable source = new ColorDrawable(Color.RED);
                        assertTrue(
                                "unavailable " + resource + " preserves original screen " + screen,
                                render(source)
                                        .sameAs(
                                                render(
                                                        bind(fixture, source, null, screen)
                                                                .getBackground())));
                    }
                }
            SkinResourceManager.unavailableResource = null;
            assertNotNull(
                    "theme recovery can retry preparation", fixture.runtime.captureIconPlans());
            SkinResourceManager.unavailableResource = "folder_hotseat";
            SkinResourceManager.fatal = true;
            try {
                fixture.runtime.captureIconPlans();
                fail("fatal native resource failure must escape");
            } catch (VirtualMachineError expected) {
                assertEquals("native-resource-fatal", expected.getMessage());
            }
        } finally {
            SkinResourceManager.unavailableResource = null;
            SkinResourceManager.returnNull = false;
            SkinResourceManager.fatal = false;
            fixture.runtime.stop();
        }
    }

    @Test
    public void rightScreenUsesLargerNativeRadiusWithoutChangingApplicationRgb() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Drawable app = new ColorDrawable(Color.RED);
            Bitmap right = render(bind(fixture, app, null, 1).getBackground());
            Bitmap left = render(bind(fixture, app, null, 0).getBackground());
            Rect bounds = occupied(right);
            assertNativeExtent(fixture, bind(fixture, app, null, 1).getBackground());
            assertNotEquals(
                    "metal frame and colored stock have independent native sizes",
                    occupied(left),
                    bounds);
            Bitmap nativeMask = nativeColorCore(render(resource(fixture, "ic_app_cloudapp")));
            Bitmap fittedMask =
                    fitRaw(
                            nativeMask,
                            nativeColorCore(render(resource(fixture, "ic_app_cloudapp"))));
            Bitmap fittedApp =
                    fitRaw(
                            render(app),
                            nativeColorCore(render(resource(fixture, "ic_app_cloudapp"))));
            Bitmap nativeArtwork = render(resource(fixture, "ic_app_cloudapp"));
            int restoredEdgePixels = 0;
            for (int y = 0; y < right.getHeight(); y++)
                for (int x = 0; x < right.getWidth(); x++) {
                    int alpha =
                            Color.alpha(fittedMask.getPixel(x, y))
                                    * Color.alpha(fittedApp.getPixel(x, y))
                                    / 255;
                    int actualAlpha = Color.alpha(right.getPixel(x, y));
                    if (alpha != 0) {
                        // Every formerly accepted body pixel retains its exact coverage.
                        assertEquals("native rounded body at " + x + "," + y, alpha, actualAlpha);
                    } else if (actualAlpha != 0) {
                        // Previously clipped low-alpha native corners must never gain invented
                        // coverage.
                        assertTrue(
                                "native edge coverage at " + x + "," + y,
                                actualAlpha <= Color.alpha(nativeArtwork.getPixel(x, y)));
                        restoredEdgePixels++;
                    }
                    if (actualAlpha != 0)
                        assertEquals(
                                "app RGB is unchanged even on translucent corners",
                                Color.RED & 0xffffff,
                                right.getPixel(x, y) & 0xffffff);
                }
            assertTrue("native subpixel corner coverage is retained", restoredEdgePixels > 0);
            assertEquals(
                    "stock partial-alpha corner is not hard-clipped",
                    Color.alpha(nativeArtwork.getPixel(25, 10)),
                    Color.alpha(right.getPixel(25, 10)));
            assertTrue(
                    "fixture actually contains partial coverage at the asserted corner",
                    Color.alpha(nativeArtwork.getPixel(25, 10)) > 0
                            && Color.alpha(nativeArtwork.getPixel(25, 10)) < 64);
            assertEquals(
                    "remote stock shadow is not used as icon coverage",
                    0,
                    Color.alpha(right.getPixel(50, 5)));
            int offset = bounds.width() / 20;
            int rightCorner =
                    Color.alpha(right.getPixel(bounds.left + offset, bounds.top + offset));
            assertTrue(
                    "right native radius removes the formerly opaque square corner",
                    rightCorner < 255);
            assertEquals(
                    "color footprint is the stock Cloud core",
                    occupied(nativeColorCore(render(resource(fixture, "ic_app_cloudapp")))),
                    bounds);
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void metalCoverageUsesNativeAppSurfaceInsteadOfTranslucentFolderReflection()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Bitmap nativeSurface = render(resource(fixture, "ic_app_cloudapp_main"));
            int[] counts = new int[256];
            for (int y = 0; y < nativeSurface.getHeight(); y++)
                for (int x = 0; x < nativeSurface.getWidth(); x++)
                    counts[Color.alpha(nativeSurface.getPixel(x, y))]++;
            int coverage = 1;
            for (int alpha = 2; alpha < counts.length; alpha++)
                if (counts[alpha] > counts[coverage]) coverage = alpha;
            for (int y = 0; y < nativeSurface.getHeight(); y++)
                for (int x = 0; x < nativeSurface.getWidth(); x++) {
                    int alpha = Math.min(coverage, Color.alpha(nativeSurface.getPixel(x, y)));
                    nativeSurface.setPixel(x, y, Color.argb(alpha, 255, 255, 255));
                }
            Bitmap expected = nativeSurface;
            Bitmap actual =
                    render(bind(fixture, new ColorDrawable(Color.BLACK), null).getBackground());
            Rect body = occupied(expected);
            int top = body.top + body.height() / 12;
            for (int x = body.left + body.width() / 3; x < body.right - body.width() / 3; x++) {
                assertEquals(
                        "native highlight must not become opaque folder reflection at " + x,
                        Color.alpha(expected.getPixel(x, top)),
                        Color.alpha(actual.getPixel(x, top)));
            }
            assertNativeExtent(
                    fixture, bind(fixture, new ColorDrawable(Color.BLACK), null).getBackground());
        } finally {
            fixture.runtime.stop();
        }
    }

    private static View bind(
            LauncherAppsOrderPersistenceTest.Fixture fixture, Drawable icon, View recycled)
            throws Throwable {
        return bind(fixture, icon, recycled, 0);
    }

    private static View bind(
            LauncherAppsOrderPersistenceTest.Fixture fixture,
            Drawable icon,
            View recycled,
            int screenId)
            throws Throwable {
        PackageInfo info = new PackageInfo();
        info.packageName = LauncherAppsOrderPersistenceTest.PACKAGE;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = info.packageName;
        info.applicationInfo.uid = 10001;
        info.applicationInfo.enabled = true;
        LauncherAppsPackageIconReadinessTest.activity(info);
        Shadows.shadowOf(fixture.application.getPackageManager()).installPackage(info);
        Shadows.shadowOf(fixture.application.getPackageManager())
                .setApplicationIcon(info.packageName, icon);
        AppBean bean = new AppBean(0, 0, info.packageName);
        bean.setSubType(info.packageName);
        Field field = LauncherAppsRuntime.class.getDeclaredField("registry");
        field.setAccessible(true);
        ((LauncherAppsItemRegistry) field.get(fixture.runtime))
                .register(
                        bean,
                        new LauncherAppsInstalledAppDescriptor(
                                info.packageName, info.packageName + "/.Main", "FMPLAY", 1),
                        1,
                        screenId);
        View view = recycled == null ? nativeView(fixture) : recycled;
        bindBean(fixture, bean, view);
        screens.put(view.getBackground(), screenId);
        return view;
    }

    @Test
    public void recycledHolderSelectsNativeStyleForCurrentPhysicalScreen() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            Drawable original = new ColorDrawable(Color.RED);
            View view = null;
            for (String reference : new String[] {"all_app_music", "all_app_music_second"}) {
                java.util.List<AppBean> stock =
                        com.qinggan.launcher.base.allapp.AllAppDataManager.getAllApps(1);
                java.util.Iterator<AppBean> items = stock.iterator();
                while (items.hasNext())
                    if ("com.qinggan.app.music".equals(items.next().getPackageName()))
                        items.remove();
                stock.add(
                        new AppBean(
                                resourceId(fixture, reference),
                                android.R.string.ok,
                                "com.qinggan.app.music"));
                view = bind(fixture, original, view, 0);
                assertTrue(view.getBackground() instanceof LauncherAppsIconDrawable);
                Rect leftVisible = occupied(render(view.getBackground()));
                assertNativeExtent(fixture, view.getBackground());
                assertNotEquals(Color.RED, render(view.getBackground()).getPixel(75, 75));
                bind(fixture, original, view, 1);
                assertTrue(view.getBackground() instanceof LauncherAppsIconDrawable);
                assertNativeExtent(fixture, view.getBackground());
                assertNotEquals(leftVisible, occupied(render(view.getBackground())));
                assertEquals(Color.RED, render(view.getBackground()).getPixel(75, 75));
                bind(fixture, original, view, 0);
                assertNativeExtent(fixture, view.getBackground());
            }
        } finally {
            SkinResourceManager.musicOverride = null;
            fixture.runtime.stop();
        }
    }

    private static void bindBean(
            LauncherAppsOrderPersistenceTest.Fixture fixture, AppBean bean, View icon)
            throws Throwable {
        View item = new View(fixture.application);
        TextView label = new TextView(fixture.application);
        Class<?> holder =
                Class.forName("com.qinggan.launcher.base.adapter.AllAppAdapter$AppViewHolder");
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
        assertNotNull(icon.getBackground());
    }

    private static View nativeView(LauncherAppsOrderPersistenceTest.Fixture fixture) {
        View view = new View(fixture.application);
        view.setLayoutParams(new ViewGroup.LayoutParams(150, 150));
        view.layout(0, 0, 150, 150);
        view.setPadding(2, 3, 4, 5);
        return view;
    }

    private static Drawable resource(
            LauncherAppsOrderPersistenceTest.Fixture fixture, String name) {
        return fixture.application.getResources().getDrawable(resourceId(fixture, name));
    }

    private static int resourceId(LauncherAppsOrderPersistenceTest.Fixture fixture, String name) {
        int id =
                fixture.application
                        .getResources()
                        .getIdentifier(name, "drawable", fixture.application.getPackageName());
        assertTrue("missing fixture resource: " + name, id != 0);
        return id;
    }

    private static final java.util.Map<Drawable, Integer> screens = new java.util.WeakHashMap<>();

    private static void assertNativeExtent(
            LauncherAppsOrderPersistenceTest.Fixture fixture, Drawable actual) {
        boolean color =
                Integer.valueOf(1).equals(screens.get(actual))
                        || "simple".equals(com.qinggan.theme.ThemeManager.title);
        Bitmap reference = render(resource(fixture, color ? "ic_app_cloudapp" : "folder_hotseat"));
        Rect expected = occupied(color ? nativeColorCore(reference) : reference);
        Rect observed = occupied(render(actual));
        assertEquals(
                Math.max(expected.width(), expected.height()),
                Math.max(observed.width(), observed.height()),
                1);
        assertEquals(expected.exactCenterX(), observed.exactCenterX(), 1);
        assertEquals(expected.exactCenterY(), observed.exactCenterY(), 1);
    }

    private static void assertStandaloneBounds(
            LauncherAppsOrderPersistenceTest.Fixture fixture, Drawable actual) {
        Bitmap pixels = render(actual);
        Rect observed = occupied(nativeColorCore(pixels));
        assertFalse(observed.isEmpty());
        assertTrue(
                "frameless standalone envelope: " + observed,
                observed.width() <= 149 && observed.height() <= 149);
        assertEquals(pixels.getWidth() / 2f, observed.exactCenterX(), 1);
        assertTrue("native Music clearance: " + observed,
                observed.bottom <= Math.round(pixels.getHeight() * 136f / 150f));
        assertTrue(observed.exactCenterY() <= pixels.getHeight() / 2f + 1);
    }

    private static Bitmap nativeColorCore(Bitmap reference) {
        int[] count = new int[256];
        for (int y = 0; y < reference.getHeight(); y++)
            for (int x = 0; x < reference.getWidth(); x++)
                count[Color.alpha(reference.getPixel(x, y))]++;
        int mode = 1;
        for (int alpha = 2; alpha < 256; alpha++) if (count[alpha] > count[mode]) mode = alpha;
        int threshold = (mode + 3) / 4;
        Bitmap core = reference.copy(Bitmap.Config.ARGB_8888, true);
        for (int y = 0; y < core.getHeight(); y++)
            for (int x = 0; x < core.getWidth(); x++)
                if (Color.alpha(core.getPixel(x, y)) < threshold) core.setPixel(x, y, 0);
        return core;
    }

    /** Fits untouched source pixels independently of the production recolor path. */
    private static Bitmap fitRaw(Bitmap raw, Bitmap music) {
        Rect source = occupied(raw), target = visibleReference(music);
        float scale =
                (float) Math.max(target.width(), target.height())
                        / Math.max(source.width(), source.height());
        Bitmap fitted =
                Bitmap.createBitmap(raw.getWidth(), raw.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(fitted);
        float extent = Math.max(target.width(), target.height());
        canvas.clipRect(
                target.exactCenterX() - extent / 2,
                target.exactCenterY() - extent / 2,
                target.exactCenterX() + extent / 2,
                target.exactCenterY() + extent / 2);
        canvas.translate(
                target.exactCenterX() - scale * source.exactCenterX(),
                target.exactCenterY() - scale * source.exactCenterY());
        canvas.scale(scale, scale);
        canvas.drawBitmap(raw, 0, 0, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        return fitted;
    }

    private static Bitmap render(Drawable drawable) {
        Rect bounds = new Rect(drawable.getBounds());
        Bitmap bitmap = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, 150, 150);
        drawable.draw(new Canvas(bitmap));
        drawable.setBounds(bounds);
        return bitmap;
    }

    private static Rect visibleReference(Bitmap bitmap) {
        int maximum = 0;
        for (int y = 0; y < bitmap.getHeight(); y++)
            for (int x = 0; x < bitmap.getWidth(); x++)
                maximum = Math.max(maximum, Color.alpha(bitmap.getPixel(x, y)));
        Bitmap body = bitmap.copy(Bitmap.Config.ARGB_8888, true);
        for (int y = 0; y < body.getHeight(); y++)
            for (int x = 0; x < body.getWidth(); x++)
                if (4 * Color.alpha(body.getPixel(x, y)) < maximum)
                    body.setPixel(x, y, Color.TRANSPARENT);
        Rect result = occupied(body);
        body.recycle();
        return result;
    }

    private static Rect occupied(Bitmap bitmap) {
        Rect bounds = new Rect(bitmap.getWidth(), bitmap.getHeight(), 0, 0);
        for (int y = 0; y < bitmap.getHeight(); y++)
            for (int x = 0; x < bitmap.getWidth(); x++) {
                if (Color.alpha(bitmap.getPixel(x, y)) == 0) continue;
                bounds.left = Math.min(bounds.left, x);
                bounds.top = Math.min(bounds.top, y);
                bounds.right = Math.max(bounds.right, x + 1);
                bounds.bottom = Math.max(bounds.bottom, y + 1);
            }
        return bounds;
    }
}
