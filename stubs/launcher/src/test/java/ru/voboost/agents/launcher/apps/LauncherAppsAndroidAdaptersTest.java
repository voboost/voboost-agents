package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPackageManager;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.keyboard.KeyboardResources;

import org.json.JSONObject;

@RunWith(RobolectricTestRunner.class)
public final class LauncherAppsAndroidAdaptersTest {
    private static Object launchedContext;
    private static Object launchedIntent;
    private static int launchedScreen;

    @Test
    public void recycledBindingTargetResetsAndAppliesOnlyOwnedState() {
        Application application = RuntimeEnvironment.getApplication();
        View item = new View(application);
        View icon = new View(application);
        TextView label = new TextView(application);
        item.setVisibility(View.GONE);
        item.setAlpha(0.3f);
        item.setSelected(true);
        icon.setBackground(new ColorDrawable(0xff010203));
        label.setText("stale");

        LauncherAppsAndroidBindingTarget target =
                new LauncherAppsAndroidBindingTarget(item, icon, label);
        target.resetRecycledState();
        assertEquals(View.VISIBLE, item.getVisibility());
        assertEquals(0.3f, item.getAlpha(), 0f);
        assertFalse(item.isSelected());
        assertNull(icon.getBackground());
        assertEquals("", label.getText().toString());

        ColorDrawable drawable = new ColorDrawable(0xffaabbcc);
        Object bean = new Object();
        target.setLabel("App");
        target.setIcon(drawable);
        target.setItemTag(bean);
        target.show();
        assertEquals("App", label.getText().toString());
        assertEquals(drawable, icon.getBackground());
        assertEquals(bean, item.getTag());
        target.hide();
        assertEquals(View.GONE, item.getVisibility());
    }

    @Test
    public void packageReceiverMapsEveryActionAndIgnoresMalformedOrReplacingRemoval() {
        final AtomicReference<LauncherAppsPackageLifecycleGeneration.Request> seen =
                new AtomicReference<>();
        LauncherAppsPackageLifecycleReceiver receiver =
                new LauncherAppsPackageLifecycleReceiver(
                        new LauncherAppsPackageLifecycleGeneration(10),
                        new LauncherAppsPackageLifecycleReceiver.Listener() {
                            @Override
                            public void onPackageGeneration(
                                    LauncherAppsPackageLifecycleGeneration.Request request) {
                                seen.set(request);
                            }
                        });
        Application application = RuntimeEnvironment.getApplication();

        receiver.onReceive(application, null);
        receiver.onReceive(application, new Intent("unknown").setData(Uri.parse("package:ignored")));
        assertNull(seen.get());

        receiver.onReceive(
                application,
                new Intent(Intent.ACTION_PACKAGE_REMOVED)
                        .setData(Uri.parse("package:replace.me"))
                        .putExtra(Intent.EXTRA_REPLACING, true));
        assertNull(seen.get());

        String[] actions = {
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REMOVED,
            Intent.ACTION_PACKAGE_CHANGED,
            Intent.ACTION_PACKAGE_REPLACED,
            Intent.ACTION_PACKAGE_FULLY_REMOVED
        };
        for (int index = 0; index < actions.length; index++) {
            String packageName = "pkg." + index;
            receiver.onReceive(
                    application,
                    new Intent(actions[index]).setData(Uri.parse("package:" + packageName)));
            assertNotNull(seen.get());
            assertTrue(seen.get().invalidatedPackages().contains(packageName));
        }
        assertEquals(5, LauncherAppsPackageLifecycleReceiver.intentFilter().countActions());
        assertTrue(LauncherAppsPackageLifecycleReceiver.intentFilter().hasDataScheme("package"));
    }

    @Test
    public void packageScannerFiltersBuiltInDisabledAndDuplicateCandidates() {
        Application application = RuntimeEnvironment.getApplication();
        ShadowPackageManager packages = Shadows.shadowOf(application.getPackageManager());
        install(packages, "third.party", "Third Party", true, 42L);
        install(packages, "built.in", "Built In", true, 43L);
        install(packages, "disabled.app", "Disabled", false, 44L);

        LauncherAppsInstalledAppCatalog catalog =
                new LauncherAppsAndroidInstalledAppScanner(
                                application.getPackageManager(), application.getPackageName())
                        .scan(7L, Collections.singleton("built.in"), Locale.ENGLISH);

        assertEquals(7L, catalog.generation());
        assertEquals(1, catalog.ordered().size());
        LauncherAppsInstalledAppDescriptor descriptor = catalog.ordered().get(0);
        assertEquals("third.party", descriptor.packageName());
        assertEquals("Third Party", descriptor.label());
        assertEquals(42L, descriptor.lastUpdateTime());
        assertTrue(descriptor.componentName().contains("third.party"));
    }

