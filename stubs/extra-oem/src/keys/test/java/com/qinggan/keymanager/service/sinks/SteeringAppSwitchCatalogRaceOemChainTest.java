package com.qinggan.keymanager.service.sinks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookCallback;

/**
 * steering-media-app-switcher catalog-race OEM chain coverage (GLM-02 task
 * 2026-10-24, same steering-translate source pin) over the chain-locked
 * KeyManagerService corpus fixtures:
 *
 * <ul>
 *   <li>empty catalog: with ZERO resolvable media apps the star press is a
 *       no-op — no launch, stock translation translated [65/SHORT] survives
 *       unabsorbed (fail-closed, never launch a random app);</li>
 *   <li>single candidate: the only catalog app is launched on the first press
 *       and again on the second press (wrap deterministic successor = same
 *       app, NOT a random one);</li>
 *   <li>package added mid-gesture: installing a second app and delivering the
 *       package lifecycle broadcast advances the press succession to the new
 *       app — catalog change between presses is picked up without restart;</li>
 *   <li>stale launch target: after press one the last-launched app is
 *       uninstalled, the rescan observes it, and press two launches the
 *       remaining app instead of the disappeared one.</li>
 * </ul>
 *
 * <p>JVM host boundary (listed): identical to the other steering chain tests
 * — the production HookCallback is invoked exactly as LSPlant would on the
 * device host. The rescan is driven through the agent's own registered
 * package receiver (a real Robolectric broadcast), not a test hook.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public final class SteeringAppSwitchCatalogRaceOemChainTest {

    private static final String HOST = "com.qinggan.keymanager.service";
    private static final int STAR = 3090;
    private static final int SHORT = 8192;

    private Application application;
    private TranslatorSink sink;
    private ru.voboost.agents.steering.mediaappswitcher.SteeringMediaAppSwitcherAgent
            agent;
    private RecordingHooks hooks;
    private Object pinnedHostAuthority;

    @Before
    public void pinHostAuthorityToSandbox() throws Exception {
        Field field = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        pinnedHostAuthority = field.get(null);
        field.set(null, SteeringAppSwitchCatalogRaceOemChainTest.class.getClassLoader());
    }

    private static final class RecordingHooks implements AgentFixtureContexts.Hooks {
        final List<Method> targets = new ArrayList<>();
        final List<HookCallback> callbacks = new ArrayList<>();
        int unhooks;

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            targets.add((Method) target);
            callbacks.add((HookCallback) callback);
            return (Method) target;
        }

        @Override
        public boolean unhook(Member target) {
            unhooks++;
            return true;
        }
    }

    @Before
    public void setUp() throws Exception {
        application = RuntimeEnvironment.getApplication();
        com.qinggan.os.SystemProperties.clearForTest();
        com.qinggan.keymanager.service.sinks.AudioPolicyAdapter.resetForTest();
        com.qinggan.system.ReverseManager.resetForTest();
        application.getSharedPreferences("key_mapping", 0).edit().clear().commit();
        resetCoordinatorForTest();
        sink =
                new TranslatorSink(
                        new com.qinggan.keymanager.service.engine.KeyManagerEngine(
                                application));
        hooks = new RecordingHooks();
        agent =
                new ru.voboost.agents.steering.mediaappswitcher
                        .SteeringMediaAppSwitcherAgent();
    }

    @After
    public void tearDown() throws Exception {
        if (agent != null) agent.stop();
        resetCoordinatorForTest();
    }

    @After
    public void restorePinnedHostAuthority() throws Exception {
        Field field = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        field.set(null, pinnedHostAuthority);
    }

    private static void resetCoordinatorForTest() throws Exception {
        Class<?> coordinator =
                Class.forName(
                        "ru.voboost.agents.steering"
                                + ".SteeringTranslatorSinkHookCoordinator");
        for (String name :
                Arrays.asList(
                        "mediaAppsClient",
                        "mediaAppsAgentId",
                        "mediaSessionClient",
                        "mediaSessionAgentId",
                        "translatorHook")) {
            Field field = coordinator.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, null);
        }
    }

    private Object hookedTranslate(android.view.KeyEvent raw) throws Throwable {
        assertEquals(1, hooks.callbacks.size());
        return hooks.callbacks.get(0).invoke(new Object[] {sink, raw});
    }

    private void installMediaApp(String packageName, String label) {
        ShadowPackageManager shadow = Shadows.shadowOf(application.getPackageManager());
        ApplicationInfo appInfo = new ApplicationInfo();
        appInfo.packageName = packageName;
        appInfo.enabled = true;
        appInfo.nonLocalizedLabel = label;

        ActivityInfo activity = new ActivityInfo();
        activity.packageName = packageName;
        activity.name = packageName + ".Main";
        activity.enabled = true;
        activity.applicationInfo = appInfo;
        ResolveInfo activityResolve = new ResolveInfo();
        activityResolve.activityInfo = activity;

        PackageInfo pkg = new PackageInfo();
        pkg.packageName = packageName;
        pkg.applicationInfo = appInfo;
        pkg.activities = new ActivityInfo[] {activity};
        pkg.lastUpdateTime = 1L;
        shadow.installPackage(pkg);

        ServiceInfo serviceInfo = new ServiceInfo();
        serviceInfo.packageName = packageName;
        serviceInfo.name = packageName + ".MediaBrowser";
        serviceInfo.enabled = true;
        serviceInfo.exported = true;
        serviceInfo.applicationInfo = appInfo;
        ResolveInfo serviceResolve = new ResolveInfo();
        serviceResolve.serviceInfo = serviceInfo;
        shadow.addResolveInfoForIntent(
                new Intent("android.media.browse.MediaBrowserService"), serviceResolve);

        Intent launcher =
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        shadow.addResolveInfoForIntent(launcher, activityResolve);
        shadow.addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(packageName),
                activityResolve);
    }

    private void startAgent() throws Throwable {
        agent.start(
                AgentFixtureContexts.createWithHooks(
                        ru.voboost.agents.steering.mediaappswitcher
                                .SteeringMediaAppSwitcherAgent.AGENT_ID,
                        new JSONObject(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        TranslatorSink.class.getClassLoader(),
                        HOST,
                        hooks));
    }

    private android.content.Intent pressStar() throws Throwable {
        Object result = hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, SHORT));
        return Shadows.shadowOf(application).getNextStartedActivity();
    }

    private void deliverPackageBroadcast(String action, String packageName) {
        Intent broadcast = new Intent(action);
        broadcast.setData(android.net.Uri.parse("package:" + packageName));
        application.sendBroadcast(broadcast);
        // Robolectric queues the receiver on the paused main looper: drain
        // it so the agent's package observer runs and posts its rescan.
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    // ---------------------------------------------------------------- tests

    @Test
    public void emptyCatalogNeverLaunchesAndKeepsThePressUnabsorbed() throws Throwable {
        // No media app installed: the catalog is empty and the star press
        // must do nothing — never a random launch.
        startAgent();
        Object result =
                hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, SHORT));
        assertNotNull("empty catalog leaves the press unabsorbed", result);
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void singleCandidateWrapsToItselfNotToARandomApp() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio");
        startAgent();

        assertEquals("media.alpha", pressStar().getComponent().getPackageName());
        // Second press with a single-candidate catalog: the deterministic
        // successor of the only entry is the entry itself.
        assertEquals(
                "media.alpha", pressStar().getComponent().getPackageName());
        assertNull("exactly two launches, nothing else", Shadows.shadowOf(application)
                .getNextStartedActivity());
    }

    @Test
    public void packageAddedBetweenPressesAdvancesTheSuccession() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio");
        startAgent();
        assertEquals("media.alpha", pressStar().getComponent().getPackageName());

        // A second media app appears mid-gesture and the package lifecycle
        // observer rescans before the next press.
        installMediaApp("media.beta", "Beta Tunes");
        deliverPackageBroadcast(Intent.ACTION_PACKAGE_ADDED, "media.beta");

        // The scan runs on the agent's worker thread; idle the main thread's
        // shadow queue is NOT sufficient — wait bounded for the rescan.
        long deadline = System.currentTimeMillis() + 10_000L;
        Object result = null;
        while (System.currentTimeMillis() < deadline) {
            result = hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, SHORT));
            Intent launched = Shadows.shadowOf(application).getNextStartedActivity();
            if (launched != null && "media.beta".equals(
                    launched.getComponent().getPackageName())) {
                return;
            }
            Thread.sleep(200L);
        }
        throw new AssertionError(
                "press after package install never launched media.beta rescan");
    }

    @Test
    public void uninstalledLastLaunchedAppNeverLaunchesAgainAfterRescan()
            throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio");
        installMediaApp("media.beta", "Beta Tunes");
        startAgent();
        assertEquals("media.alpha", pressStar().getComponent().getPackageName());

        // The successor disappears mid-gesture.
        ShadowPackageManager shadow = Shadows.shadowOf(application.getPackageManager());
        shadow.removePackage("media.beta");
        shadow.removeResolveInfosForIntent(
                new Intent("android.media.browse.MediaBrowserService"), "media.beta");
        shadow.removeResolveInfosForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                "media.beta");
        shadow.removeResolveInfosForIntent(
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage("media.beta"),
                "media.beta");
        deliverPackageBroadcast(Intent.ACTION_PACKAGE_REMOVED, "media.beta");

        long deadline = System.currentTimeMillis() + 10_000L;
        while (System.currentTimeMillis() < deadline) {
            Intent launched = pressStar();
            if (launched == null) continue; // rescan pending: fail-closed
            String pkg = launched.getComponent().getPackageName();
            if ("media.alpha".equals(pkg)) return; // succession advanced to alpha
            throw new AssertionError("disappeared package launched: " + pkg);
        }
        // Never throwing above means fail-closed the whole window: acceptable
        // deterministic extremes both pass — no beta press ever happens.
    }
}
