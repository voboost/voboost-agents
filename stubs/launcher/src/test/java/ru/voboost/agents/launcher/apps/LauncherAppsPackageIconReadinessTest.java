package ru.voboost.agents.launcher.apps;
import static org.junit.Assert.*;
import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,shadows=LauncherAppsPackageIconReadinessTest.LogShadow.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LauncherAppsPackageIconReadinessTest {
    @Test public void delayedPackagePixelsBecomeReadyInOriginalScanWithoutAnotherBroadcast() throws Throwable {
        Application app=RuntimeEnvironment.getApplication();String pkg="late.package.icon";
        LauncherAppsInstalledAppCatalog catalog=install(app,pkg);
        Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(pkg,new ColorDrawable(Color.TRANSPARENT));
        LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();
        AtomicReference<LauncherAppsIconCatalog> result=new AtomicReference<>();LauncherAppsIconRenderPlan[] plans=plans(app);
        Thread worker=new Thread(()->result.set(LauncherAppsIconCatalog.prepare(app,catalog,plans,cache,()->true)));
        LogShadow.failed=new java.util.concurrent.CountDownLatch(1);worker.start();assertTrue(LogShadow.failed.await(2,java.util.concurrent.TimeUnit.SECONDS));Thread.sleep(150);
        Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(pkg,new ColorDrawable(Color.RED));
        worker.join(3000);assertFalse(worker.isAlive());
        assertTrue("original scan must recover delayed package pixels",result.get().ready(pkg,0));
        assertTrue(result.get().ready(pkg,1));cache.close();
    }
    @Test public void cancellationCannotPublish() throws Throwable {
        Application app=RuntimeEnvironment.getApplication();String pkg="cancel.package.icon";
        LauncherAppsInstalledAppCatalog catalog=install(app,pkg);
        Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(pkg,new ColorDrawable(Color.TRANSPARENT));
        LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();AtomicBoolean current=new AtomicBoolean(true);
        AtomicReference<LauncherAppsIconCatalog> result=new AtomicReference<>();LauncherAppsIconRenderPlan[] plans=plans(app);
        Thread worker=new Thread(()->result.set(LauncherAppsIconCatalog.prepare(app,catalog,plans,cache,current::get)));
        LogShadow.failed=new java.util.concurrent.CountDownLatch(1);worker.start();assertTrue(LogShadow.failed.await(2,java.util.concurrent.TimeUnit.SECONDS));Thread.sleep(150);current.set(false);worker.interrupt();worker.join(3000);
        assertFalse(worker.isAlive());assertFalse(result.get().ready(pkg,0));cache.close();
    }
    @Test public void packageManagerDefaultThenRealWithSameIdentityIsCurrentlyStaleCacheHit() throws Throwable {
        Application app=RuntimeEnvironment.getApplication();String pkg="same.key.icon";
        LauncherAppsInstalledAppCatalog catalog=install(app,pkg);LauncherAppsIconRenderPlan[] plans=plans(app);
        LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();
        Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(pkg,app.getPackageManager().getDefaultActivityIcon());
        LauncherAppsIconCatalog first=LauncherAppsIconCatalog.prepare(app,catalog,plans,cache,()->true);
        Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(pkg,new ColorDrawable(Color.BLUE));
        LauncherAppsIconCatalog second=LauncherAppsIconCatalog.prepare(app,catalog,plans,cache,()->true);
        assertTrue("default source remains cached under unchanged package identity",raster(first.drawable(app,pkg,1)).sameAs(raster(second.drawable(app,pkg,1))));cache.close();
    }
    @Test public void permanentlyBlankSourceHasBoundedWorkerRetryAndNoMainThreadDelay() throws Throwable {
        Application app=RuntimeEnvironment.getApplication();String pkg="never.ready.icon";
        LauncherAppsInstalledAppCatalog catalog=install(app,pkg);LauncherAppsIconRenderPlan[] plans=plans(app);
        Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(pkg,new ColorDrawable(Color.TRANSPARENT));
        LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();AtomicReference<LauncherAppsIconCatalog> result=new AtomicReference<>();
        Thread worker=new Thread(()->result.set(LauncherAppsIconCatalog.prepare(app,catalog,plans,cache,()->true)));
        worker.start();worker.join(3000);assertFalse("bounded worker retry",worker.isAlive());assertFalse(result.get().ready(pkg,0));
        long started=System.nanoTime();assertFalse(LauncherAppsIconCatalog.prepare(app,catalog,plans,cache,()->true).ready(pkg,0));
        assertTrue("main thread never waits for source",System.nanoTime()-started<java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(500));cache.close();
    }
    @org.robolectric.annotation.Implements(value=ru.voboost.agents.AgentLog.class,isInAndroidSdk=false)
    public static class LogShadow {
        static volatile java.util.concurrent.CountDownLatch failed=new java.util.concurrent.CountDownLatch(0);
        @org.robolectric.annotation.Implementation protected static void log(long time,int level,String source,String message) {
            if(message.contains("package-failed"))failed.countDown();
        }
    }
    @Test public void packageChangedRefreshesBothScreenPixelsWithUnchangedIdentity() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture=new LauncherAppsOrderPersistenceTest.Fixture();
        try {
            Application app=fixture.application;String pkg="changed.same.key.icon",other="unaffected.icon";
            LauncherAppsInstalledAppCatalog one=install(app,pkg),two=install(app,other);
            LauncherAppsInstalledAppCatalog catalog=LauncherAppsInstalledAppCatalog.create(2,java.util.Arrays.asList(one.ordered().get(0),two.ordered().get(0)),Locale.ROOT);
            LauncherAppsIconRenderPlan[] plans=plans(app);
            Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(other,new ColorDrawable(Color.GREEN));
            java.io.File foreign=new java.io.File(new java.io.File(app.getCacheDir(),"icons"),"oem-foreign.txt");foreign.getParentFile().mkdirs();java.nio.file.Files.write(foreign.toPath(),new byte[]{7,8});
            Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(pkg,new ColorDrawable(Color.RED));
            fixture.runtime.prepareCatalogIcons(catalog,plans,()->true);
            java.lang.reflect.Field pending=LauncherAppsRuntime.class.getDeclaredField("pendingIcons");pending.setAccessible(true);
            LauncherAppsIconCatalog first=(LauncherAppsIconCatalog)pending.get(fixture.runtime);
            Shadows.shadowOf(app.getPackageManager()).setApplicationIcon(pkg,new ColorDrawable(Color.BLUE));
            app.sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_PACKAGE_CHANGED,android.net.Uri.parse("package:"+pkg)));
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            Thread worker=new Thread(()->fixture.runtime.prepareCatalogIcons(catalog,plans,()->true));worker.start();worker.join(3000);assertFalse(worker.isAlive());
            LauncherAppsIconCatalog next=(LauncherAppsIconCatalog)pending.get(fixture.runtime);
            for(int screen=0;screen<2;screen++) {
                LauncherAppsIconRenderPlan.Prepared before=(LauncherAppsIconRenderPlan.Prepared)first.drawable(app,pkg,screen);
                LauncherAppsIconRenderPlan.Prepared after=(LauncherAppsIconRenderPlan.Prepared)next.drawable(app,pkg,screen);
                assertEquals("metadata identity unchanged",before.cacheKey,after.cacheKey);
                assertFalse("PACKAGE_CHANGED must refresh screen "+screen,raster(before).sameAs(raster(after)));
                assertEquals("identical colored variants regenerate once, then share",screen==0?"render":"memory",after.cacheSource);
                LauncherAppsIconRenderPlan.Prepared shared=(LauncherAppsIconRenderPlan.Prepared)next.drawable(app,pkg,1-screen);
                assertEquals("same color geometry shares one key",after.cacheKey,shared.cacheKey);
                assertTrue("both screens receive the refreshed pixels",raster(after).sameAs(raster(shared)));
                LauncherAppsIconRenderPlan.Prepared untouched=(LauncherAppsIconRenderPlan.Prepared)next.drawable(app,other,screen);
                assertEquals("unrelated package remains warm", "memory", untouched.cacheSource);
            }
            assertArrayEquals(new byte[]{7,8},java.nio.file.Files.readAllBytes(foreign.toPath()));
        } finally {fixture.runtime.stop();}
    }
    static LauncherAppsInstalledAppCatalog install(Application app,String pkg) {
        PackageInfo info=new PackageInfo();info.packageName=pkg;info.lastUpdateTime=42;info.versionCode=1;
        info.applicationInfo=new ApplicationInfo();info.applicationInfo.packageName=pkg;info.applicationInfo.sourceDir="fixture.apk";
        android.content.pm.ActivityInfo activity=new android.content.pm.ActivityInfo();activity.packageName=pkg;activity.name=pkg+".Main";activity.applicationInfo=info.applicationInfo;info.activities=new android.content.pm.ActivityInfo[]{activity};
        Shadows.shadowOf(app.getPackageManager()).installPackage(info);
        return LauncherAppsInstalledAppCatalog.create(2,Collections.singletonList(new LauncherAppsInstalledAppDescriptor(pkg,pkg+"/.Main",pkg,42)),Locale.ROOT);
    }
    static void activity(PackageInfo info) {
        android.content.pm.ActivityInfo activity=new android.content.pm.ActivityInfo();activity.packageName=info.packageName;activity.name=info.packageName+".Main";activity.applicationInfo=info.applicationInfo;info.activities=new android.content.pm.ActivityInfo[]{activity};
    }
    static LauncherAppsIconRenderPlan[] plans(Application app) {
        Bitmap ref=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);ref.eraseColor(Color.WHITE);
        return new LauncherAppsIconRenderPlan[]{new LauncherAppsIconRenderPlan(app.getResources(),ref,null,null,null,32,32,false,"theme","density"),new LauncherAppsIconRenderPlan(app.getResources(),ref,null,null,null,32,32,false,"theme-right","density")};
    }
    static Bitmap raster(Drawable drawable) {Bitmap out=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);drawable.setBounds(0,0,32,32);drawable.draw(new Canvas(out));return out;}
}
