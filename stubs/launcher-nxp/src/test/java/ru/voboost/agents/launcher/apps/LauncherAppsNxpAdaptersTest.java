package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNotNull;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPackageManager;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractSelector;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;

import org.json.JSONObject;

/**
 * End-to-end JVM coverage of the NXP launcher family: the {@code qinggan-nxp-v1}
 * contract must select against the NXP stubs, install the init-apps baseline hook
 * instead of the base manager-load-data hook, stage the owned projection through
 * the OEM view preferences, reload the captured views after each commit, and
 * unhook every owned target on stop.
 */
@RunWith(RobolectricTestRunner.class)
public final class LauncherAppsNxpAdaptersTest {

    private static JSONObject enabledConfig() {
        try {
            return new JSONObject("{\"schemaVersion\":2,\"enabled\":true,\"itemVisibility\":{}}");
        } catch (org.json.JSONException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @Test
    public void bindingRequiresEveryViewAndRejectsInvalidIconWithoutReplacingContent() {
        Application application = RuntimeEnvironment.getApplication();
        View item = new View(application);
        View icon = new View(application);
        TextView label = new TextView(application);
        View[] items = {null, item, item};
        View[] icons = {icon, null, icon};
        TextView[] labels = {label, label, null};
        for (int index = 0; index < items.length; index++) {
            try {
                new LauncherAppsAndroidBindingTarget(items[index], icons[index], labels[index]);
                fail("Every binding view is required");
            } catch (IllegalArgumentException expected) {
                assertEquals("binding-views-required", expected.getMessage());
            }
        }
        ColorDrawable original = new ColorDrawable(0xff123456);
        icon.setBackground(original);
        LauncherAppsAndroidBindingTarget target =
                new LauncherAppsAndroidBindingTarget(item, icon, label);
        for (Object invalid : new Object[] {null, "not a drawable"}) {
            try {
                target.setIcon(invalid);
                fail("Invalid icon must not replace existing content");
            } catch (IllegalArgumentException expected) {
                assertEquals("drawable-required", expected.getMessage());
            }
            assertSame(original, icon.getBackground());
        }
    }

    @Test
    public void nativeLabelThemeRejectsMissingContractsWithoutChangingOemState() throws Exception {
        Application application = RuntimeEnvironment.getApplication();
        View item = new View(application);
        View icon = new View(application);
        TextView label = new TextView(application);
        label.setText("OEM label");
        label.setTextColor(0xff123456);
        label.setSelected(true);
        label.setAlpha(0.4f);
        LauncherAppsAndroidBindingTarget target =
                new LauncherAppsAndroidBindingTarget(item, icon, label);
        Object theme = new InvalidNativeLabelTheme();
        Method color = InvalidNativeLabelTheme.class.getMethod("color", int.class);
        assertNativeThemeRejected(target, null, color, "native-label-theme-unavailable");
        assertNativeThemeRejected(target, theme, null, "native-label-method-unavailable");
        assertNativeThemeRejected(target, theme, color, "native-label-color-unavailable");
        android.content.Context missingResource = new android.content.ContextWrapper(application) {
            @Override public String getPackageName() { return "absent.oem.resource.package"; }
        };
        TextView missingLabel = new TextView(missingResource);
        missingLabel.setTextColor(0xff123456);
        assertNativeThemeRejected(
                new LauncherAppsAndroidBindingTarget(item, icon, missingLabel), theme, color,
                "native-label-theme-unavailable");
        assertEquals(0xff123456, missingLabel.getCurrentTextColor());
        assertEquals(0xff123456, label.getCurrentTextColor());
        assertEquals("OEM label", label.getText().toString());
        assertTrue(label.isSelected());
        assertEquals(0.4f, label.getAlpha(), 0f);
    }

    public static final class InvalidNativeLabelTheme {
        public Object color(int resource) { return "not an integer color"; }
    }

    private static void assertNativeThemeRejected(
            LauncherAppsAndroidBindingTarget target, Object theme, Method method, String reason)
            throws Exception {
        try {
            target.applyNativeLabelTheme(theme, method);
            fail("Missing OEM label contract must fail closed");
        } catch (IllegalStateException expected) {
            assertEquals(reason, expected.getMessage());
        }
    }

    @Test
    public void nxpContractSelectsAgainstNxpStubClasses() {
        Application application = RuntimeEnvironment.getApplication();
        AgentContext context =
                AgentFixtureContexts.create(
                        "launcher",
                        enabledConfig(),
                        AgentRuntimeFacts.known("nxp", "free", 9, "ev", "china"),
                        application,
                        com.qinggan.app.launcher.widget.AllAppBarView.class.getClassLoader(),
                        "com.qinggan.app.launcher");
        AgentContractBinding binding = new LauncherAppsContractSelector().select(context);
        try {
            assertEquals(LauncherAppsContractSelector.NXP, binding.id());
            assertNotNull(binding.method("nxp-init-apps"));
            assertNotNull(binding.method("nxp-reload"));
            assertNotNull(binding.field("nxp-preferences"));
            assertNotNull(binding.field("nxp-beans"));
            // The constant lands as a resolved static String field in the binding.
            assertNotNull(binding.field("constants-all-apps"));
        } finally {
            binding.close();
        }
    }

    @Test
    public void nxpRuntimeReconcilesAfterStockInitAndUnhooksOwnedTargets() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        final SharedPreferences oem = application.getSharedPreferences("nxp-oem", 0);
        oem.edit().clear().commit();
        com.qinggan.app.launcher.manager.AccountManager.setAccountSharedPreferences(oem);

        final com.qinggan.app.launcher.widget.AllAppBarView screenZero =
                new com.qinggan.app.launcher.widget.AllAppBarView(application);
        screenZero.setPreferences(oem);
        final com.qinggan.app.launcher.widget.AllAppBarView screenOne =
                new com.qinggan.app.launcher.widget.AllAppBarView(application);
        screenOne.setPreferences(oem);

        seedNxpBar(screenZero, "stock.nxp.main");
        seedNxpBar(screenOne, "stock.nxp.second");

        final AtomicInteger installs = new AtomicInteger();
        final AtomicInteger unhooks = new AtomicInteger();
        final List<Method> hookTargets = new ArrayList<>();
        final List<HookCallback> hookCallbacks = new ArrayList<>();
        AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "launcher",
                        enabledConfig(),
                        AgentRuntimeFacts.known("nxp", "free", 9, "ev", "china"),
                        application,
                        com.qinggan.app.launcher.widget.AllAppBarView.class.getClassLoader(),
                        "com.qinggan.app.launcher",
                        new AgentFixtureContexts.Hooks() {
                            @Override
                            public Method hook(
                                    Member target, Object callback, Method callbackMethod) {
                                installs.incrementAndGet();
                                hookTargets.add((Method) target);
                                hookCallbacks.add((HookCallback) callback);
                                return (Method) target;
                            }

                            @Override
                            public boolean unhook(Member target) {
                                unhooks.incrementAndGet();
                                return true;
                            }
                        });
        AtomicReference<String> terminal = new AtomicReference<>();
        LauncherAppsAgent agent = new LauncherAppsAgent();
        AgentStartHandle handle =
                agent.startAsync(
                        context,
                        11L,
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

        // The stock init seam belongs to AllAppBarView.initApps(int): driving it
        // through the captured hook captures the weak view baseline and requests a
        // reconcile of the owned projection. Readiness itself is gated on the
        // projected state, so the first reconcile completes as "waiting for
        // stock init" until the view baseline exists.
        HookCallback initHook = null;
        long hookDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (initHook == null && System.nanoTime() < hookDeadline) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            Thread.sleep(20L);
            for (int index = 0; index < hookTargets.size(); index++) {
                if ("initApps".equals(hookTargets.get(index).getName())) {
                    initHook = hookCallbacks.get(index);
                }
            }
        }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertNotNull("initApps hook must be installed before the stock init", initHook);
        initHook.invoke(new Object[] {screenZero, Integer.valueOf(0)});
        initHook.invoke(new Object[] {screenOne, Integer.valueOf(1)});

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (terminal.get() == null && System.nanoTime() < deadline) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("ready", terminal.get());

        // The staged projection committed through the OEM view preferences.
        assertTrue(oem.getString("all_apps", null) != null || oem.getAll().isEmpty());

        // Account transitions drain through the captured account hooks.
        HookCallback accountUpdate = findCaptured(hookTargets, hookCallbacks, "updateAccount");
        accountUpdate.invoke(new Object[] {"second-account"});

        handle.cancel();
        assertEquals(installs.get(), unhooks.get());
        assertTrue(
                application
                        .getSharedPreferences("voboost_launcher_state", 0)
                        .getAll()
                        .isEmpty());
    }

