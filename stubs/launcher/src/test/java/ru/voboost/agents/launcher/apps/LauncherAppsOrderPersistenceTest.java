package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import android.app.Application;
import android.content.SharedPreferences;

import com.qinggan.launcher.base.allapp.AllAppDataManager;
import com.qinggan.launcher.base.bean.AppBean;
import com.qinggan.launcher.base.manager.AccountManager;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookCallback;

/** Persisted OEM CSV, captured production account hooks and fresh runtime reconstruction. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public final class LauncherAppsOrderPersistenceTest {
    static final String PACKAGE = "user.fmplay";

    @Test
    public void sameAccountUpdateAndReloadRetainDraggedFirstPositionInNewRuntime()
            throws Throwable {
        Fixture fixture = new Fixture();
        LauncherAppsRuntime restarted = null;
        try {
            fixture.moveToFirst();
            for (String callback : new String[] {"updateAccount", "reLoad"}) {
                fixture.callbacks
                        .get(callback)
                        .invoke(
                                "updateAccount".equals(callback)
                                        ? new Object[] {"owner"}
                                        : new Object[0]);
                fixture.runtime.reconcile(new LauncherAppsConfig(), catalog(), 2);
                fixture.assertFirst(fixture.preferences);
            }
            AllAppDataManager.getAllApps(0).clear();
            AllAppDataManager.getAllApps(1).clear();
            AllAppDataManager.reload();
            restarted = fixture.newRuntime();
            restarted.reconcile(new LauncherAppsConfig(), catalog(), 3);
            fixture.assertFirst(fixture.preferences);
            assertEquals(PACKAGE, AllAppDataManager.getAllApps(0).get(0).getSubType());
            assertEquals(PACKAGE, AllAppDataManager.getAllApps(1).get(0).getSubType());
        } finally {
            if (restarted != null) restarted.stop();
            fixture.runtime.stop();
        }
        fixture.assertStock(fixture.preferences);
        assertTrue(
                fixture.application
                        .getSharedPreferences("voboost_launcher_state", 0)
                        .getAll()
                        .isEmpty());
    }

    @Test
    public void differentAccountRestoresOnlyOldOwnershipAndStopsCleanly() throws Throwable {
        assertChangedScope("other-account");
    }

    @Test
    public void sameAccountWithDifferentHandleRestoresOnlyCapturedOldScope() throws Throwable {
        assertChangedScope("owner");
    }

    private static void assertChangedScope(String account) throws Throwable {
        Fixture fixture = new Fixture();
        SharedPreferences next = fixture.application.getSharedPreferences("other-order", 0);
        next.edit()
                .putString("all_apps", "other.main,unknown.token,other.main")
                .putString("second_all_apps", "other.second")
                .commit();
        try {
            fixture.moveToFirst();
            AccountManager.setAccountSharedPreferences(next);
            fixture.callbacks.get("updateAccount").invoke(new Object[] {account});
            fixture.assertStock(fixture.preferences);
            assertEquals("other.main,unknown.token,other.main", next.getString("all_apps", null));
            fixture.runtime.reconcile(new LauncherAppsConfig(), catalog(), 2);
            assertEquals(
                    "other.main,unknown.token,other.main," + PACKAGE,
                    next.getString("all_apps", null));
        } finally {
            fixture.runtime.stop();
        }
        assertEquals("other.main,unknown.token,other.main", next.getString("all_apps", null));
        assertEquals("other.second", next.getString("second_all_apps", null));
        assertTrue(
                fixture.application
                        .getSharedPreferences("voboost_launcher_state", 0)
                        .getAll()
                        .isEmpty());
    }

    @Test
    public void hiddenNativeSlotSurvivesVisibleDragAndFreshRuntime() throws Throwable {
        Fixture fixture = new Fixture();
        LauncherAppsRuntime restarted = null;
        try {
            Map<String, Boolean> visibility = new LinkedHashMap<>();
            String hidden = LauncherAppsIdentity.original(android.os.Process.myUid() / 100000,
                    "owner", "qinggan-base-v1", "stock.tail");
            visibility.put(hidden, false);
            LauncherAppsConfig config = new LauncherAppsConfig(visibility);
            fixture.runtime.reconcile(config, catalog(), 2);
            List<?> projected = (List<?>) fixture.callbacks.get("getAllApps").invoke(new Object[] {0});
            assertEquals(2, projected.size());
            assertEquals("stock.main", ((AppBean) projected.get(0)).getSubType());
            fixture.callbacks.get("swapApp").invoke(new Object[] {0, 1, 0});
            assertEquals(PACKAGE + ",stock.tail,stock.main", fixture.preferences.getString("all_apps", null));
            // A fresh runtime reads the exact full native CSV, including the hidden slot.
            restarted = fixture.newRuntime();
            restarted.reconcile(config, catalog(), 3);
            assertEquals(PACKAGE + ",stock.tail,stock.main", fixture.preferences.getString("all_apps", null));
            List<?> after = (List<?>) fixture.callbacks.get("getAllApps").invoke(new Object[] {0});
            assertEquals(2, after.size());
            assertEquals(PACKAGE, ((AppBean) after.get(0)).getSubType());
        } finally {
            if (restarted != null) restarted.stop();
            fixture.runtime.stop();
        }
        assertEquals("stock.tail,stock.main", fixture.preferences.getString("all_apps", null));
    }

    @Test
    public void sameFolderAcrossScreensHidesTogetherWithoutCopyingMembership() throws Throwable {
        Fixture fixture = new Fixture();
        try {
            fixture.preferences.edit().putString("all_apps", "stock.main,ServiceFolder")
                    .putString("second_all_apps", "stock.second,ServiceFolder").commit();
            AllAppDataManager.reload();
            Map<String, Boolean> visibility = new LinkedHashMap<>();
            visibility.put(LauncherAppsIdentity.original(android.os.Process.myUid() / 100000,
                    "owner", "qinggan-base-v1", "ServiceFolder"), false);
            fixture.runtime.reconcile(new LauncherAppsConfig(visibility), catalog(), 2);
            for (int screen = 0; screen < 2; screen++) {
                AppBean nativeFolder = AllAppDataManager.getAllApps(screen).get(1);
                assertEquals(Collections.singletonList("native-child-screen-" + screen), nativeFolder.getAppBeans());
                List<?> visible = (List<?>) fixture.callbacks.get("getAllApps").invoke(new Object[] {screen});
                assertEquals(2, visible.size());
                for (Object item : visible) assertNotSame(nativeFolder, item);
                assertEquals(Collections.singletonList("native-child-screen-" + screen), nativeFolder.getAppBeans());
            }
            fixture.runtime.reconcile(new LauncherAppsConfig(), catalog(), 3);
            for (int screen = 0; screen < 2; screen++) {
                AppBean folder = AllAppDataManager.getAllApps(screen).get(1);
                assertEquals("ServiceFolder", folder.getSubType());
                assertEquals(Collections.singletonList("native-child-screen-" + screen), folder.getAppBeans());
            }
        } finally { fixture.runtime.stop(); }
    }

    @Test
    public void duplicateNativeTokensPreserveProjectionAndRejectAmbiguousHide() throws Throwable {
        Fixture fixture = new Fixture();
        try {
            fixture.preferences.edit().putString("all_apps", "stock.main,stock.tail,stock.main").commit();
            AllAppDataManager.reload();
            fixture.runtime.reconcile(new LauncherAppsConfig(), catalog(), 2);
            String full = fixture.preferences.getString("all_apps", null);
            assertEquals("stock.main,stock.tail,stock.main," + PACKAGE, full);
            Map<String, Boolean> visibility = new LinkedHashMap<>();
            visibility.put(LauncherAppsIdentity.original(android.os.Process.myUid() / 100000,
                    "owner", "qinggan-base-v1", "stock.main"), false);
            fixture.runtime.reconcile(new LauncherAppsConfig(visibility), catalog(), 3);
            List<?> visible = (List<?>) fixture.callbacks.get("getAllApps").invoke(new Object[] {0});
            assertEquals(4, visible.size());
            assertEquals(full, fixture.preferences.getString("all_apps", null));
            assertTrue(fixture.runtime.details().getBoolean("visibilityCapabilityUnsupported"));
        } finally { fixture.runtime.stop(); }
        assertEquals("stock.main,stock.tail,stock.main", fixture.preferences.getString("all_apps", null));
    }

    @Test
    public void invalidVisibleDragNeverFallsThroughToOriginalSwap() throws Throwable {
        Fixture fixture = new Fixture();
        try {
            Map<String, Boolean> visibility = new LinkedHashMap<>();
            visibility.put(LauncherAppsIdentity.original(android.os.Process.myUid() / 100000,
                    "owner", "qinggan-base-v1", "stock.tail"), false);
            fixture.runtime.reconcile(new LauncherAppsConfig(visibility), catalog(), 2);
            String before = fixture.preferences.getString("all_apps", null);
            AllAppDataManager.swapCalls = 0;
            assertNull(fixture.callbacks.get("swapApp").invoke(new Object[] {0, 2, 0}));
            assertEquals(0, AllAppDataManager.swapCalls);
            assertEquals(before, fixture.preferences.getString("all_apps", null));
        } finally { fixture.runtime.stop(); }
    }

    @Test
    public void staleOrderNeverFallsThroughToOriginalSwap() throws Throwable {
        Fixture fixture = new Fixture();
        try {
            Map<String, Boolean> visibility = new LinkedHashMap<>();
            visibility.put(LauncherAppsIdentity.original(android.os.Process.myUid() / 100000,
                    "owner", "qinggan-base-v1", "stock.tail"), false);
            fixture.runtime.reconcile(new LauncherAppsConfig(visibility), catalog(), 2);
            String external = "external.token,stock.tail,stock.main";
            fixture.preferences.edit().putString("all_apps", external).commit();
            AllAppDataManager.swapCalls = 0;
            assertNull(fixture.callbacks.get("swapApp").invoke(new Object[] {0, 1, 0}));
            assertEquals(0, AllAppDataManager.swapCalls);
            assertEquals(external, fixture.preferences.getString("all_apps", null));
        } finally { fixture.runtime.stop(); }
    }

    @Test
    public void mountedAdapterRebindsAfterHideRestoreNewCatalogAndStop() throws Throwable {
        Fixture fixture = new Fixture();
        com.qinggan.launcher.base.allapp.AllAppBarView bar =
                new com.qinggan.launcher.base.allapp.AllAppBarView(fixture.application);
        bar.mountForTest(0);
        final com.qinggan.launcher.base.adapter.AllAppAdapter adapter = bar.mountedAdapter();
        final java.util.List<Integer> observedCounts = new java.util.ArrayList<>();
        adapter.registerAdapterDataObserver(new androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
            @Override public void onChanged() { observedCounts.add(adapter.getItemCount()); }
        });
        try {
            assertEquals(3, adapter.getItemCount());
            Map<String, Boolean> visibility = new LinkedHashMap<>();
            visibility.put(LauncherAppsIdentity.user(android.os.Process.myUid() / 100000, PACKAGE), false);
            fixture.runtime.reconcile(new LauncherAppsConfig(visibility), catalog(), 2);
            // Native onAppReload calls initApps before notifying this same adapter.
            fixture.callbacks.get("initApps").invoke(new Object[] {bar, 0});
            adapter.notifyDataSetChanged();
            assertSame(adapter, bar.mountedAdapter());
            assertEquals(2, adapter.getItemCount());
            assertEquals(Integer.valueOf(2), observedCounts.get(observedCounts.size() - 1));
            fixture.runtime.reconcile(new LauncherAppsConfig(), catalog(), 3);
            fixture.callbacks.get("initApps").invoke(new Object[] {bar, 0});
            adapter.notifyDataSetChanged();
            assertEquals(3, adapter.getItemCount());
            java.util.List<LauncherAppsInstalledAppDescriptor> applications = new java.util.ArrayList<>(catalog().ordered());
            applications.add(new LauncherAppsInstalledAppDescriptor("user.probe", "user.probe/.Main", "Probe", 2));
            fixture.runtime.reconcile(new LauncherAppsConfig(),
                    LauncherAppsInstalledAppCatalog.create(2, applications, Locale.ENGLISH), 4);
            fixture.callbacks.get("initApps").invoke(new Object[] {bar, 0});
            adapter.notifyDataSetChanged();
            assertEquals(4, adapter.getItemCount());
            assertEquals(Integer.valueOf(4), observedCounts.get(observedCounts.size() - 1));
        } finally { fixture.runtime.stop(); }
        assertSame(adapter, bar.mountedAdapter());
        assertEquals(2, adapter.getItemCount());
        assertEquals(Integer.valueOf(2), observedCounts.get(observedCounts.size() - 1));
    }

    @Test
    public void explicitTrueVisibilityPreservesNativeListIdentityForDrag() throws Throwable {
        Fixture fixture = new Fixture();
        try {
            Map<String, Boolean> visibility = new LinkedHashMap<>();
            visibility.put(LauncherAppsIdentity.user(android.os.Process.myUid() / 100000, PACKAGE), true);
            fixture.runtime.reconcile(new LauncherAppsConfig(visibility), catalog(), 2);
            for (int screen = 0; screen < 2; screen++) {
                List<?> nativeBeans = AllAppDataManager.getAllApps(screen);
                List<?> projected = (List<?>) fixture.callbacks.get("getAllApps").invoke(new Object[] {screen});
                assertSame(nativeBeans, projected);
            }
        } finally {
            fixture.runtime.stop();
        }
    }

    @Test
    public void explicitFalseVisibilityReturnsFilteredDistinctList() throws Throwable {
        Fixture fixture = new Fixture();
        try {
            Map<String, Boolean> visibility = new LinkedHashMap<>();
            visibility.put(LauncherAppsIdentity.user(android.os.Process.myUid() / 100000, PACKAGE), false);
            fixture.runtime.reconcile(new LauncherAppsConfig(visibility), catalog(), 2);
            for (int screen = 0; screen < 2; screen++) {
                List<?> nativeBeans = AllAppDataManager.getAllApps(screen);
                List<?> projected = (List<?>) fixture.callbacks.get("getAllApps").invoke(new Object[] {screen});
                assertNotSame(nativeBeans, projected);
                assertEquals(2, projected.size());
                for (Object item : projected) assertNotEquals(PACKAGE, ((AppBean) item).getSubType());
            }
        } finally {
            fixture.runtime.stop();
        }
    }

    private static LauncherAppsInstalledAppCatalog catalog() {
        return LauncherAppsInstalledAppCatalog.create(
                1,
                Collections.singletonList(
                        new LauncherAppsInstalledAppDescriptor(
                                PACKAGE, PACKAGE + "/.Main", "FMPLAY", 1)),
                Locale.ENGLISH);
    }

    static final class Fixture {
        final Application application = RuntimeEnvironment.getApplication();
        final SharedPreferences preferences = application.getSharedPreferences("drag-order", 0);
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();
        final LauncherAppsRuntime runtime;

        Fixture() {
            this(false);
        }

        Fixture(boolean rendering) {
            com.qinggan.launcher.base.utils.AppUtils.renderingStockResources = null;
            if (rendering) {
                int frame =
                        application
                                .getResources()
                                .getIdentifier(
                                        "folder_hotseat", "drawable", application.getPackageName());
                int body =
                        application
                                .getResources()
                                .getIdentifier(
                                        "ic_app_cloudapp_main",
                                        "drawable",
                                        application.getPackageName());
                if (frame == 0 || body == 0)
                    throw new IllegalStateException("rendering-stock-resources-required");
                com.qinggan.launcher.base.utils.AppUtils.renderingStockResources =
                        new int[] {frame, body};
            }
            application.getSharedPreferences("voboost_launcher_state", 0).edit().clear().commit();
            preferences
                    .edit()
                    .clear()
                    .putString("all_apps", "stock.main,stock.tail")
                    .putString("second_all_apps", "stock.second,stock.tail")
                    .commit();
            AccountManager.setAccountSharedPreferences(preferences);
            AccountManager.updateAccount("owner");
            AllAppDataManager.reload();
            runtime = newRuntime();
            runtime.start(new LauncherAppsPackageLifecycleGeneration(0));
            runtime.reconcile(new LauncherAppsConfig(), catalog(), 1);
        }

        LauncherAppsRuntime newRuntime() {
            AgentContext context =
                    AgentFixtureContexts.createWithHooks(
                            "launcher",
                            LauncherAppsConfigFixtures.enabled(),
                            AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                            application,
                            AllAppDataManager.class.getClassLoader(),
                            "com.qinggan.app.launcher",
                            new AgentFixtureContexts.Hooks() {
                                @Override
                                public Method hook(Member member, Object callback, Method method) {
                                    callbacks.put(member.getName(), (HookCallback) callback);
                                    callbacks.put(
                                            member.getName()
                                                    + "/"
                                                    + ((Method) member).getParameterTypes().length,
                                            (HookCallback) callback);
                                    return (Method) member;
                                }

                                @Override
                                public boolean unhook(Member member) {
                                    return true;
                                }
                            });
            return new LauncherAppsRuntime(
                    context,
                    application,
                    new LauncherAppsCapabilities(
                            new LauncherAppsContractSelector().select(context)),
                    new LauncherAppsRuntime.ReconcileRequester() {
                        @Override
                        public void request() {}

                        @Override
                        public void fail(String reason) {
                            throw new AssertionError(reason);
                        }
                    });
        }

        void moveToFirst() {
            for (int screen = 0; screen < 2; screen++) {
                List<AppBean> apps = AllAppDataManager.getAllApps(screen);
                assertEquals(PACKAGE, apps.get(apps.size() - 1).getSubType());
                AllAppDataManager.swapApp(screen, apps.size() - 1, 0);
            }
            assertFirst(preferences);
        }

        void assertFirst(SharedPreferences storage) {
            assertEquals(PACKAGE + ",stock.main,stock.tail", storage.getString("all_apps", null));
            assertEquals(
                    PACKAGE + ",stock.second,stock.tail",
                    storage.getString("second_all_apps", null));
        }

        void assertStock(SharedPreferences storage) {
            assertEquals("stock.main,stock.tail", storage.getString("all_apps", null));
            assertEquals("stock.second,stock.tail", storage.getString("second_all_apps", null));
        }
    }
}
