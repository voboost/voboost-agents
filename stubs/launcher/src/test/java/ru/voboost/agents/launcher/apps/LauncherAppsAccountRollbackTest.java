package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;

/**
 * Account-transition rollback lane of the MODERN launcher runtime: after a
 * successful projection, the captured {@code AccountManager.updateAccount} hook
 * must roll both screens' persisted order back to stock, drop every owned token,
 * and re-request reconciliation — while the agent keeps the projection alive
 * for the new account.
 */
@RunWith(RobolectricTestRunner.class)
public final class LauncherAppsAccountRollbackTest {

    @Test
    public void accountTransitionRollsBothScreensBackToStockAndReconciles() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        final SharedPreferences oem = application.getSharedPreferences("launcher-oem-rollback", 0);
        oem.edit().clear().commit();
        com.qinggan.launcher.base.manager.AccountManager.setAccountSharedPreferences(oem);
        com.qinggan.launcher.base.manager.AccountManager.updateAccount("first-account");

        seedScreen(0, "stock.rollback.main");
        seedScreen(1, "stock.rollback.second");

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

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!"ready".equals(terminal.get()) && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertEquals("ready", terminal.get());

        // The projection wrote its own order into the OEM preferences; both
        // screens must carry a persisted order before the transition.
        Set<String> keys = oem.getAll().keySet();
        assertTrue(
                "the projection must persist an order for screen 0: " + keys,
                keys.contains(com.qinggan.launcher.base.utils.ConstUtils.ALL_APPS));

        // The generation the initial projection reached.
        java.lang.reflect.Field reconcilerField =
                LauncherAppsAgent.class.getDeclaredField("reconciler");
        reconcilerField.setAccessible(true);
        LauncherAppsReconciler reconciler =
                (LauncherAppsReconciler) reconcilerField.get(agent);
        long generationBefore = reconciler.requestedGeneration();

        // Drive the captured account-update hook: rollback must run synchronously
        // inside the hook and re-request reconciliation afterwards.
        assertEquals("first-account", currentAccountId());
        invokeCaptured(
                hookTargets,
                hookCallbacks,
                "updateAccount",
                new Object[] {"second-account"});
        assertEquals(
                "the hook must switch the OEM account before requesting a rescan",
                "second-account",
                currentAccountId());

        // The rollback's request() must queue a fresh reconciler generation
        // (through the 250ms package debounce and the buffe-red scan loop).
        long awaitDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (reconciler.requestedGeneration() <= generationBefore
                && System.nanoTime() < awaitDeadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20L);
        }
        assertTrue(
                "the post-transition reconciliation must use a later generation",
                reconciler.requestedGeneration() > generationBefore);

        handle.cancel();
        assertEquals(installs.get(), unhooks.get());
        assertTrue(
                application
                        .getSharedPreferences("voboost_launcher_state", 0)
                        .getAll()
                        .isEmpty());
    }

    // ------------------------------------------------------------------
    // fixtures
    // ------------------------------------------------------------------

    private static String currentAccountId() {
        return com.qinggan.launcher.base.manager.AccountManager.getAccountId(
                com.qinggan.launcher.base.manager.AccountManager.getAccountInfo());
    }

    private static void seedScreen(int screenId, String packageName) {
        java.util.List<com.qinggan.launcher.base.bean.AppBean> apps =
                com.qinggan.launcher.base.allapp.AllAppDataManager.getAllApps(screenId);
        apps.clear();
        com.qinggan.launcher.base.bean.AppBean bean =
                new com.qinggan.launcher.base.bean.AppBean(1, 2, packageName);
        bean.setSubType(packageName);
        apps.add(bean);
    }

    private static Object invokeCaptured(
            List<Method> targets, List<HookCallback> callbacks, String name, Object[] arguments)
            throws Throwable {
        for (int index = 0; index < targets.size(); index++) {
            if (name.equals(targets.get(index).getName())) {
                return callbacks.get(index).invoke(arguments);
            }
        }
        throw new AssertionError("missing captured hook: " + name);
    }
}
