package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.app.Application;
import android.view.View;
import android.widget.TextView;

import com.qinggan.theme.SkinResourceManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public final class LauncherAppsLabelThemeTest {
    private static void apply(LauncherAppsAndroidBindingTarget target, Object manager)
            throws Exception {
        try {
            java.lang.reflect.Method apply =
                    LauncherAppsAndroidBindingTarget.class.getDeclaredMethod(
                            "applyNativeLabelTheme", Object.class, java.lang.reflect.Method.class);
            apply.setAccessible(true);
            apply.invoke(
                    target, manager, SkinResourceManager.class.getMethod("getColor", int.class));
        } catch (NoSuchMethodException originalManagedBinderHasNoThemeOperation) {
            // Before-fix production target only sets label text and keeps its old color.
        }
    }

    @Test
    public void managedLabelUsesNativeResourceInDarkLightAndAfterThemeChange() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        TextView name = new TextView(app);
        LauncherAppsAndroidBindingTarget target =
                new LauncherAppsAndroidBindingTarget(new View(app), new View(app), name);
        try {
            for (int nativeColor : new int[] {0xffd7d8d9, 0xff172839, 0xffc3b2a1}) {
                SkinResourceManager.labelColorOverride = nativeColor;
                target.resetRecycledState();
                apply(target, SkinResourceManager.getInstance(app));
                target.setLabel("FMPLAY");
                assertEquals(nativeColor, name.getCurrentTextColor());
            }
        } finally {
            SkinResourceManager.labelColorOverride = null;
        }
    }

    @Test
    public void themeColorDoesNotChangeDisabledStateOrAlpha() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        TextView name = new TextView(app);
        View item = new View(app), icon = new View(app);
        name.setEnabled(false);
        item.setEnabled(false);
        icon.setEnabled(false);
        name.setAlpha(.6f);
        LauncherAppsAndroidBindingTarget target =
                new LauncherAppsAndroidBindingTarget(item, icon, name);
        apply(target, SkinResourceManager.getInstance(app));
        assertFalse(name.isEnabled());
        assertFalse(item.isEnabled());
        assertFalse(icon.isEnabled());
        assertEquals(.6f, name.getAlpha(), 0f);
        int resource =
                app.getResources()
                        .getIdentifier("bubble_text_color", "color", app.getPackageName());
        assertEquals(app.getResources().getColor(resource), name.getCurrentTextColor());
    }

    @Test
    public void selectorRejectsMissingNativeLabelMethodOrResourceBeforeBinding() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        ru.voboost.agents.AgentFixtureContractExecutor original =
                new ru.voboost.agents.AgentFixtureContractExecutor(
                        "com.qinggan.app.launcher",
                        SkinResourceManager.class.getClassLoader(),
                        app.getResources());
        for (String missing : new String[] {"none", "method", "resource"}) {
            ru.voboost.agents.AgentContractRuntimeProbe probe =
                    (ru.voboost.agents.AgentContractRuntimeProbe)
                            java.lang.reflect.Proxy.newProxyInstance(
                                    getClass().getClassLoader(),
                                    new Class<?>[] {
                                        ru.voboost.agents.AgentContractRuntimeProbe.class
                                    },
                                    (proxy, method, args) -> {
                                        if (missing.equals("method")
                                                && method.getName().equals("hasMethod")
                                                && args[0].equals(
                                                        "com.qinggan.theme.SkinResourceManager")
                                                && args[1].equals("getColor")) return false;
                                        if (missing.equals("resource")
                                                && method.getName().equals("resourceId")
                                                && args[2].equals("bubble_text_color")) return 0;
                                        return method.invoke(original, args);
                                    });
            ru.voboost.agents.AgentContractSelection selected =
                    new ru.voboost.agents.AgentContractSelector()
                            .select("launcher-apps", probe, LauncherAppsContracts.catalog());
            assertEquals(missing, missing.equals("none"), selected.isSelected());
        }
        original.close();
    }

    @Test
    public void actualManagedHookUpdatesCurrentThemeAndLeavesStockBranchUntouched()
            throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture =
                new LauncherAppsOrderPersistenceTest.Fixture(true);
        try {
            SkinResourceManager.labelColorReads = 0;
            for (String key :
                    new String[] {"stopped", "mutationFenced", "callbackFailureClaimed"}) {
                java.lang.reflect.Field state = LauncherAppsRuntime.class.getDeclaredField(key);
                state.setAccessible(true);
                assertFalse(key, state.getBoolean(fixture.runtime));
            }
            String pkg = LauncherAppsOrderPersistenceTest.PACKAGE;
            android.content.pm.PackageInfo info = new android.content.pm.PackageInfo();
            info.packageName = pkg;
            info.applicationInfo = new android.content.pm.ApplicationInfo();
            info.applicationInfo.packageName = pkg;
            android.content.pm.ActivityInfo activity = new android.content.pm.ActivityInfo();
            activity.packageName = pkg;
            activity.name = pkg + ".Main";
            activity.applicationInfo = info.applicationInfo;
            info.activities = new android.content.pm.ActivityInfo[] {activity};
            org.robolectric.Shadows.shadowOf(fixture.application.getPackageManager())
                    .installPackage(info);
            org.robolectric.Shadows.shadowOf(fixture.application.getPackageManager())
                    .setApplicationIcon(
                            pkg, new android.graphics.drawable.ColorDrawable(0xff328765));
            org.robolectric.Shadows.shadowOf(fixture.application.getPackageManager())
                    .addActivityIcon(
                            new android.content.ComponentName(pkg, pkg + ".Main"),
                            new android.graphics.drawable.ColorDrawable(0xff328765));
            java.util.List<com.qinggan.launcher.base.bean.AppBean> beans =
                    com.qinggan.launcher.base.allapp.AllAppDataManager.getAllApps(0);
            java.lang.reflect.Field snapshotField =
                    LauncherAppsRuntime.class.getDeclaredField("snapshot");
            snapshotField.setAccessible(true);
            LauncherAppsSnapshot current =
                    (LauncherAppsSnapshot)
                            ((java.util.concurrent.atomic.AtomicReference<?>)
                                            snapshotField.get(fixture.runtime))
                                    .get();
            assertNotNull("runtime snapshot", current);
            int managed = beans.size() - 1;
            java.lang.reflect.Field registryField =
                    LauncherAppsRuntime.class.getDeclaredField("registry");
            registryField.setAccessible(true);
            ((LauncherAppsItemRegistry) registryField.get(fixture.runtime))
                    .register(
                            beans.get(managed),
                            new LauncherAppsInstalledAppDescriptor(
                                    pkg, pkg + "/.Main", "FMPLAY", 1),
                            current.generation(),
                            0);
            java.lang.reflect.Constructor<?> ctor =
                    Class.forName("com.qinggan.launcher.base.adapter.AllAppAdapter$AppViewHolder")
                            .getDeclaredConstructor(View.class, View.class, TextView.class);
            ctor.setAccessible(true);
            View item = new View(fixture.application), icon = new View(fixture.application);
            TextView name = new TextView(fixture.application);
            Object holder = ctor.newInstance(item, icon, name);
            java.lang.reflect.Method binderFactory =
                    LauncherAppsRuntime.class.getDeclaredMethod(
                            "binderHook", String.class, String.class);
            binderFactory.setAccessible(true);
            ru.voboost.agents.HookMethod binder =
                    (ru.voboost.agents.HookMethod)
                            binderFactory.invoke(fixture.runtime, "adapter-beans", "holder");
            java.lang.reflect.Constructor<ru.voboost.agents.HookCallback> callbackCtor =
                    ru.voboost.agents.HookCallback.class.getDeclaredConstructor(
                            ru.voboost.agents.HookMethod.class);
            callbackCtor.setAccessible(true);
            ru.voboost.agents.HookCallback callback = callbackCtor.newInstance(binder);
            callback.setBackup(
                    com.qinggan.launcher.base.adapter.AllAppAdapter.class.getDeclaredMethod(
                            "onBindViewHolder", ctor.getDeclaringClass(), int.class));
            com.qinggan.launcher.base.adapter.AllAppAdapter adapter =
                    new com.qinggan.launcher.base.adapter.AllAppAdapter(beans);
            for (int nativeColor : new int[] {0xffd7d8d9, 0xff172839, 0xffc3b2a1}) {
                SkinResourceManager.labelColorOverride = nativeColor;
                LauncherAppsSnapshot live =
                        (LauncherAppsSnapshot)
                                ((java.util.concurrent.atomic.AtomicReference<?>)
                                                snapshotField.get(fixture.runtime))
                                        .get();
                LauncherAppsItemRegistry.Registration reg =
                        ((LauncherAppsItemRegistry) registryField.get(fixture.runtime))
                                .find(beans.get(managed));
                assertNotNull("registration before bind", reg);
                assertEquals("generation before bind", live.generation(), reg.generation());
                callback.invoke(new Object[] {adapter, holder, managed});
                assertEquals("FMPLAY", name.getText().toString());
                assertEquals(nativeColor, name.getCurrentTextColor());
            }
            assertEquals(3, SkinResourceManager.labelColorReads);
            beans.set(
                    0,
                    new com.qinggan.launcher.base.bean.AppBean(
                            fixture.application
                                    .getResources()
                                    .getIdentifier(
                                            "ic_app_cloudapp_main",
                                            "drawable",
                                            fixture.application.getPackageName()),
                            android.R.string.ok,
                            "stock.main"));
            name.setTextColor(0xff314159);
            item.setEnabled(false);
            name.setEnabled(false);
            icon.setEnabled(false);
            callback.invoke(new Object[] {adapter, holder, 0});
            assertEquals(0xff314159, name.getCurrentTextColor());
            assertEquals(3, SkinResourceManager.labelColorReads);
            assertFalse(item.isEnabled());
            assertFalse(name.isEnabled());
            assertFalse(icon.isEnabled());
        } finally {
            SkinResourceManager.labelColorOverride = null;
            fixture.runtime.stop();
        }
    }
}
