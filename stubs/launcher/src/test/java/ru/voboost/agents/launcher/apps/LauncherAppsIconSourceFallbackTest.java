package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicInteger;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowApplicationPackageManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,shadows=LauncherAppsIconSourceFallbackTest.Packages.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsIconSourceFallbackTest {
    @Test public void badgeResourceExceptionClearsAuthoredStateBeforeOriginalLoader() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture=new LauncherAppsOrderPersistenceTest.Fixture();
        LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();
        try {
            Resources resources=fixture.application.getResources();
            int icon=resources.getIdentifier("adaptive_monochrome_black_fixture","drawable","com.qinggan.app.launcher");
            Bitmap original=LauncherAppsFramelessIconTest.gradient();
            AtomicInteger loads=new AtomicInteger();
            LauncherAppsIconRenderPlan plan=LauncherAppsFramelessIconTest.plan(resources,LauncherAppsFramelessIconTest.material(false),true);
            LauncherAppsIconRenderPlan.Source source=LauncherAppsIconCatalog.createMetalSource(
                    fixture.application,fixture.application.getApplicationInfo(),icon,fixture.application.getPackageName(),plan,
                    new LauncherAppsIconRenderPlan.Source(){@Override public Bitmap load(){loads.incrementAndGet();return original;}});
            Packages.fail=true;
            assertSame(original,source.load());
            assertFalse("a failed badge cannot label the original full icon authored coverage",source.authoredCoverage());
            assertEquals(1,loads.get());assertTrue(source.retainedBackground());
            LauncherAppsIconRenderPlan.Prepared result=plan.prepare(cache,"badged-full-original",source,LauncherAppsFramelessIconTest.publication());
            assertEquals("opaque original keeps the fallback frame",255,Color.alpha(result.getBitmap().getPixel(0,0)));
            Packages.fail=false;
            Bitmap selected=source.load();assertTrue(source.authoredCoverage());assertFalse(source.retainedBackground());selected.recycle();
            Packages.fail=true;
            assertSame(original,source.load());
            assertFalse("a later failure also clears the prior successful authored state",source.authoredCoverage());
        } finally {Packages.fail=false;cache.close();fixture.runtime.stop();}
    }

    @Test public void failedAdaptiveExtractionCannotTreatPlatformMaskAsRemovedBackground() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture=new LauncherAppsOrderPersistenceTest.Fixture();
        LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();
        try {
            Resources resources=fixture.application.getResources();
            int icon=resources.getIdentifier("adaptive_authored_gradient_fixture","drawable","com.qinggan.app.launcher");
            assertNull("inner gradient has no validated monochrome/foreground",LauncherAppsIconResolution.select(resources,icon).pixels);
            LauncherAppsIconRenderPlan plan=LauncherAppsFramelessIconTest.plan(resources,LauncherAppsFramelessIconTest.material(false),true);
            Bitmap full=plan.sourcePixels(resources.getDrawable(icon));
            final Bitmap original=Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas=new android.graphics.Canvas(original);
            android.graphics.Path mask=new android.graphics.Path();
            mask.addCircle(12,12,11.5f,android.graphics.Path.Direction.CW);
            canvas.clipPath(mask);canvas.drawBitmap(full,0,0,null);
            // OEM adaptive masks can be circular; this alpha is not background separation.

            assertEquals("Android adaptive mask creates corner transparency despite retained inner background",0,Color.alpha(original.getPixel(0,0)));
            LauncherAppsIconRenderPlan.Source source=LauncherAppsIconCatalog.createMetalSource(
                    fixture.application,fixture.application.getApplicationInfo(),icon,fixture.application.getPackageName(),plan,
                    new LauncherAppsIconRenderPlan.Source(){@Override public Bitmap load(){return original;}});
            LauncherAppsIconRenderPlan.Prepared result=plan.prepare(cache,"retained-adaptive-platform-mask",source,LauncherAppsFramelessIconTest.publication());
            assertFalse(source.authoredCoverage());assertTrue(source.retainedBackground());
            assertEquals("platform alpha must not remove the retained-background frame",255,Color.alpha(result.getBitmap().getPixel(0,0)));
        } finally {Packages.fail=false;cache.close();fixture.runtime.stop();}
    }

    @Implements(className="android.app.ApplicationPackageManager",isInAndroidSdk=false)
    public static final class Packages extends ShadowApplicationPackageManager {
        static boolean fail;
        @Implementation protected Resources getResourcesForApplication(android.content.pm.ApplicationInfo info) {
            return RuntimeEnvironment.getApplication().getResources();
        }
        @Implementation protected Drawable getUserBadgedIcon(Drawable icon,android.os.UserHandle user) {
            if(fail)throw new Resources.NotFoundException("badge resource fixture");
            return icon;
        }
    }
}
