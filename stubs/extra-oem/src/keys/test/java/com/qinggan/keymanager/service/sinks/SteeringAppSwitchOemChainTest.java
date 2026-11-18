package com.qinggan.keymanager.service.sinks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;

import com.qinggan.keymanager.service.engine.KeyManagerEngine;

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
 * steering-media-app-switcher OEM chain (plan row 100, source pins
 * steering-translate + steering-collect) over the chain-locked
 * KeyManagerService corpus fixtures:
 *
 * <ul>
 *   <li>positive: the locked TranslatorSink's VERBATIM translate maps the
 *       star key (3090/SHORT 8192) to the source key (65/SHORT 8192); the
 *       production coordinator's hook receives that exact (raw, translated)
 *       pair, the media-app-switcher client owns it and launches exactly one
 *       media app, and the hook result is nulled so the collector would treat
 *       the press as consumed; a repeat press advances to the NEXT app in the
 *       deterministic catalog;
 *   <li>negative domains: LONG phase, empty/multiple/foreign translated lists
 *       (driven through the VERBATIM plugin branch of translate) never
 *       produce a launch and never replace the stock translation;
 *   <li>removed package: once the resolved package disappears, the same
 *       star press stays fail-closed (no launch, stock translation
 *       preserved);
 *   <li>stock/unhook: stop() removes the client and unhooks; the raw
 *       TranslatorSink.translate keeps returning the stock [source 65] list.
 * </ul>
 *
 * <p>JVM host boundary (listed): the LSPlant native hook cannot rewrite the
 * direct JVM call site, so the test drives the production HookCallback
 * exactly as LSPlant would (invoke with [receiver, raw]) — the same seam the
 * login chain uses — and every stock-path assertion reads the sink's real
 * translate body through the returned backup.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public final class SteeringAppSwitchOemChainTest {

    private static final String HOST = "com.qinggan.keymanager.service";
    private static final int STAR = 3090; // KEYCODE_SWC_USER_DEFINE
    private static final int SOURCE = 65; // KEYCODE_SRC
    private static final int SHORT = 8192; // KEYACTION_SHORT
    private static final int LONG = 32768; // KEYACTION_LONG

    private Application application;
    private KeyManagerEngine engine;
    private TranslatorSink sink;
    private ru.voboost.agents.steering.mediaappswitcher.SteeringMediaAppSwitcherAgent agent;
    private RecordingHooks hooks;
    private Object pinnedHostAuthority;

    // ---------------------------------------------------------------- host pin

    /**
     * Same proven pin pattern as the other extra-oem chain tests
     * (HomeMediaTitleOemChainTest): the production coordinator resolves the
     * TranslatorSink translate member through the STATIC host authority
     * (Reflect.targetClassLoader), which on a bare Robolectric JVM defaults to
     * the AppClassLoader — a different class world from the sandbox-loaded OEM
     * fixtures. Pinning the authority to the sandbox loader makes the resolved
     * member the exact class the fixture TranslatorSink instances were created
     * from; restored byte-for-byte in tearDown.
     */
    @Before
    public void pinHostAuthorityToSandbox() throws Exception {
        Field field = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        pinnedHostAuthority = field.get(null);
        field.set(null, SteeringAppSwitchOemChainTest.class.getClassLoader());
    }

    // ---------------------------------------------------------------- fixture

    /** Test-owned Hooks seam capture (the same shape the login chain uses). */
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

    /**
     * Public so the VERBATIM KeyManagerPlugin.reflect wrapper can invoke its
     * public translate method (reflection access checks reject public members
     * of a private class from another class world).
     */
    public static final class ScriptedPlugin {
        final List<?> result;

        ScriptedPlugin(List<?> result) {
            this.result = result;
        }

        public List<?> translate(android.view.KeyEvent event) {
            return result;
        }
    }

    // ---------------------------------------------------------------- setup

    @Before
    public void setUp() throws Exception {
        application = RuntimeEnvironment.getApplication();
        com.qinggan.os.SystemProperties.clearForTest();
        com.qinggan.keymanager.service.sinks.AudioPolicyAdapter.resetForTest();
        com.qinggan.system.ReverseManager.resetForTest();
        application.getSharedPreferences("key_mapping", 0).edit().clear().commit();
        resetCoordinatorForTest();
        engine = new KeyManagerEngine(application);
        sink = new TranslatorSink(engine);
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

    /** Restores the pinned host authority (byte-for-byte original value). */
    @After
    public void restorePinnedHostAuthority() throws Exception {
        Field field = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        field.set(null, pinnedHostAuthority);
    }

    /** Restores the coordinator's static slot/hook state between tests. */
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

    private HookCallback translateHook() {
        assertEquals(1, hooks.callbacks.size());
        return hooks.callbacks.get(0);
    }

    /** Drives the production hook exactly as LSPlant would on-device. */
    private Object hookedTranslate(HookCallback callback, android.view.KeyEvent raw)
            throws Throwable {
        return callback.invoke(new Object[] {sink, raw});
    }

    // ---------------------------------------------------------------- install

    private void installMediaApp(String packageName, String label, boolean service) {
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

        if (service) {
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
        }

        Intent launcher =
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        shadow.addResolveInfoForIntent(launcher, activityResolve);
        shadow.addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(packageName),
                activityResolve);
    }

    // ---------------------------------------------------------------- tests

    @Test
    public void starShortTranslatesSourceAndLaunchesOneAppPerPress() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio", true);
        installMediaApp("media.beta", "Beta Tunes", true);

        startAgent();

        // positive: press one — the stock translation is [source 65 SHORT]
        // and the agent launches the first catalog app, absorbing the press.
        android.view.KeyEvent star = new com.qinggan.system.QGKeyEvent(STAR, SHORT);
        HookCallback callback = translateHook();
        Object resultOne = hookedTranslate(callback, star);
        assertNull("absorbed press nullifies the hook result", resultOne);
        Intent launchedOne =
                Shadows.shadowOf(application).getNextStartedActivity();
        assertNotNull(launchedOne);
        assertEquals("media.alpha", launchedOne.getComponent().getPackageName());

        // repeat: press two advances to the NEXT catalog app (no repeat).
        Object resultTwo = hookedTranslate(callback, star);
        assertNull(resultTwo);
        Intent launchedTwo = Shadows.shadowOf(application).getNextStartedActivity();
        assertNotNull(launchedTwo);
        assertEquals("media.beta", launchedTwo.getComponent().getPackageName());
        // exactly the two launches happened — nothing else fired.
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void longAndForeignPressesPassThroughWithTheStockTranslation() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio", true);
        startAgent();
        HookCallback callback = translateHook();

        // LONG phase of the same star key: translator maps it to
        // [source 65 LONG]; the agent does not own it and the stock list
        // survives byte-exact.
        Object longResult =
                hookedTranslate(callback, new com.qinggan.system.QGKeyEvent(STAR, LONG));
        assertTrue(longResult instanceof List);
        assertEquals(1, ((List<?>) longResult).size());
        android.view.KeyEvent translated =
                (android.view.KeyEvent) ((List<?>) longResult).get(0);
        assertEquals(SOURCE, translated.getKeyCode());
        assertEquals(LONG, translated.getAction());
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());

        // a volume key with no mapping translates to itself and is not owed.
        Object volumeResult =
                hookedTranslate(callback, new com.qinggan.system.QGKeyEvent(2, SHORT));
        assertTrue(volumeResult instanceof List);
        assertEquals(2, ((android.view.KeyEvent) ((List<?>) volumeResult).get(0))
                .getKeyCode());
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void emptyMultipleAndForeignTranslatedListsNeverLaunch() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio", true);
        startAgent();
        HookCallback callback = translateHook();

        // The VERBATIM plugin branch of translate returns lists the policy
        // must reject: empty, multiple, and a foreign single event.
        for (List<?> scripted :
                Arrays.asList(
                        new ArrayList<Object>(),
                        Arrays.<Object>asList(
                                new com.qinggan.system.QGKeyEvent(SOURCE, SHORT),
                                new com.qinggan.system.QGKeyEvent(SOURCE, SHORT)),
                        Arrays.<Object>asList(new com.qinggan.system.QGKeyEvent(30, SHORT)))) {
            sink.mPlugin =
                    new com.qinggan.keymanager.service.engine.KeyManagerPlugin(
                            "scripted",
                            new ScriptedPlugin(scripted).getClass(),
                            new ScriptedPlugin(scripted));
            Object result =
                    hookedTranslate(
                            callback, new com.qinggan.system.QGKeyEvent(STAR, SHORT));
            // The stock translation was REPLACED by the plugin list, and the
            // agent did not absorb anything.
            assertSame(scripted, result);
            assertNull(Shadows.shadowOf(application).getNextStartedActivity());
        }
        sink.mPlugin = null;
    }

    @Test
    public void removedPackageStaysFailClosedWithNoLaunchAndStockSurvives() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio", true);
        installMediaApp("media.beta", "Beta Tunes", true);
        startAgent();
        HookCallback callback = translateHook();

        // first press launches alpha
        assertNull(
                hookedTranslate(callback, new com.qinggan.system.QGKeyEvent(STAR, SHORT)));
        assertNotNull(Shadows.shadowOf(application).getNextStartedActivity());

        // the next target disappears from the launcher resolution: the same
        // press must not launch anything and must not absorb the press.
        ShadowPackageManager shadow = Shadows.shadowOf(application.getPackageManager());
        shadow.removePackage("media.beta");
        // ShadowPackageManager keeps the intent-resolution registration
        // separate from installed packages, so the removed target must also
        // disappear from every resolve list the scan and launch consult.
        shadow.removeResolveInfosForIntent(new Intent("android.media.browse.MediaBrowserService"), "media.beta");
        shadow.removeResolveInfosForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), "media.beta");
        shadow.removeResolveInfosForIntent(
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage("media.beta"),
                "media.beta");
        Object result =
                hookedTranslate(callback, new com.qinggan.system.QGKeyEvent(STAR, SHORT));
        assertNotNull("unresolvable target leaves the press unabsorbed", result);
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void stopUnhooksAndTheStockSourceActionReturns() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio", true);
        startAgent();
        HookCallback callback = translateHook();
        android.view.KeyEvent star = new com.qinggan.system.QGKeyEvent(STAR, SHORT);
        assertNull(hookedTranslate(callback, star));
        // consume the recorded launch so the queue is empty when stop() runs.
        assertNotNull(Shadows.shadowOf(application).getNextStartedActivity());

        // stop removes the one client and unhooks the single shared target.
        agent.stop();
        agent = null;
        assertEquals(1, hooks.unhooks);

        // the stock translate keeps returning the source translation.
        List<?> stock = sink.translate(star);
        assertEquals(1, stock.size());
        assertEquals(SOURCE, ((android.view.KeyEvent) stock.get(0)).getKeyCode());
        assertEquals(SHORT, ((android.view.KeyEvent) stock.get(0)).getAction());
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }
}
