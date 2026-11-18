package ru.voboost.agents.launcher.apps;
import static org.junit.Assert.*;
import android.app.Application;
import android.content.ComponentName;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.drawable.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,shadows=LauncherAppsActivityIconTest.Packages.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LauncherAppsActivityIconTest {
 static final String PKG="activity.icon.package";
 static final int ACTIVITY=0x7f123401, APP=0x7f123402, OTHER=0x7f123403;
 @Test public void activityOnlyIconUsesAndroid9OverrideAndBadge() throws Throwable {
  Application app=RuntimeEnvironment.getApplication(); LauncherAppsInstalledAppCatalog catalog=install(app,ACTIVITY,0);
  Drawable expected=app.getPackageManager().getActivityInfo(new ComponentName(PKG,PKG+".Main"),0).loadIcon(app.getPackageManager());
  assertEquals("framework activity icon",Color.BLUE,((ColorDrawable)expected).getColor());
  Packages.badges=0;LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();
  LauncherAppsIconCatalog actual=LauncherAppsIconCatalog.prepare(app,catalog,LauncherAppsPackageIconReadinessTest.plans(app),cache,()->true);
  assertTrue(actual.ready(PKG,0));assertTrue("selected activity artwork",LauncherAppsPackageIconReadinessTest.raster(actual.drawable(app,PKG,0)).getPixel(16,16)==Color.BLUE);
  assertTrue(Packages.badges>0);assertEquals(android.os.Process.myUserHandle(),Packages.user);cache.close();
 }
 @Test public void activityResourceChangeInvalidatesCacheAndZeroFallsBackToApplication() throws Throwable {
  Application app=RuntimeEnvironment.getApplication();LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();LauncherAppsIconRenderPlan[] plans=LauncherAppsPackageIconReadinessTest.plans(app);
  LauncherAppsIconCatalog first=LauncherAppsIconCatalog.prepare(app,install(app,ACTIVITY,APP),plans,cache,()->true);
  LauncherAppsIconCatalog second=LauncherAppsIconCatalog.prepare(app,install(app,OTHER,APP),plans,cache,()->true);
  LauncherAppsIconRenderPlan.Prepared a=(LauncherAppsIconRenderPlan.Prepared)first.drawable(app,PKG,0),b=(LauncherAppsIconRenderPlan.Prepared)second.drawable(app,PKG,0);
  assertNotEquals("selected resource participates in key",a.cacheKey,b.cacheKey);
  assertEquals(Color.GREEN,LauncherAppsPackageIconReadinessTest.raster(b).getPixel(16,16));
  LauncherAppsIconCatalog fallback=LauncherAppsIconCatalog.prepare(app,install(app,0,APP),plans,cache,()->true);
  assertEquals(Color.RED,LauncherAppsPackageIconReadinessTest.raster(fallback.drawable(app,PKG,0)).getPixel(16,16));
  LauncherAppsIconCatalog zero=LauncherAppsIconCatalog.prepare(app,install(app,0,0),plans,cache,()->true);assertTrue("true zero platform default",zero.ready(PKG,0));cache.close();
 }
 @Test public void unavailableSelectedActivityNeverPublishesApplicationFallback() throws Throwable {
  Application app=RuntimeEnvironment.getApplication();LauncherAppsInstalledAppCatalog catalog=install(app,ACTIVITY,APP);
  Shadows.shadowOf(app.getPackageManager()).removeActivity(new ComponentName(PKG,PKG+".Main"));
  LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();
  LauncherAppsIconCatalog icons=LauncherAppsIconCatalog.prepare(app,catalog,LauncherAppsPackageIconReadinessTest.plans(app),cache,()->true);
  assertFalse("known component missing cannot become application icon",icons.ready(PKG,0));cache.close();
 }
 @Test public void identicalResourceNumberWithChangedOwnerChangesIdentity() throws Throwable {
  Application app=RuntimeEnvironment.getApplication();LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();LauncherAppsIconRenderPlan[] plans=LauncherAppsPackageIconReadinessTest.plans(app);
  LauncherAppsIconCatalog first=LauncherAppsIconCatalog.prepare(app,install(app,APP,APP),plans,cache,()->true);
  LauncherAppsIconCatalog second=LauncherAppsIconCatalog.prepare(app,install(app,0,APP),plans,cache,()->true);
  for(int screen=0;screen<2;screen++)assertNotEquals(((LauncherAppsIconRenderPlan.Prepared)first.drawable(app,PKG,screen)).cacheKey,((LauncherAppsIconRenderPlan.Prepared)second.drawable(app,PKG,screen)).cacheKey);cache.close();
 }
 @Test public void noncopyableActivityIconReloadKeepsSelectedSourceAndBadge() throws Throwable {
  Application app=RuntimeEnvironment.getApplication();LauncherAppsInstalledAppCatalog catalog=install(app,ACTIVITY,APP);
  Packages.dynamic=true;Packages.draws=0;Packages.loads=0;Packages.badges=0;
  LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();
  try {
   LauncherAppsIconCatalog icons=LauncherAppsIconCatalog.prepare(app,catalog,LauncherAppsPackageIconReadinessTest.plans(app),cache,()->true);
   assertTrue(icons.ready(PKG,1));assertEquals("noncopyable source not rendered by worker",0,Packages.draws);int before=Packages.loads;
   assertEquals(Color.BLUE,LauncherAppsPackageIconReadinessTest.raster(icons.drawable(app,PKG,1)).getPixel(16,16));
   assertTrue("bind reloads exact activity resource",Packages.loads>before);assertTrue(Packages.badges>=2);
  } finally {Packages.dynamic=false;cache.close();}
 }
 static LauncherAppsInstalledAppCatalog install(Application app,int activityIcon,int appIcon) throws Exception {
  LauncherAppsInstalledAppCatalog catalog=LauncherAppsPackageIconReadinessTest.install(app,PKG);
  PackageInfo info=app.getPackageManager().getPackageInfo(PKG,0);info.applicationInfo.icon=appIcon;
  ActivityInfo activity=new ActivityInfo();activity.packageName=PKG;activity.name=PKG+".Main";activity.applicationInfo=info.applicationInfo;activity.icon=activityIcon;info.activities=new ActivityInfo[]{activity};Shadows.shadowOf(app.getPackageManager()).installPackage(info);return catalog;
 }
 @Implements(className="android.app.ApplicationPackageManager",isInAndroidSdk=false)
 public static class Packages extends org.robolectric.shadows.ShadowApplicationPackageManager {
  @RealObject PackageManager real;static int badges,draws,loads;static boolean dynamic;static android.os.UserHandle user;
  @Implementation protected Drawable getApplicationIcon(String pkg) throws PackageManager.NameNotFoundException {return getApplicationInfo(pkg,0).loadIcon(real);}
  @Implementation protected Drawable getDrawable(String pkg,int id,ApplicationInfo info) {if(PKG.equals(pkg)){if(id==ACTIVITY){loads++;if(dynamic)return new Drawable(){public void draw(android.graphics.Canvas canvas){draws++;canvas.drawColor(Color.BLUE);}public void setAlpha(int alpha){}public void setColorFilter(android.graphics.ColorFilter filter){}public int getOpacity(){return android.graphics.PixelFormat.OPAQUE;}};return new ColorDrawable(Color.BLUE);}if(id==APP)return new ColorDrawable(Color.RED);if(id==OTHER)return new ColorDrawable(Color.GREEN);}return super.getDrawable(pkg,id,info);}
  @Implementation protected Drawable getUserBadgedIcon(Drawable icon,android.os.UserHandle target) {badges++;user=target;return super.getUserBadgedIcon(icon,target);}
 }
}