    @Test
    @org.robolectric.annotation.Config(sdk = {28, 30})
    public void packageScannerAddsOnlyUserInstalledAppsAcrossSystemFlagCombinations() {
        Application application = RuntimeEnvironment.getApplication();
        ShadowPackageManager packages = Shadows.shadowOf(application.getPackageManager());
        install(packages, "user.app", "User", true, 1L, 0);
        install(packages, "system.app", "System", true, 2L, ApplicationInfo.FLAG_SYSTEM);
        install(packages, "updated.system", "Updated", true, 3L,
                ApplicationInfo.FLAG_UPDATED_SYSTEM_APP);
        install(packages, "updated.system.both", "Both", true, 4L,
                ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP);
        install(packages, "user.other.flags", "Other", true, 5L,
                ApplicationInfo.FLAG_HAS_CODE);
        install(packages, "oem.built.in", "OEM", true, 6L, 0);

        LauncherAppsInstalledAppCatalog catalog =
                new LauncherAppsAndroidInstalledAppScanner(
                                application.getPackageManager(), application.getPackageName())
                        .scan(8L, Collections.singleton("oem.built.in"), Locale.ENGLISH);

        assertEquals(2, catalog.ordered().size());
        assertEquals("user.other.flags", catalog.ordered().get(0).packageName());
        assertEquals("user.app", catalog.ordered().get(1).packageName());
    }

    @Test
    @org.robolectric.annotation.Config(sdk = {28, 30})
    public void packageScannerUsesPlatformSandboxUidAdmissionIncludingMultipleUsers() {
        Application application = RuntimeEnvironment.getApplication();
        ShadowPackageManager packages = Shadows.shadowOf(application.getPackageManager());
        install(packages, "sandbox.owner", "Owner", true, 1L, 0, 10010);
        install(packages, "sandbox.other.user", "Other User", true, 2L, 0, 1110010);
        install(packages, "platform.system", "System UID", true, 3L, 0, 1000);
        install(packages, "platform.other.user", "System Other User", true, 4L, 0, 1101000);
        install(packages, "platform.root", "Root", true, 5L, 0, 0);
        install(packages, "platform.isolated", "Isolated", true, 6L, 0, 99000);
        install(packages, "platform.invalid", "Invalid", true, 7L, 0, -1);
        LauncherAppsInstalledAppCatalog catalog = new LauncherAppsAndroidInstalledAppScanner(
                application.getPackageManager(), application.getPackageName())
                .scan(9L, Collections.<String>emptySet(), Locale.ENGLISH);
        Set<String> found = new LinkedHashSet<>();
        for (LauncherAppsInstalledAppDescriptor item : catalog.ordered()) found.add(item.packageName());
        assertEquals(new LinkedHashSet<>(java.util.Arrays.asList("sandbox.other.user", "sandbox.owner")), found);
    }

    @Test
    public void sharedPreferencesBackendPersistsReplacesRemovesAndDeletesAtomically() {
        Application application = RuntimeEnvironment.getApplication();
        String name = "launcher-state-" + System.nanoTime();
        LauncherAppsSharedPreferencesStateBackend backend =
                new LauncherAppsSharedPreferencesStateBackend(application, name);

        assertNull(backend.get("missing"));
        assertTrue(backend.keys().isEmpty());

        Map<String, String> initial = new LinkedHashMap<>();
        initial.put("a", "one");
        initial.put("b", "two");
        assertTrue(backend.update(initial, Collections.<String>emptySet()));
        assertEquals(new LinkedHashSet<>(initial.keySet()), backend.keys());
        assertEquals("one", backend.get("a"));

        Map<String, String> replacement = Collections.singletonMap("b", "three");
        Set<String> removals = Collections.singleton("a");
        assertTrue(backend.update(replacement, removals));
        assertNull(backend.get("a"));
        assertEquals("three", backend.get("b"));

        assertTrue(backend.deleteStore());
        SharedPreferences deleted = application.getSharedPreferences(name, 0);
        assertTrue(deleted.getAll().isEmpty());

        assertConstructorRejected(null, name);
        assertConstructorRejected(application, "");
    }

