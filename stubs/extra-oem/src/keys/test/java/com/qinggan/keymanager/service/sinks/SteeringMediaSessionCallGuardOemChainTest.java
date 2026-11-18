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
import android.content.pm.ServiceInfo;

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
import org.robolectric.shadows.ShadowTelecomManager;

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
 * steering-media-session call-state and negative-domain OEM chain coverage (GLM-02 task 2026-10-24,
 * same steering-translate source pin) over the chain-locked KeyManagerService corpus fixtures:
 *
 * <ul>
 *   <li>phone call pass-through: with ShadowTelecomManager.isInCall set, a NEXT/SHORT steering
 *       press is NOT absorbed even though a media controller session is registered in the shadow
 *       MediaSessionManager; the stock translation survives byte-exact and no transport action can
 *       fire (fail-closed call guard precedes session dispatch);
 *   <li>down/up/repeat phase domains on the star key: the VERBATIM TranslatorSink mapping table
 *       emits [65/4096] for the up phase and [65/small phases] for every mapped phase; only the
 *       SHORT phase ( starving 8192) tuple is owned by the media-app-switcher policy — every other
 *       phase passes through with no launch;
 *   <li>key repeats: identical consecutive SHORT presses each launch the successive catalog app
 *       (already covered) versus hold-phase events (4096/65536) that must never accumulate
 *       launches.
 * </ul>
 *
 * <p>JVM host boundary (listed): identical to the other steering chain tests — the LSPlant native
 * hook cannot rewrite a direct JVM call site, so the test drives the production HookCallback
 * exactly as LSPlant would (invoke with [receiver, raw]). The Robolectric MediaController obtained
 * from the shadow MediaSessionManager has a null transport lane on the JVM host; the assertions
 * therefore cover the call-guard branch and the selection boundary, not a recorded transport call.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public final class SteeringMediaSessionCallGuardOemChainTest {

    private static final String HOST = "com.qinggan.keymanager.service";
    private static final int STAR = 3090;
    private static final int SOURCE = 65;
    private static final int NEXT = 3;
    private static final int SHORT = 8192;
    private static final int PHASE_UP = 4096;
    private static final int PHASE_DOUBLE = 65536;

    private Application application;
    private TranslatorSink sink;
    private ru.voboost.agents.steering.mediaappswitcher.SteeringMediaAppSwitcherAgent appsAgent;
    private ru.voboost.agents.steering.mediasession.SteeringMediaSessionAgent sessionAgent;
    private RecordingHooks hooks;
    private Object pinnedHostAuthority;

    @Before
    public void pinHostAuthorityToSandbox() throws Exception {
        Field field = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        pinnedHostAuthority = field.get(null);
        field.set(null, SteeringMediaSessionCallGuardOemChainTest.class.getClassLoader());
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
    public void activeCallBlocksSessionDispatchAndKeepsTheStockTranslation() throws Throwable {
        startSessionAgent();

        // A live call is the strongest OEM passthrough: even with a session
        // registered in the shadow manager, IN_CALL must absorb nothing.
        ShadowTelecomManager telecom =
                Shadows.shadowOf(
                        (android.telecom.TelecomManager)
                                application.getSystemService(
                                        android.content.Context.TELECOM_SERVICE));
        telecom.setIsInCall(true);

        Object down = hookedTranslate(new com.qinggan.system.QGKeyEvent(NEXT, 4096));
        assertTrue("active call DOWN remains immediate stock", down instanceof List);
        assertEquals(4096, ((android.view.KeyEvent) ((List<?>) down).get(0)).getAction());
        Object result = hookedTranslate(new com.qinggan.system.QGKeyEvent(NEXT, SHORT));
        assertTrue("in-call press is not absorbed", result instanceof List);
        List<?> translated = (List<?>) result;
        assertEquals(1, translated.size());
        android.view.KeyEvent event = (android.view.KeyEvent) translated.get(0);
        assertEquals(NEXT, event.getKeyCode());
        assertEquals(SHORT, event.getAction());
        telecom.setIsInCall(false);
        assertNull(
                "outside a call DOWN waits for SHORT",
                hookedTranslate(new com.qinggan.system.QGKeyEvent(NEXT, 4096)));
        telecom.setIsInCall(true);
        List<?> replay = (List<?>) hookedTranslate(new com.qinggan.system.QGKeyEvent(NEXT, SHORT));
        assertEquals(2, replay.size());
        assertEquals(4096, ((android.view.KeyEvent) replay.get(0)).getAction());
        assertEquals(SHORT, ((android.view.KeyEvent) replay.get(1)).getAction());
        List<?> up = (List<?>) hookedTranslate(new com.qinggan.system.QGKeyEvent(NEXT, 65536));
        assertEquals(65536, ((android.view.KeyEvent) up.get(0)).getAction());
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void starUpAndDoublePhasesNeverLaunchAndKeepStockMappings() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio");
        startAppsAgent();

        // The VERBATIM mapping table has entries for every phase of the star
        // key (mappingAll). Only SHORT is owned; up (4096) and double (65536)
        // must pass through with their stock [65/phase] translation and no
        // activity launch.
        for (int phase : new int[] {PHASE_UP, PHASE_DOUBLE}) {
            Object result = hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, phase));
            assertTrue(result instanceof List);
            List<?> translated = (List<?>) result;
            assertEquals(1, translated.size());
            android.view.KeyEvent event = (android.view.KeyEvent) translated.get(0);
            assertEquals("stock target code for phase " + phase, SOURCE, event.getKeyCode());
            assertEquals("stock target phase preserved", phase, event.getAction());
        }
        assertNull(
                "no phase except SHORT may launch",
                Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void sessionAgentStopThenRestartReRegistersTheSharedHookSlot() throws Throwable {
        installMediaApp("media.alpha", "Alpha Radio");
        startAppsAgent();
        startSessionAgent();
        int targetsAfterStart = hooks.targets.size();

        // stop the session agent and start a NEW instance on the same slot:
        // the coordinator must accept the re-registration (slot free after
        // close) and install no second hook while the first is still there.
        sessionAgent.stop();
        ru.voboost.agents.steering.mediasession.SteeringMediaSessionAgent second =
                new ru.voboost.agents.steering.mediasession.SteeringMediaSessionAgent();
        second.start(
                AgentFixtureContexts.createWithHooks(
                        ru.voboost.agents.steering.mediasession.SteeringMediaSessionAgent.AGENT_ID,
                        new JSONObject(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        TranslatorSink.class.getClassLoader(),
                        HOST,
                        hooks));
        assertEquals(
                "re-registration installs no duplicate hook",
                targetsAfterStart,
                hooks.targets.size());
        // the star press is still absorbed exactly once by the app slot.
        assertNull(hookedTranslate(new com.qinggan.system.QGKeyEvent(STAR, SHORT)));
        assertNotNull(Shadows.shadowOf(application).getNextStartedActivity());
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
        second.stop();
    }
}
