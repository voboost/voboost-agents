package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import java.util.Collections;
import java.util.Locale;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowApplicationPackageManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = LauncherAppsMixedIconSourceTest.Packages.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsMixedIconSourceTest {
    @Test
    public void liveColorCannotDiscardValidatedAuthoredMetal() throws Throwable {
        scenario(false);
    }

    @Test
    public void cancelledColorPreparationCannotPublishPartialMetalOrDynamicFallback()
            throws Throwable {
        scenario(true);
    }

    private void scenario(boolean cancel) throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        LauncherAppsIconCache cache = LauncherAppsIconCache.memoryOnly();
        try {
            Resources resources = fixture.application.getResources();
            int icon =
                    resources.getIdentifier(
                            "adaptive_monochrome_black_fixture",
                            "drawable",
                            fixture.application.getPackageName());
            assertNotEquals(0, icon);
            PackageInfo info = new PackageInfo();
            info.packageName = "mixed.icon.fixture";
            info.applicationInfo = new ApplicationInfo();
            info.applicationInfo.packageName = info.packageName;
            info.applicationInfo.sourceDir = "fixture.apk";
            info.applicationInfo.icon = icon;
            LauncherAppsPackageIconReadinessTest.activity(info);
            Shadows.shadowOf(fixture.application.getPackageManager()).installPackage(info);
            StateListDrawable selector = new StateListDrawable();
            selector.addState(
                    new int[] {android.R.attr.state_pressed}, new ColorDrawable(Color.GREEN));
            selector.addState(new int[0], new ColorDrawable(Color.RED));
            Packages.original = selector;
            Packages.cancelOnLoad = cancel;
            Packages.cancelled = false;
            LauncherAppsIconRenderPlan metal =
                    LauncherAppsFramelessIconTest.plan(
                            resources, LauncherAppsFramelessIconTest.material(false), true);
            LauncherAppsIconRenderPlan color =
                    LauncherAppsFramelessIconTest.plan(
                            resources, LauncherAppsFramelessIconTest.material(false), false);
            LauncherAppsInstalledAppDescriptor descriptor =
                    new LauncherAppsInstalledAppDescriptor(
                            info.packageName, info.packageName + "/.Main", "Mixed", 1);
            LauncherAppsIconCatalog catalog =
                    LauncherAppsIconCatalog.prepare(
                            fixture.application,
                            LauncherAppsInstalledAppCatalog.create(
                                    1, Collections.singletonList(descriptor), Locale.ROOT),
                            new LauncherAppsIconRenderPlan[] {metal, color},
                            cache,
                            new LauncherAppsIconCache.Publication() {
                                @Override
                                public boolean current() {
                                    return !Packages.cancelled;
                                }
                            });
            if (cancel) {
                assertTrue(Packages.cancelled);
                assertFalse(catalog.ready(info.packageName, 0));
                assertFalse(catalog.ready(info.packageName, 1));
                assertNull(catalog.drawable(fixture.application, info.packageName, 0));
                assertNull(catalog.drawable(fixture.application, info.packageName, 1));
                return;
            }
            assertTrue(catalog.ready(info.packageName, 0));
            assertTrue(catalog.ready(info.packageName, 1));
            Drawable left = catalog.drawable(fixture.application, info.packageName, 0);
            assertTrue(
                    "static author-separated metal must survive a dynamic colored resource",
                    left instanceof LauncherAppsIconRenderPlan.Prepared);
            Bitmap expected =
                    metal.prepare(
                                    LauncherAppsIconCache.memoryOnly(),
                                    "expected-metal",
                                    LauncherAppsIconCatalog.createMetalSource(
                                            fixture.application,
                                            info.applicationInfo,
                                            icon,
                                            info.packageName,
                                            metal,
                                            new LauncherAppsIconRenderPlan.Source() {
                                                @Override
                                                public Bitmap load() {
                                                    throw new AssertionError(
                                                            "authored source must not reload full"
                                                                    + " icon");
                                                }
                                            }),
                                    LauncherAppsFramelessIconTest.publication())
                            .getBitmap();
            assertTrue(expected.sameAs(((LauncherAppsIconRenderPlan.Prepared) left).getBitmap()));
            Drawable right = catalog.drawable(fixture.application, info.packageName, 1);
            assertFalse(right instanceof LauncherAppsIconRenderPlan.Prepared);
            Bitmap before = draw(right);
            right.setState(new int[] {android.R.attr.state_pressed});
            Bitmap after = draw(right);
            assertFalse("selector remains live", before.sameAs(after));
            assertTrue(
                    "independent binding retains its own default state",
                    before.sameAs(
                            draw(catalog.drawable(fixture.application, info.packageName, 1))));
            assertTrue(
                    "right state changes never mutate prepared left",
                    expected.sameAs(
                            ((LauncherAppsIconRenderPlan.Prepared)
                                            catalog.drawable(
                                                    fixture.application, info.packageName, 0))
                                    .getBitmap()));
        } finally {
            Packages.original = null;
            Packages.cancelOnLoad = false;
            Packages.cancelled = false;
            cache.close();
            fixture.runtime.stop();
        }
    }

    private static Bitmap draw(Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, 24, 24);
        drawable.draw(new android.graphics.Canvas(bitmap));
        return bitmap;
    }

    @Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
    public static final class Packages extends ShadowApplicationPackageManager {
        static Drawable original;
        static boolean cancelOnLoad, cancelled;

        @Implementation
        protected Resources getResourcesForApplication(ApplicationInfo info) {
            return RuntimeEnvironment.getApplication().getResources();
        }

        @Implementation
        protected Drawable getDrawable(String pkg, int id, ApplicationInfo info) {
            if (cancelOnLoad) cancelled = true;
            return original;
        }

        @Implementation
        protected Drawable getUserBadgedIcon(Drawable icon, android.os.UserHandle user) {
            return icon;
        }
    }
}
