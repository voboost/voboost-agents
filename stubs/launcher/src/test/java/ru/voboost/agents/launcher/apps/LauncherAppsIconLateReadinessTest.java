package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.os.Looper;

import com.qinggan.launcher.base.allapp.AllAppDataManager;
import com.qinggan.launcher.base.utils.AppUtils;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import ru.voboost.agents.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsIconLateReadinessTest {
    @Test
    public void actualAgentWaitsTruthfullyAndBecomesReadyAfterLateOemLoadWithoutBroadcastOrTimer()
            throws Throwable {
        Application app = RuntimeEnvironment.getApplication();
        String pkg = "late.user.app";
        AppUtils.renderingStockResources =
                new int[] {
                    app.getResources()
                            .getIdentifier("folder_hotseat", "drawable", app.getPackageName()),
                    app.getResources()
                            .getIdentifier("ic_app_cloudapp_main", "drawable", app.getPackageName())
                };
        ApplicationInfo application = new ApplicationInfo();
        application.packageName = pkg;
        application.sourceDir = "fixture.apk";
        application.uid = 10001;
        application.enabled = true;
        application.nonLocalizedLabel = "Late app";
        ActivityInfo activity = new ActivityInfo();
        activity.packageName = pkg;
        activity.name = pkg + ".Main";
        activity.applicationInfo = application;
        activity.enabled = true;
        PackageInfo info = new PackageInfo();
        info.packageName = pkg;
        info.applicationInfo = application;
        info.lastUpdateTime = 1;
        info.activities = new ActivityInfo[] {activity};
        org.robolectric.shadows.ShadowPackageManager packages =
                Shadows.shadowOf(app.getPackageManager());
        packages.installPackage(info);
        ResolveInfo resolve = new ResolveInfo();
        resolve.activityInfo = activity;
        packages.addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), resolve);
        packages.addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(pkg),
                resolve);
        packages.addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_INFO).setPackage(pkg),
                resolve);
        packages.setApplicationIcon(
                pkg,
                app.getResources()
                        .getDrawable(
                                app.getResources()
                                        .getIdentifier(
                                                "fmplay_legacy_fixture",
                                                "drawable",
                                                app.getPackageName())));
        android.content.SharedPreferences preferences =
                app.getSharedPreferences("late-native-order", 0);
        preferences
                .edit()
                .clear()
                .putString("all_apps", "stock.main")
                .putString("second_all_apps", "stock.second,stock.music")
                .commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(preferences);
        com.qinggan.launcher.base.manager.AccountManager.updateAccount("owner");
        com.qinggan.theme.SkinResourceManager.unavailableResource = "folder_hotseat";
        com.qinggan.theme.SkinResourceManager.returnNull = true;
        Map<String, HookCallback> hooks = new LinkedHashMap<>();
        AtomicReference<String> terminal = new AtomicReference<>();
        LauncherAppsAgent agent = new LauncherAppsAgent();
        AgentStartHandle handle =
                agent.startAsync(
                        AgentFixtureContexts.createWithHooks(
                                "launcher",
                                LauncherAppsConfigFixtures.enabled(),
                                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                                app,
                                AllAppDataManager.class.getClassLoader(),
                                "com.qinggan.app.launcher",
                                new AgentFixtureContexts.Hooks() {
                                    @Override
                                    public Method hook(
                                            java.lang.reflect.Member member,
                                            Object callback,
                                            Method method) {
                                        hooks.put(member.getName(), (HookCallback) callback);
                                        return (Method) member;
                                    }

                                    @Override
                                    public boolean unhook(java.lang.reflect.Member member) {
                                        return true;
                                    }
                                }),
                        1,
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
        try {
            Field runtimeField = LauncherAppsAgent.class.getDeclaredField("runtime");
            runtimeField.setAccessible(true);
            Field pendingField = LauncherAppsRuntime.class.getDeclaredField("pendingIcons");
            pendingField.setAccessible(true);
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            LauncherAppsRuntime runtime = null;
            while (System.nanoTime() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                runtime = (LauncherAppsRuntime) runtimeField.get(agent);
                if (runtime != null && pendingField.get(runtime) != null) break;
                Thread.sleep(2);
            }
            assertNotNull(runtime);
            assertNotNull(pendingField.get(runtime));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(30));
            assertNull("pending native resources cannot report ready", terminal.get());
            com.qinggan.theme.SkinResourceManager.unavailableResource = null;
            Field instance = AllAppDataManager.class.getDeclaredField("INSTANCE");
            instance.setAccessible(true);
            hooks.get("loadData").invoke(new Object[] {instance.get(null)});
            deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            while (terminal.get() == null && System.nanoTime() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                Thread.sleep(2);
            }
            assertEquals("ready", terminal.get());
            assertTrue(preferences.getString("all_apps", "").contains(pkg));
        } finally {
            handle.cancel();
            AppUtils.renderingStockResources = null;
            com.qinggan.theme.SkinResourceManager.unavailableResource = null;
            com.qinggan.theme.SkinResourceManager.returnNull = false;
        }
    }
}
