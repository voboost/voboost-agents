package ru.voboost.agents.launcher.apps;
import static org.junit.Assert.*;
import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ColorDrawable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,shadows=LauncherAppsConfiguredIconSourceTest.Packages.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LauncherAppsConfiguredIconSourceTest {
    static final String PKG="configured.delayed.icon";
    static final int ICON=0x7f0a4321, INTENTIONAL_DEFAULT=0x7f0a4322;
    @Test public void android9ConfiguredResourceNullFallsBackButResourceZeroIsLegitimateDefault() throws Throwable {
        Application app=RuntimeEnvironment.getApplication();install(app,ICON);
        PackageManager pm=app.getPackageManager();ApplicationInfo info=pm.getApplicationInfo(PKG,0);
        assertNull("configured resource not available",pm.getDrawable(PKG,ICON,info));
        assertNotNull("framework loadIcon falls back to opaque default",pm.getApplicationIcon(PKG));
        Packages.ready=true;assertNotNull(pm.getDrawable(PKG,ICON,info));
        assertTrue(LauncherAppsPackageIconReadinessTest.raster(pm.getApplicationIcon(PKG)).sameAs(LauncherAppsPackageIconReadinessTest.raster(pm.getDrawable(PKG,ICON,info))));
        install(app,0);assertNotNull(pm.getApplicationIcon(PKG));
        LauncherAppsIconCatalog icons=LauncherAppsIconCatalog.prepare(app,LauncherAppsPackageIconReadinessTest.install(app,"legitimate.no.icon"),LauncherAppsPackageIconReadinessTest.plans(app),LauncherAppsIconCache.memoryOnly(),()->true);
        assertTrue("no configured resource retains platform default",icons.ready("legitimate.no.icon",0));
    }
    @Test public void configuredResourceAppearsWithoutBroadcastAndCannotFreezeFallback() throws Throwable {
        Application app=RuntimeEnvironment.getApplication();LauncherAppsInstalledAppCatalog catalog=install(app,ICON);
        LauncherAppsIconRenderPlan[] plans=LauncherAppsPackageIconReadinessTest.plans(app);
        LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();AtomicReference<LauncherAppsIconCatalog> result=new AtomicReference<>();
        Thread worker=new Thread(()->result.set(LauncherAppsIconCatalog.prepare(app,catalog,plans,cache,()->true)));
        worker.start();assertTrue(Packages.missing.await(2,TimeUnit.SECONDS));Thread.sleep(150);Packages.ready=true;
        worker.join(3000);assertFalse(worker.isAlive());
        LauncherAppsIconCache clean=LauncherAppsIconCache.memoryOnly();LauncherAppsIconCatalog expected=LauncherAppsIconCatalog.prepare(app,catalog,plans,clean,()->true);
        for(int screen=0;screen<2;screen++)assertTrue("configured delayed artwork replaces fallback on screen "+screen,LauncherAppsPackageIconReadinessTest.raster(result.get().drawable(app,PKG,screen)).sameAs(LauncherAppsPackageIconReadinessTest.raster(expected.drawable(app,PKG,screen))));
        cache.close();clean.close();
    }
    @Test public void configuredIntentionalPlatformDefaultRemainsValidAndUsesUserBadging() throws Throwable {
        Application app=RuntimeEnvironment.getApplication();LauncherAppsInstalledAppCatalog catalog=install(app,INTENTIONAL_DEFAULT);
        Packages.badges=0;Packages.badgedUser=null;
        LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();
        LauncherAppsIconCatalog icons=LauncherAppsIconCatalog.prepare(app,catalog,LauncherAppsPackageIconReadinessTest.plans(app),cache,()->true);
        assertTrue(icons.ready(PKG,0));assertTrue(icons.ready(PKG,1));
        assertTrue("configured resource retains PackageManager user badge path",Packages.badges>0);
        assertEquals(android.os.Process.myUserHandle(),Packages.badgedUser);cache.close();
    }
    static LauncherAppsInstalledAppCatalog install(Application app,int icon) throws Exception {
        LauncherAppsInstalledAppCatalog catalog=LauncherAppsPackageIconReadinessTest.install(app,PKG);
        android.content.pm.PackageInfo info=app.getPackageManager().getPackageInfo(PKG,0);info.applicationInfo.icon=icon;
        LauncherAppsPackageIconReadinessTest.activity(info);Shadows.shadowOf(app.getPackageManager()).installPackage(info);Packages.ready=false;Packages.missing=new CountDownLatch(1);return catalog;
    }
    @Implements(className="android.app.ApplicationPackageManager",isInAndroidSdk=false)
    public static class Packages extends org.robolectric.shadows.ShadowApplicationPackageManager {
        @RealObject PackageManager real;
        static volatile boolean ready;
        static volatile int badges;static volatile android.os.UserHandle badgedUser;
        static volatile CountDownLatch missing=new CountDownLatch(1);
        @Implementation protected Drawable getApplicationIcon(String pkg) throws PackageManager.NameNotFoundException {
            // Exercise Android 9 ApplicationInfo.loadIcon -> loadUnbadgedItemIcon fallback.
            return getApplicationInfo(pkg,0).loadIcon(real);
        }
        @Implementation protected Drawable getDrawable(String pkg,int id,ApplicationInfo info) {
            if(PKG.equals(pkg)&&id==INTENTIONAL_DEFAULT)return getDefaultActivityIcon();
            if(PKG.equals(pkg)&&id==ICON) {
                if(!ready){missing.countDown();return null;}
                return new ColorDrawable(Color.BLUE);
            }
            return super.getDrawable(pkg,id,info);
        }
        @Implementation protected Drawable getUserBadgedIcon(Drawable icon,android.os.UserHandle user) {
            badges++;badgedUser=user;return super.getUserBadgedIcon(icon,user);
        }
    }
}
