package com.qinggan.keymanager.service.sinks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;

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

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * steering-media-session OEM chain (plan row 101, the same steering-translate / steering-collect
 * source pins) over the chain-locked KeyManagerService corpus fixtures:
 *
 * <ul>
 *   <li>two clients together: both production steering agents share the ONE TranslatorSink hook; a
 *       star press is absorbed by the media-app slot before the media-session slot runs, while an
 *       unmapped media key (NEXT 3/SHORT) passes the app slot untouched and reaches the
 *       media-session client (its adapter identifies the event; the JVM lane has no
 *       MediaSessionManager shadow, so the production dispatch is verified fail-closed — no session
 *       is selected and the stock translation survives byte-exact);
 *   <li>no duplicate action: one press produces at most one absorbed launch and never both slots;
 *   <li>unrelated source mapping preserved: a volume key translates to itself and no slot owns it;
 *   <li>stop one client keeps the other registered: closing the media-session registration leaves
 *       the shared hook installed for the media-app client (star still launches); closing the last
 *       client unhooks the single shared target and the stock translation returns.
 * </ul>
 *
 * <p>JVM host boundary (listed): the LSPlant native hook cannot rewrite the direct JVM call site,
 * so the test drives the production HookCallback exactly as LSPlant would (invoke with [receiver,
 * raw]). The media-session MediaSessionManager dispatch observable is unavailable on the
 * Robolectric host; the chain therefore asserts the fail-closed pass-through contract (manager
 * unavailable → no supported session → nothing absorbed), NOT a recorded transport action.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public final class SteeringMediaSessionOemChainTest {

    private static final String HOST = "com.qinggan.keymanager.service";
    private static final int STAR = 3090;
    private static final int SOURCE = 65;
    private static final int NEXT = 3;
    private static final int VOLUME_UP = 2;
    private static final int SHORT = 8192;

    private Application application;
    private TranslatorSink sink;
    private ru.voboost.agents.steering.mediaappswitcher.SteeringMediaAppSwitcherAgent appsAgent;
    private ru.voboost.agents.steering.mediasession.SteeringMediaSessionAgent sessionAgent;
    private RecordingHooks hooks;
    private Object pinnedHostAuthority;

    /**
     * Same proven pin pattern as the other extra-oem chain tests (HomeMediaTitleOemChainTest): the
     * production coordinator resolves the TranslatorSink translate member through the STATIC host
     * authority (Reflect.targetClassLoader), which on a bare Robolectric JVM defaults to the
     * AppClassLoader — a different class world from the sandbox-loaded OEM fixtures. Pinning the
     * authority to the sandbox loader makes the resolved member the exact class the fixture
     * TranslatorSink instances were created from; restored byte-for-byte in tearDown.
     */
    @Before
    public void pinHostAuthorityToSandbox() throws Exception {
        Field field = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        pinnedHostAuthority = field.get(null);
        field.set(null, SteeringMediaSessionOemChainTest.class.getClassLoader());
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
                        new com.qinggan.keymanager.service.engine.KeyManagerEngine(application));
        hooks = new RecordingHooks();
        appsAgent = new ru.voboost.agents.steering.mediaappswitcher.SteeringMediaAppSwitcherAgent();
        sessionAgent = new ru.voboost.agents.steering.mediasession.SteeringMediaSessionAgent();
    }

    @After
    public void tearDown() throws Exception {
        if (appsAgent != null) appsAgent.stop();
        if (sessionAgent != null) sessionAgent.stop();
        resetCoordinatorForTest();
    }

    /** Restores the pinned host authority (byte-for-byte original value). */
    @After
    public void restorePinnedHostAuthority() throws Exception {
        Field field = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        field.set(null, pinnedHostAuthority);
    }

    private static void resetCoordinatorForTest() throws Exception {
        Class<?> coordinator =
                Class.forName(
                        "ru.voboost.agents.steering" + ".SteeringTranslatorSinkHookCoordinator");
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

    private void startAppsAgent() throws Throwable {
        appsAgent.start(
                AgentFixtureContexts.createWithHooks(
                        ru.voboost.agents.steering.mediaappswitcher.SteeringMediaAppSwitcherAgent
                                .AGENT_ID,
                        new JSONObject(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        TranslatorSink.class.getClassLoader(),
                        HOST,
                        hooks));
    }

    private void startSessionAgent() throws Throwable {
        sessionAgent.start(
                AgentFixtureContexts.createWithHooks(
                        ru.voboost.agents.steering.mediasession.SteeringMediaSessionAgent.AGENT_ID,
                        new JSONObject(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        TranslatorSink.class.getClassLoader(),
                        HOST,
                        hooks));
    }

    private Object hookedTranslate(android.view.KeyEvent raw) throws Throwable {
        assertEquals("the two clients share ONE TranslatorSink hook", 1, hooks.callbacks.size());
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

        // The steering scanner only admits packages exposing an exported
        // MediaBrowserService, so the fixture must register that resolve
        // exactly like the app-switcher chain test does.
        android.content.pm.ServiceInfo serviceInfo = new android.content.pm.ServiceInfo();
        serviceInfo.packageName = packageName;
        serviceInfo.name = packageName + ".MediaBrowser";
        serviceInfo.enabled = true;
        serviceInfo.exported = true;
        serviceInfo.applicationInfo = appInfo;
        ResolveInfo serviceResolve = new ResolveInfo();
        serviceResolve.serviceInfo = serviceInfo;
        shadow.addResolveInfoForIntent(
                new Intent("android.media.browse.MediaBrowserService"), serviceResolve);

        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        shadow.addResolveInfoForIntent(launcher, activityResolve);
        shadow.addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(packageName),
                activityResolve);
    }

    // ---------------------------------------------------------------- tests

    @Test
    public void starUsesCurrentSharedSelectionAndDurableClearAfterStartup() throws Throwable {
        installMediaApp("media.alpha", "Alpha");
        installMediaApp("media.beta", "Beta");
        installMediaApp("media.gamma", "Gamma");
        final String[] selected = {"media.alpha"};
        Field source = appsAgent.getClass().getDeclaredField("activeSource");
        source.setAccessible(true);
        source.set(
                appsAgent,
                ru.voboost.agents.media.apps.MediaAppsActiveSource.over(
                        new ru.voboost.agents.media.apps.MediaAppsActiveSource.Backend() {
                            @Override
                            public String get(String owner, String key) {
                                return selected[0];
                            }

                            @Override
                            public boolean set(String owner, String key, String value) {
                                selected[0] = value;
                                return true;
                            }
                        }));
        startAppsAgent();
        assertNull(hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, SHORT)));
        assertEquals(
                "media.beta",
                Shadows.shadowOf(application)
                        .getNextStartedActivity()
                        .getComponent()
                        .getPackageName());
        // An independent media-apps click moves back to Alpha after startup.
        selected[0] = "media.alpha";
        assertNull(hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, SHORT)));
        assertEquals(
                "media.beta",
                Shadows.shadowOf(application)
                        .getNextStartedActivity()
                        .getComponent()
                        .getPackageName());
        selected[0] = "";
        assertNull(hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, SHORT)));
        assertEquals(
                "media.alpha",
                Shadows.shadowOf(application)
                        .getNextStartedActivity()
                        .getComponent()
                        .getPackageName());
    }

    @Test
    public void bothShareOneHookAndTheStarIsAbsorbedExactlyOnce() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio");
        startAppsAgent();
        startSessionAgent();

        // the two registrations share the single translate hook
        assertEquals(1, hooks.targets.size());
        assertEquals("translate", hooks.targets.get(0).getName());

        // a star press: the app slot absorbs it and launches; the session
        // slot never re-consumes the same press.
        Object result = hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, SHORT));
        assertNull("the star press is absorbed by the app slot", result);
        Intent launched = Shadows.shadowOf(application).getNextStartedActivity();
        assertNotNull(launched);
        assertEquals("media.alpha", launched.getComponent().getPackageName());
        assertNull(
                "no duplicate action fired",
                Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void unMappedMediaKeyPassesTheAppSlotToTheSessionFailClosedBoundary() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio");
        startAppsAgent();
        startSessionAgent();

        // NEXT 3/SHORT has no mapping table entry: the stock translation is
        // the event itself. The app slot does not own it; the session
        // client's adapter identifies NEXT and attempts the media-session
        // dispatch, which on the JVM host fails closed (no supported
        // session) — so the press is NOT absorbed and the stock translation
        // survives byte-exact.
        Object result = hookedTranslate(new com.qinggan.system.QGKeyEvent(NEXT, SHORT));
        assertTrue(result instanceof List);
        List<?> translated = (List<?>) result;
        assertEquals(1, translated.size());
        android.view.KeyEvent event = (android.view.KeyEvent) translated.get(0);
        assertEquals(NEXT, event.getKeyCode());
        assertEquals(SHORT, event.getAction());
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void unrelatedSourceMappingIsPreserved() throws Throwable {
        startSessionAgent();

        // the volume key maps to itself; neither slot owns it and the exact
        // stock list comes back.
        Object result = hookedTranslate(new com.qinggan.system.QGKeyEvent(VOLUME_UP, SHORT));
        assertTrue(result instanceof List);
        assertEquals(VOLUME_UP, ((android.view.KeyEvent) ((List<?>) result).get(0)).getKeyCode());
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void stoppingOneClientKeepsTheOtherRegisteredAndTheLastUnhooks() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio");
        startAppsAgent();
        startSessionAgent();

        // stop the session client: the shared hook must stay installed for
        // the app client — the star still launches and nothing unhooks yet.
        sessionAgent.stop();
        sessionAgent = null;
        assertEquals(0, hooks.unhooks);
        assertNull(hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, SHORT)));
        assertNotNull(Shadows.shadowOf(application).getNextStartedActivity());

        // stop the last client: the ONE shared target unhooks exactly once
        // and the stock translation returns.
        appsAgent.stop();
        appsAgent = null;
        assertEquals(1, hooks.unhooks);
        List<?> stock = sink.translate(new com.qinggan.system.QGKeyEvent(STAR, SHORT));
        assertEquals(1, stock.size());
        assertEquals(SOURCE, ((android.view.KeyEvent) stock.get(0)).getKeyCode());
    }
}