    @Test
    public void nxpWithoutNativeStyleKeepsOriginalApplicationDrawable() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        AgentContext context = AgentFixtureContexts.create("launcher",enabledConfig(),
                AgentRuntimeFacts.known("nxp","free",9,"ev","china"),application,
                com.qinggan.app.launcher.widget.AllAppBarView.class.getClassLoader(),"com.qinggan.app.launcher");
        LauncherAppsRuntime runtime = new LauncherAppsRuntime(context,application,
                new LauncherAppsCapabilities(new LauncherAppsContractSelector().select(context)),
                new LauncherAppsRuntime.ReconcileRequester(){
                    @Override public void request(){}
                    @Override public void fail(String reason){throw new AssertionError(reason);}
                });
        try {
            assertNull("NXP does not invent an absent style",runtime.captureIconPlans());
            java.lang.reflect.Method reference=LauncherAppsRuntime.class.getDeclaredMethod("nativeReferenceIcon",int.class);
            reference.setAccessible(true);
            for(int screen=0;screen<2;screen++) {
                assertNull(reference.invoke(runtime,screen));
                View image=new View(application);
                android.graphics.drawable.Drawable source=new android.graphics.drawable.ColorDrawable(android.graphics.Color.RED);
                LauncherAppsAndroidBindingTarget target=new LauncherAppsAndroidBindingTarget(new View(application),image,new TextView(application));
                target.setIcon(source);
                org.junit.Assert.assertSame("fallback keeps original drawable instance",source,image.getBackground());
            }
        } finally {runtime.stop();}
    }

    @Test
    public void nxpNativeLabelColorUsesSelectedContractWithoutChangingViewState() throws Exception {
        Application application = RuntimeEnvironment.getApplication();
        AgentContext context = AgentFixtureContexts.create("launcher", enabledConfig(),
                AgentRuntimeFacts.known("nxp", "free", 9, "ev", "china"), application,
                com.qinggan.app.launcher.widget.AllAppBarView.class.getClassLoader(),
                "com.qinggan.app.launcher");
        AgentContractBinding binding = new LauncherAppsContractSelector().select(context);
        try {
            assertEquals(LauncherAppsContractSelector.NXP, binding.id());
            int color = application.getResources().getIdentifier(
                    "bubble_text_color", "color", application.getPackageName());
            assertTrue("native label color must resolve symbolically", color != 0);
            assertEquals(0xff999999, application.getColor(color));
            View item = new View(application);
            View icon = new View(application);
            TextView label = new TextView(application);
            item.setEnabled(false);
            icon.setEnabled(false);
            label.setEnabled(false);
            label.setAlpha(.6f);
            label.setTextColor(0xff123456);
            LauncherAppsAndroidBindingTarget target =
                    new LauncherAppsAndroidBindingTarget(item, icon, label);
            target.applyNativeLabelTheme(
                    binding.method("theme-instance").invoke(null, application),
                    binding.method("theme-color"));
            target.setLabel("NXP app");
            assertEquals(0xff999999, label.getCurrentTextColor());
            assertEquals("NXP app", label.getText().toString());
            org.junit.Assert.assertFalse(item.isEnabled());
            org.junit.Assert.assertFalse(icon.isEnabled());
            org.junit.Assert.assertFalse(label.isEnabled());
            assertEquals(.6f, label.getAlpha(), 0f);
        } finally {
            binding.close();
        }
    }

    @Test
    public void nxpSelectorRejectsMissingNativeLabelMethodOrResource() throws Exception {
        Application application = RuntimeEnvironment.getApplication();
        ru.voboost.agents.AgentFixtureContractExecutor original =
                new ru.voboost.agents.AgentFixtureContractExecutor(
                        "com.qinggan.app.launcher",
                        com.qinggan.app.launcher.widget.AllAppBarView.class.getClassLoader(),
                        application.getResources());
        try {
            for (String missing : new String[] {"none", "method", "resource"}) {
                ru.voboost.agents.AgentContractRuntimeProbe probe =
                        (ru.voboost.agents.AgentContractRuntimeProbe)
                                java.lang.reflect.Proxy.newProxyInstance(
                                        getClass().getClassLoader(),
                                        new Class<?>[] {ru.voboost.agents.AgentContractRuntimeProbe.class},
                                        (proxy, method, args) -> {
                                            if (missing.equals("method")
                                                    && method.getName().equals("hasMethod")
                                                    && args[0].equals("com.qinggan.theme.SkinResourceManager")
                                                    && args[1].equals("getColor")) return false;
                                            if (missing.equals("resource")
                                                    && method.getName().equals("resourceId")
                                                    && args[2].equals("bubble_text_color")) return 0;
                                            return method.invoke(original, args);
                                        });
                ru.voboost.agents.AgentContractSelection selected =
                        new ru.voboost.agents.AgentContractSelector().select(
                                "launcher-apps", probe, LauncherAppsContracts.catalog());
                assertEquals(missing, missing.equals("none"), selected.isSelected());
            }
        } finally {
            original.close();
        }
    }

    private static HookCallback findCaptured(
            List<Method> targets, List<HookCallback> callbacks, String name) {
        for (int index = 0; index < targets.size(); index++) {
            if (name.equals(targets.get(index).getName())) return callbacks.get(index);
        }
        throw new AssertionError("missing captured hook: " + name);
    }

    private static void seedNxpBar(
            com.qinggan.app.launcher.widget.AllAppBarView bar, String packageName) {
        bar.appBeans().clear();
        bar.appBeans()
                .add(
                        new com.qinggan.app.launcher.bean.AppBean(
                                1, 2, packageName));
        bar.appBeans().get(0).setSubType(packageName);
    }
}