    @Test
    public void launchIntentResolverRequiresTheCatalogsExactCurrentComponent() {
        Application application = RuntimeEnvironment.getApplication();
        ShadowPackageManager packages = Shadows.shadowOf(application.getPackageManager());
        install(packages, "launchable.app", "Launchable", true, 50L);
        Intent platformIntent =
                application.getPackageManager().getLaunchIntentForPackage("launchable.app");
        assertNotNull(platformIntent);
        assertNotNull(platformIntent.getComponent());

        LauncherAppsAndroidLaunchIntentResolver resolver =
                new LauncherAppsAndroidLaunchIntentResolver(application.getPackageManager());
        LauncherAppsInstalledAppDescriptor exact =
                new LauncherAppsInstalledAppDescriptor(
                        "launchable.app",
                        platformIntent.getComponent().flattenToString(),
                        "Launchable",
                        50L);
        Intent resolved = (Intent) resolver.resolve(exact);
        assertNotNull(resolved);
        assertEquals(platformIntent.getComponent(), resolved.getComponent());
        assertTrue((resolved.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        assertNull(
                resolver.resolve(
                        new LauncherAppsInstalledAppDescriptor(
                                "launchable.app",
                                "launchable.app/.Different",
                                "Launchable",
                                50L)));
        assertNull(
                resolver.resolve(
                        new LauncherAppsInstalledAppDescriptor(
                                "absent.app", "absent.app/.Main", "Absent", 0L)));
        try {
            new LauncherAppsAndroidLaunchIntentResolver(null);
            fail("null package manager must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals("package-manager-required", expected.getMessage());
        }
    }

    @Test
    public void installedMetadataProviderReturnsTheCurrentPackageIcon() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        ShadowPackageManager packages = Shadows.shadowOf(application.getPackageManager());
        install(packages, "metadata.app", "Metadata", true, 60L);
        packages.setApplicationIcon("metadata.app", new ColorDrawable(0xff123456));
        Intent launch = application.getPackageManager().getLaunchIntentForPackage("metadata.app");
        LauncherAppsInstalledAppDescriptor descriptor =
                new LauncherAppsInstalledAppDescriptor(
                        "metadata.app",
                        launch.getComponent().flattenToString(),
                        "Metadata",
                        60L);
        LauncherAppsAndroidInstalledMetadataProvider provider =
                new LauncherAppsAndroidInstalledMetadataProvider(application.getPackageManager());
        assertNotNull(provider.icon(descriptor));
        try {
            new LauncherAppsAndroidInstalledMetadataProvider(null);
            fail("null package manager must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals("package-manager-required", expected.getMessage());
        }
    }

    @Test
    public void reflectiveLauncherInvokerPreservesExactArgumentsAndUnwrapsTargetFailure()
            throws Throwable {
        launchedContext = null;
        launchedIntent = null;
        launchedScreen = -1;
        LauncherAppsReflectiveOemLauncherInvoker invoker =
                new LauncherAppsReflectiveOemLauncherInvoker(
                        LauncherAppsAndroidAdaptersTest.class.getDeclaredMethod(
                                "recordLaunch", Object.class, Object.class, int.class));
        Object context = new Object();
        Object intent = new Object();
        invoker.start(context, intent, 2);
        assertSame(context, launchedContext);
        assertSame(intent, launchedIntent);
        assertEquals(2, launchedScreen);

        IllegalStateException cause = null;
        LauncherAppsReflectiveOemLauncherInvoker failing =
                new LauncherAppsReflectiveOemLauncherInvoker(
                        LauncherAppsAndroidAdaptersTest.class.getDeclaredMethod(
                                "rejectLaunch", Object.class, Object.class, int.class));
        try {
            failing.start(context, intent, 1);
            fail("OEM target failure must be unwrapped");
        } catch (IllegalStateException expected) {
            cause = expected;
        }
        assertEquals("launch-rejected", cause.getMessage());
        try {
            new LauncherAppsReflectiveOemLauncherInvoker(null);
            fail("null start method must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals("start-app-method-required", expected.getMessage());
        }
    }

    @Test
    public void productionContractSelectorBindsExactLauncherFlavorAndRejectsWrongProcess() {
        Application application = RuntimeEnvironment.getApplication();
        AgentContext matching =
                AgentFixtureContexts.create(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher");
        AgentContractBinding binding = new LauncherAppsContractSelector().select(matching);
        try {
            assertEquals(LauncherAppsContractSelector.MODERN, binding.id());
            assertNotNull(binding.method("launcher-start-app"));
            assertNotNull(binding.method("manager-get-all-apps"));
        } finally {
            binding.close();
        }

        AgentContext wrongProcess =
                AgentFixtureContexts.create(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher:other");
        try {
            new LauncherAppsContractSelector().select(wrongProcess);
            fail("wrong process must reject every authored launcher contract");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("no-match"));
        }
    }

    @Test
    public void keyboardResourceLookupDiscoversExactDynamicNameAndFailsClosed() {
        Application application = RuntimeEnvironment.getApplication();
        int expected =
                application
                        .getResources()
                        .getIdentifier(
                                "keyboard_coverage_probe",
                                "string",
                                application.getPackageName());
        assertTrue(expected != 0);
        assertEquals(
                expected,
                KeyboardResources.required(application, "string", "keyboard_coverage_probe"));
        assertEquals(
                expected,
                KeyboardResources.optional(application, "string", "keyboard_coverage_probe"));
        assertEquals(0, KeyboardResources.optional(application, "string", "missing_probe"));
        assertEquals(0, KeyboardResources.optional(null, "string", "keyboard_coverage_probe"));
        assertEquals(0, KeyboardResources.optional(application, null, "keyboard_coverage_probe"));
        assertEquals(0, KeyboardResources.optional(application, "string", null));
        try {
            KeyboardResources.required(application, "string", "missing_probe");
            fail("required lookup must reject a missing OEM resource");
        } catch (IllegalStateException expectedFailure) {
            assertTrue(expectedFailure.getMessage().contains("string/missing_probe"));
        }
        try {
            KeyboardResources.required(null, "string", "keyboard_coverage_probe");
            fail("required lookup must reject a missing Android context");
        } catch (IllegalStateException expectedFailure) {
            assertEquals("keyboard-resource-context-missing", expectedFailure.getMessage());
        }
    }

    @Test
    public void productionLauncherAgentFailsClosedAndRollsBackWhenNativeHookIsUnavailable() {
        Application application = RuntimeEnvironment.getApplication();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(
                application.getSharedPreferences("launcher-oem-account", 0));
        AgentContext context =
                AgentFixtureContexts.create(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
                        "com.qinggan.app.launcher");
        AtomicReference<String> terminal = new AtomicReference<>();
        LauncherAppsAgent agent = new LauncherAppsAgent();
        AgentStartHandle handle =
                agent.startAsync(
                        context,
                        7L,
                        new AgentReadinessCallback() {
                            @Override
                            public void ready(JSONObject details) {
                                terminal.set("ready");
                            }

                            @Override
                            public void failed(String reason, JSONObject details) {
                                terminal.set(reason);
                            }
                        });

        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertEquals("launcher-runtime-start-failed", terminal.get());
        assertTrue(
                application
                        .getSharedPreferences("voboost_launcher_state", 0)
                        .getAll()
                        .isEmpty());
        handle.cancel();
        handle.cancel();
    }

    @Test
    public void productionLauncherAgentReconcilesReadyAndUnhooksEveryOwnedTarget()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        final SharedPreferences oem = application.getSharedPreferences("launcher-oem-ready", 0);
        oem.edit().clear().commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(oem);
        seedOemScreen(0, "stock.main");
        seedOemScreen(1, "stock.second");
        final AtomicInteger installs = new AtomicInteger();
        final AtomicInteger unhooks = new AtomicInteger();
        final java.util.List<Method> hookTargets = new ArrayList<>();
        final java.util.List<HookCallback> hookCallbacks = new ArrayList<>();
        AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "launcher",
                        LauncherAppsConfigFixtures.enabled(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        com.qinggan.launcher.base.allapp.AllAppDataManager.class.getClassLoader(),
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
                        8L,
                        new AgentReadinessCallback() {
                            @Override
                            public void ready(JSONObject details) {
                                terminal.set("ready:" + details.optLong("reconcileGeneration"));
                            }

                            @Override
                            public void failed(String reason, JSONObject details) {
                                terminal.set(
                                        "failed:"
                                                + reason
                                                + ":"
                                                + details.toString());
                            }
                        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (terminal.get() == null && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("ready:1", terminal.get());
        assertTrue(installs.get() >= 8);

        java.lang.reflect.Field reconcilerField =
                LauncherAppsAgent.class.getDeclaredField("reconciler");
        reconcilerField.setAccessible(true);
        LauncherAppsReconciler reconciler =
                (LauncherAppsReconciler) reconcilerField.get(agent);
        assertNotNull(reconciler);
        long initialGeneration = reconciler.requestedGeneration();
        application.sendBroadcast(
                new Intent(Intent.ACTION_PACKAGE_CHANGED)
                        .setData(Uri.parse("package:changed.app")));
        awaitGeneration(reconciler, initialGeneration + 1);
        long packageGeneration = reconciler.requestedGeneration();
        agent.onConfigChanged(new AgentConfig(new JSONObject(), true));
        awaitGeneration(reconciler, packageGeneration + 1);
        assertEquals("ready:1", terminal.get());

        com.qinggan.launcher.base.allapp.AllAppBarView bar =
                new com.qinggan.launcher.base.allapp.AllAppBarView(application);
        View unmanaged = new View(application);
        invokeCaptured(hookTargets, hookCallbacks, "onClick", new Object[] {bar, unmanaged});
        assertNull(unmanaged.getTag());
        Object stock =
                invokeCaptured(
                        hookTargets,
                        hookCallbacks,
                        "generateApp",
                        new Object[] {"stock.main", Integer.valueOf(0)});
        assertNotNull(stock);
        java.lang.reflect.Field managerInstance =
                com.qinggan.launcher.base.allapp.AllAppDataManager.class.getDeclaredField(
                        "INSTANCE");
        managerInstance.setAccessible(true);
        invokeCaptured(
                hookTargets,
                hookCallbacks,
                "loadData",
                new Object[] {managerInstance.get(null)});
        try {
            invokeCapturedArity(
                    hookTargets,
                    hookCallbacks,
                    "onBindViewHolder",
                    2,
                    new Object[] {
                        new com.qinggan.launcher.base.adapter.AllAppAdapter(
                                Collections.<com.qinggan.launcher.base.bean.AppBean>emptyList()),
                        null,
                        Integer.valueOf(0)
                    });
            fail("malformed OEM binder invocation must preserve the original failure");
        } catch (IndexOutOfBoundsException expected) {
            assertTrue(expected.getMessage() != null);
        }
        invokeCaptured(hookTargets, hookCallbacks, "reLoad", new Object[0]);

        agent.onConfigChanged(
                new AgentConfig(new JSONObject().put("unexpected-field", true), true));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("ready:1", terminal.get());
        assertEquals(installs.get(), unhooks.get());

        handle.cancel();
        assertEquals(installs.get(), unhooks.get());
        assertTrue(
                application
                        .getSharedPreferences("voboost_launcher_state", 0)
                        .getAll()
                        .isEmpty());
    }

    private static void seedOemScreen(int screenId, String packageName) {
        java.util.List<com.qinggan.launcher.base.bean.AppBean> apps =
                com.qinggan.launcher.base.allapp.AllAppDataManager.getAllApps(screenId);
        apps.clear();
        com.qinggan.launcher.base.bean.AppBean bean =
                new com.qinggan.launcher.base.bean.AppBean(1, 2, packageName);
        bean.setSubType(packageName);
        apps.add(bean);
    }

    @Test
    public void productionLauncherAgentFailsClosedWhenPersistedOrderIsInvalid() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        final SharedPreferences oem = application.getSharedPreferences("launcher-oem-bad", 0);
        oem.edit().clear().commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(oem);
        // The OEM preferences already carry an invalid persisted order token (an
        // empty entry): the staging capture must throw and the runtime must
        // compensate the snapshot before reporting the single terminal failure.
        oem.edit()
                .putString(com.qinggan.launcher.base.utils.ConstUtils.ALL_APPS, ",")
                .commit();
        seedOemScreen(0, "stock.main");
        seedOemScreen(1, "stock.second");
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
                                recordingHooks()),
                        9L,
                        new AgentReadinessCallback() {
                            @Override
                            public void ready(JSONObject details) {
                                terminal.set("ready");
                            }

                            @Override
                            public void failed(String reason, JSONObject details) {
                                terminal.set(reason);
                            }
                        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (terminal.get() == null && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("initial-sync-failed", terminal.get());
        // The same corrupted order also fails the rollback leg: cleanup debt is
        // retained (the exception is the retry signal), never silently dropped.
        try {
            handle.cancel();
            fail("a corrupted persisted order must surface from the rollback leg");
        } catch (IllegalArgumentException expected) {
            assertEquals("invalid-order-token", expected.getMessage());
        }
        assertTrue(
                application
                        .getSharedPreferences("voboost_launcher_state", 0)
                        .getAll()
                        .isEmpty());
    }

    private static AgentFixtureContexts.Hooks recordingHooks() {
        final java.util.List<Method> installed = new ArrayList<>();
        return new AgentFixtureContexts.Hooks() {
            @Override
            public Method hook(
                    java.lang.reflect.Member target, Object callback, Method callbackMethod) {
                installed.add((Method) target);
                return (Method) target;
            }

            @Override
            public boolean unhook(java.lang.reflect.Member target) {
                return true;
            }
        };
    }

    private static void awaitGeneration(LauncherAppsReconciler reconciler, long expected)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (reconciler.requestedGeneration() < expected && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(reconciler.requestedGeneration() >= expected);
    }

    private static Object invokeCaptured(
            java.util.List<Method> targets,
            java.util.List<HookCallback> callbacks,
            String name,
            Object[] arguments)
            throws Throwable {
        for (int index = 0; index < targets.size(); index++) {
            if (name.equals(targets.get(index).getName())) {
                return callbacks.get(index).invoke(arguments);
            }
        }
        throw new AssertionError("missing captured hook: " + name);
    }

    private static Object invokeCapturedArity(
            java.util.List<Method> targets,
            java.util.List<HookCallback> callbacks,
            String name,
            int parameters,
            Object[] arguments)
            throws Throwable {
        for (int index = 0; index < targets.size(); index++) {
            Method target = targets.get(index);
            if (name.equals(target.getName())
                    && target.getParameterTypes().length == parameters) {
                return callbacks.get(index).invoke(arguments);
            }
        }
        throw new AssertionError("missing captured hook: " + name + "/" + parameters);
    }

    public static void recordLaunch(Object context, Object intent, int screenId) {
        launchedContext = context;
        launchedIntent = intent;
        launchedScreen = screenId;
    }

    public static void rejectLaunch(Object context, Object intent, int screenId) {
        throw new IllegalStateException("launch-rejected");
    }

    private static void assertConstructorRejected(Application application, String name) {
        try {
            new LauncherAppsSharedPreferencesStateBackend(application, name);
            fail("invalid shared preferences input must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals("state-preferences-required", expected.getMessage());
        }
    }

    private static void install(
            ShadowPackageManager packages,
            String packageName,
            String label,
            boolean enabled,
            long updated) {
        install(packages, packageName, label, enabled, updated, 0);
    }

    private static void install(
            ShadowPackageManager packages,
            String packageName,
            String label,
            boolean enabled,
            long updated,
            int flags) {
        install(packages, packageName, label, enabled, updated, flags,
                android.os.Process.FIRST_APPLICATION_UID);
    }

    private static void install(ShadowPackageManager packages, String packageName, String label,
            boolean enabled, long updated, int flags, int uid) {
        ApplicationInfo applicationInfo = new ApplicationInfo();
        applicationInfo.uid = uid;
        applicationInfo.flags = flags;
        applicationInfo.packageName = packageName;
        applicationInfo.enabled = enabled;
        applicationInfo.nonLocalizedLabel = label;

        ActivityInfo activity = new ActivityInfo();
        activity.packageName = packageName;
        activity.name = packageName + ".Main";
        activity.enabled = enabled;
        activity.applicationInfo = applicationInfo;
        ResolveInfo resolve = new ResolveInfo();
        resolve.activityInfo = activity;

        PackageInfo info = new PackageInfo();
        info.packageName = packageName;
        info.applicationInfo = applicationInfo;
        info.activities = new ActivityInfo[] {activity};
        info.lastUpdateTime = updated;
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
        packages.addActivityIcon(new ComponentName(packageName, activity.name), new ColorDrawable());
    }
}
