package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPackageManager;

import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;

/**
 * MODERN binder/click lanes of the launcher runtime: after a ready projection
 * that owns one installed package, the captured OEM load-and-bind hooks must
 * materialize the managed bean, bind it through the real RecyclerView holder
 * fields, and short-circuit the OEM click through the reflective launcher.
 */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public final class LauncherAppsBindClickTest {

    @org.junit.After
    public void resetRenderingStockFixture() {
        com.qinggan.launcher.base.utils.AppUtils.renderingStockResources = null;
    }

    @Test
    public void managedAppBindsThroughTheCapturedHolderAndClickShortCircuitsTheOemBar()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        com.qinggan.launcher.base.utils.AppUtils.renderingStockResources =
                new int[] {
                    application
                            .getResources()
                            .getIdentifier(
                                    "folder_hotseat", "drawable", application.getPackageName()),
                    application
                            .getResources()
                            .getIdentifier(
                                    "ic_app_cloudapp_main",
                                    "drawable",
                                    application.getPackageName())
                };
        installManagedPackage(
                Shadows.shadowOf(application.getPackageManager()), "managed.app", "Managed");

        final SharedPreferences oem = application.getSharedPreferences("launcher-oem-bind", 0);
        oem.edit().clear().commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(oem);
        seedStockScreen(0, "stock.bind.main");
        seedStockScreen(1, "stock.bind.second");
        int music =
                application
                        .getResources()
                        .getIdentifier(
                                "all_app_music_second", "drawable", application.getPackageName());
        com.qinggan.launcher.base.allapp.AllAppDataManager.getAllApps(1)
                .add(
                        new com.qinggan.launcher.base.bean.AppBean(
                                music, android.R.string.ok, "com.qinggan.app.music"));

        final AtomicInteger installs = new AtomicInteger();
        final AtomicInteger unhooks = new AtomicInteger();
        final List<Method> hookTargets = new ArrayList<>();
        final List<HookCallback> hookCallbacks = new ArrayList<>();
        final AtomicReference<String> terminal = new AtomicReference<>();

        LauncherAppsAgent agent = new LauncherAppsAgent();
        AgentStartHandle handle =
                agent.startAsync(
                        AgentFixtureContexts.createWithHooks(
                                "launcher",
                                LauncherAppsConfigFixtures.enabled(),
                                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                                application,
                                com.qinggan.launcher.base.allapp.AllAppDataManager.class
                                        .getClassLoader(),
                                "com.qinggan.app.launcher",
                                new AgentFixtureContexts.Hooks() {
                                    @Override
                                    public Method hook(
                                            java.lang.reflect.Member target,
                                            Object callback,
                                            Method callbackMethod) {
                                        installs.incrementAndGet();
                                        hookTargets.add((Method) target);
                                        hookCallbacks.add((HookCallback) callback);
                                        return (Method) target;
                                    }

                                    @Override
                                    public boolean unhook(java.lang.reflect.Member target) {
                                        unhooks.incrementAndGet();
                                        return true;
                                    }
                                }),
                        12L,
                        new AgentReadinessCallback() {
                            @Override
                            public void ready(JSONObject details) {
                                terminal.set("ready");
                            }

                            @Override
                            public void failed(String reason, JSONObject details) {
                                terminal.set("failed:" + reason);
                            }
                        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!"ready".equals(terminal.get()) && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertEquals("ready", terminal.get());

        // The stock screen must show the managed bean that the projection appended.
        // The projection persists the managed order; the managed bean itself is
        // materialized by the OEM load path (loadData -> generateApp), not by
        // reconcile, so the seed list keeps exactly the stock bean.
        assertTrue(
                oem.getString(com.qinggan.launcher.base.utils.ConstUtils.ALL_APPS, "")
                        .contains("managed.app"));
        Object managedBean = generateManagedBean(agent, hookTargets, hookCallbacks);
        assertNotNull("the factory hook must materialize the managed bean", managedBean);

        // Real RecyclerView holder: the runtime resolves the OEM view fields
        // reflectively (itemView/iconView/nameView) and binds through them.
        View item = new View(application);
        View icon = new View(application);
        TextView name = new TextView(application);
        Object holder = newHolder(item, icon, name);
        List<com.qinggan.launcher.base.bean.AppBean> adapterBeans =
                new ArrayList<com.qinggan.launcher.base.bean.AppBean>();
        adapterBeans.add((com.qinggan.launcher.base.bean.AppBean) managedBean);
        com.qinggan.launcher.base.adapter.AllAppAdapter adapter =
                new com.qinggan.launcher.base.adapter.AllAppAdapter(adapterBeans);
        java.lang.reflect.Field adapterBeansField =
                com.qinggan.launcher.base.adapter.AllAppAdapter.class.getDeclaredField("mAppBeans");
        adapterBeansField.setAccessible(true);
        adapterBeansField.set(adapter, adapterBeans);

        Object bindResult =
                invokeCapturedArity(
                        hookTargets,
                        hookCallbacks,
                        "onBindViewHolder",
                        2,
                        new Object[] {adapter, holder, Integer.valueOf(0)});
        assertNull("the managed bind must short-circuit the OEM binder", bindResult);
        assertEquals("Managed", name.getText().toString());
        assertNotNull(icon.getBackground());
        assertEquals(managedBean, item.getTag());
        assertEquals(View.VISIBLE, item.getVisibility());
        assertEquals(View.VISIBLE, icon.getVisibility());
        assertEquals(View.VISIBLE, name.getVisibility());

        // An out-of-range position and a null holder must pass through cleanly.
        try {
            invokeCapturedArity(
                    hookTargets,
                    hookCallbacks,
                    "onBindViewHolder",
                    2,
                    adapter,
                    holder,
                    Integer.valueOf(99));
            fail("the out-of-range OEM original must surface its own failure");
        } catch (IndexOutOfBoundsException passthrough) {
            assertTrue(passthrough.getMessage() != null);
        }

        // Managed click: the OEM bar original must be short-circuited with the
        // exact stock screen id; the reflective launcher receives the launch intent.
        com.qinggan.launcher.base.allapp.AllAppBarView bar =
                new com.qinggan.launcher.base.allapp.AllAppBarView(application);
        setBarScreen(bar, 0);
        com.qinggan.launcher.base.utils.AppLauncher.lastIntent = null;
        com.qinggan.launcher.base.utils.AppLauncher.lastScreenId = -1;
        Object clickResult = invokeCaptured(hookTargets, hookCallbacks, "onClick", bar, item);
        assertNull(clickResult);
        assertNotNull(
                "the managed click must reach the reflective OEM launcher",
                com.qinggan.launcher.base.utils.AppLauncher.lastIntent);
        assertEquals(0, com.qinggan.launcher.base.utils.AppLauncher.lastScreenId);

        // Unmanaged click passes through to the OEM original without launching.
        View unmanaged = new View(application);
        unmanaged.setTag(null);
        com.qinggan.launcher.base.utils.AppLauncher.lastIntent = null;
        com.qinggan.launcher.base.utils.AppLauncher.lastScreenId = -1;
        invokeCaptured(hookTargets, hookCallbacks, "onClick", bar, unmanaged);
        assertNull(
                "the unmanaged click must fall through to the OEM original",
                com.qinggan.launcher.base.utils.AppLauncher.lastIntent);

        handle.cancel();
        assertEquals(installs.get(), unhooks.get());
        assertTrue(
                application.getSharedPreferences("voboost_launcher_state", 0).getAll().isEmpty());
    }

    // ------------------------------------------------------------------
    // fixtures
    // ------------------------------------------------------------------

    /** Opens the runtime's load scope around the captured factory hook so the
     * factory projection registers the managed bean, exactly as the OEM load
     * path (loadData -> generateApp) does on device. */
    private static Object generateManagedBean(
            LauncherAppsAgent agent, List<Method> targets, List<HookCallback> callbacks)
            throws Throwable {
        java.lang.reflect.Field runtimeField = LauncherAppsAgent.class.getDeclaredField("runtime");
        runtimeField.setAccessible(true);
        Object runtime = runtimeField.get(agent);
        java.lang.reflect.Field loadScopeField = runtime.getClass().getDeclaredField("loadScope");
        loadScopeField.setAccessible(true);
        final Object loadScope = loadScopeField.get(runtime);
        java.lang.reflect.Field snapshotField = runtime.getClass().getDeclaredField("snapshot");
        snapshotField.setAccessible(true);
        java.util.concurrent.atomic.AtomicReference<?> snapshotRef =
                (java.util.concurrent.atomic.AtomicReference<?>) snapshotField.get(runtime);
        Object snapshot = snapshotRef.get();
        final List<Method> fTargets = targets;
        final List<HookCallback> fCallbacks = callbacks;
        java.lang.reflect.Method call =
                loadScope
                        .getClass()
                        .getMethod(
                                "call",
                                LauncherAppsSnapshot.class,
                                LauncherAppsLoadScope.ScopedCall.class);
        return call.invoke(
                loadScope,
                snapshot,
                java.lang.reflect.Proxy.newProxyInstance(
                        LauncherAppsLoadScope.class.getClassLoader(),
                        new Class[] {LauncherAppsLoadScope.ScopedCall.class},
                        new java.lang.reflect.InvocationHandler() {
                            @Override
                            public Object invoke(Object proxy, Method method, Object[] args)
                                    throws Throwable {
                                if (!"run".equals(method.getName())) return null;
                                return LauncherAppsBindClickTest.invokeCaptured(
                                        fTargets, fCallbacks, "generateApp", "managed.app", 0);
                            }
                        }));
    }

    @SuppressWarnings("unchecked")
    private static List<Object> castList(Object value) {
        return (List<Object>) value;
    }

    private static Object newHolder(View item, View icon, TextView name) throws Throwable {
        Class<?> holderClass =
                Class.forName(
                        "com.qinggan.launcher.base.adapter.AllAppAdapter$AppViewHolder",
                        false,
                        com.qinggan.launcher.base.adapter.AllAppAdapter.class.getClassLoader());
        java.lang.reflect.Constructor<?> constructor =
                holderClass.getDeclaredConstructor(View.class, View.class, TextView.class);
        constructor.setAccessible(true);
        return constructor.newInstance(item, icon, name);
    }

    private static void setBarScreen(
            com.qinggan.launcher.base.allapp.AllAppBarView bar, int screenId) throws Throwable {
        java.lang.reflect.Field screen =
                com.qinggan.launcher.base.allapp.AllAppBarView.class.getDeclaredField("mScreenId");
        screen.setAccessible(true);
        screen.setInt(bar, screenId);
    }

    private static void seedStockScreen(int screenId, String packageName) throws Throwable {
        List<Object> apps =
                castList(com.qinggan.launcher.base.allapp.AllAppDataManager.getAllApps(screenId));
        apps.clear();
        Application app = RuntimeEnvironment.getApplication();
        int icon =
                app.getResources()
                        .getIdentifier(
                                screenId == 0 ? "ic_app_cloudapp_main" : "ic_app_cloudapp",
                                "drawable",
                                app.getPackageName());
        assertTrue("native stock drawable fixture", icon != 0);
        Object bean =
                new com.qinggan.launcher.base.bean.AppBean(icon, android.R.string.ok, packageName);
        setBeanSubType(bean, packageName);
        apps.add(bean);
    }

    private static void setBeanSubType(Object bean, String value) throws Throwable {
        Method setter = bean.getClass().getMethod("setSubType", String.class);
        setter.setAccessible(true);
        setter.invoke(bean, value);
    }

    private static void installManagedPackage(
            ShadowPackageManager packages, String packageName, String label) {
        ApplicationInfo applicationInfo = new ApplicationInfo();
        applicationInfo.uid = android.os.Process.FIRST_APPLICATION_UID;
        applicationInfo.packageName = packageName;
        applicationInfo.enabled = true;
        applicationInfo.nonLocalizedLabel = label;
        applicationInfo.sourceDir = "managed-fixture.apk";

        ActivityInfo activity = new ActivityInfo();
        activity.packageName = packageName;
        activity.name = packageName + ".Main";
        activity.enabled = true;
        activity.applicationInfo = applicationInfo;
        ResolveInfo resolve = new ResolveInfo();
        resolve.activityInfo = activity;

        PackageInfo info = new PackageInfo();
        info.packageName = packageName;
        info.applicationInfo = applicationInfo;
        info.activities = new ActivityInfo[] {activity};
        info.lastUpdateTime = 7L;
        packages.installPackage(info);

        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        packages.addResolveInfoForIntent(query, resolve);
        packages.addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(packageName),
                resolve);
        Intent infoQuery =
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_INFO)
                        .setPackage(packageName);
        packages.addResolveInfoForIntent(infoQuery, resolve);
        Application application = RuntimeEnvironment.getApplication();
        packages.setApplicationIcon(
                packageName,
                application
                        .getResources()
                        .getDrawable(
                                application
                                        .getResources()
                                        .getIdentifier(
                                                "fmplay_legacy_fixture",
                                                "drawable",
                                                application.getPackageName())));
        packages.addActivityIcon(
                new ComponentName(packageName, activity.name), new ColorDrawable());
    }

    private static Object invokeCaptured(
            List<Method> targets, List<HookCallback> callbacks, String name, Object... arguments)
            throws Throwable {
        for (int index = 0; index < targets.size(); index++) {
            if (name.equals(targets.get(index).getName())) {
                return callbacks.get(index).invoke(arguments);
            }
        }
        throw new AssertionError("missing captured hook: " + name);
    }

    private static Object invokeCapturedArity(
            List<Method> targets,
            List<HookCallback> callbacks,
            String name,
            int parameters,
            Object... arguments)
            throws Throwable {
        for (int index = 0; index < targets.size(); index++) {
            Method target = targets.get(index);
            if (name.equals(target.getName()) && target.getParameterTypes().length == parameters) {
                return callbacks.get(index).invoke(arguments);
            }
        }
        throw new AssertionError("missing captured hook: " + name);
    }
}
