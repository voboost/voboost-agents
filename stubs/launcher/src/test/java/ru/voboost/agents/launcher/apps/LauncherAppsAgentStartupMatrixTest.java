package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.json.JSONObject;
import org.junit.Test;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;

/**
 * JVM coverage of {@link LauncherAppsAgent#startAsync} beyond the tails
 * suite: the null-argument guard, the double-start guard and the
 * android-context-unavailable lane, reached by driving the public entry with
 * a context whose android surface is a live probe. The success path requires
 * a main-looper Handler, which is a hard device boundary, so this suite
 * covers every branch up to it.
 */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
@org.robolectric.annotation.LooperMode(org.robolectric.annotation.LooperMode.Mode.PAUSED)
public class LauncherAppsAgentStartupMatrixTest {

    @Test
    public void nullInputsAreRejectedBeforeAnyStateIsTouched() throws Exception {
        final LauncherAppsAgent agent = new LauncherAppsAgent();
        final RecordingReadiness readiness = new RecordingReadiness();
        final AgentContext context =
                ru.voboost.agents.AgentFixtureContexts.create("launcher", LauncherAppsConfigFixtures.enabled(), ru.voboost.agents.AgentRuntimeFacts.allUnknown(ru.voboost.agents.AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE), org.robolectric.RuntimeEnvironment.getApplication(), new ClassLoader(null) {}, "com.qinggan.app.launcher");

        assertRejected(
                new Runnable() {
                    @Override
                    public void run() {
                        agent.startAsync(null, 5L, readiness);
                    }
                });
        assertRejected(
                new Runnable() {
                    @Override
                    public void run() {
                        agent.startAsync(context, 5L, null);
                    }
                });
        assertRejected(
                new Runnable() {
                    @Override
                    public void run() {
                        agent.startAsync(context, -1L, readiness);
                    }
                });
        assertNullField(agent, "agentContext");
        assertEquals(0, readiness.failureCalls);
    }

    @Test
    public void aFailedStartClearsItsSlotSoTheAgentCanBeRetried() throws Exception {
        final LauncherAppsAgent agent = new LauncherAppsAgent();
        final RecordingReadiness readiness = new RecordingReadiness();

        agent.startAsync(
                ru.voboost.agents.AgentFixtureContexts.create("launcher", LauncherAppsConfigFixtures.enabled(), ru.voboost.agents.AgentRuntimeFacts.allUnknown(ru.voboost.agents.AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE), org.robolectric.RuntimeEnvironment.getApplication(), new ClassLoader(null) {}, "com.qinggan.app.launcher"),
                5L,
                readiness);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        // The contract-selection failure claims the failure and clears the
        // retained references: the agent entry reflects that honestly by
        // becoming inert, not wedged.
        assertEquals("launcher-contract-selection-failed", readiness.reason);
        assertNullField(agent, "agentContext");

        // The double-start guard itself: while agentContext is set (a start
        // is pending), a second start is rejected with the exact reason.
        setField(agent, "agentContext", AgentContext.create("launcher", new JSONObject()));
        try {
            agent.startAsync(
                    ru.voboost.agents.AgentFixtureContexts.create("launcher", LauncherAppsConfigFixtures.enabled(), ru.voboost.agents.AgentRuntimeFacts.allUnknown(ru.voboost.agents.AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE), org.robolectric.RuntimeEnvironment.getApplication(), new ClassLoader(null) {}, "com.qinggan.app.launcher"),
                    6L,
                    readiness);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            throw new AssertionError("double start must be rejected");
        } catch (IllegalStateException expected) {
            assertEquals("launcher-already-started", expected.getMessage());
        }
        mayWaitImmediately(agent);
        agent.stop();
    }

    @Test
    public void missingAndroidContextFailsClosedWithTheExactReason() throws Exception {
        final LauncherAppsAgent agent = new LauncherAppsAgent();
        final RecordingReadiness readiness = new RecordingReadiness();

        // A context without an attached Android Application must fail before contract selection.
        agent.startAsync(
                AgentContext.create("launcher", LauncherAppsConfigFixtures.enabled()),
                5L,
                readiness);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        // The public async bootstrap reports the exact missing-Application boundary.
        assertEquals(1, readiness.failureCalls);
        assertEquals("android-context-unavailable", readiness.reason);
        assertTrue(field(agent, "failureReported").getBoolean(agent));
        mayWaitImmediately(agent);
        agent.stop();
    }

    @Test
    public void configChangeBeforeReadinessIsStoredWithoutReconcileRequests() throws Exception {
        final LauncherAppsAgent agent = new LauncherAppsAgent();
        // Emulate the stored-before-readiness state: started fields set, no
        // reconciler yet. onConfigChanged must store the config and log.
        setField(agent, "agentContext", AgentContext.create("launcher", new JSONObject()));

        agent.onConfigChanged(new AgentConfig(LauncherAppsConfigFixtures.enabled(), true));

        // No reconciler exists, so the change is only stored — no crash and
        // no readiness side effects; a later cleanup still clears everything.
        assertEquals(false, field(agent, "failureReported").getBoolean(agent));
        Method clear = LauncherAppsAgent.class.getDeclaredMethod("clearRetainedReferences");
        clear.setAccessible(true);
        clear.invoke(agent);
        assertNull(field(agent, "agentContext").get(agent));
    }

    @Test
    public void postFailureWithoutAMainHandlerPublishesDirectly() throws Exception {
        final LauncherAppsAgent agent = new LauncherAppsAgent();
        final RecordingReadiness readiness = new RecordingReadiness();
        setField(agent, "readiness", readiness);
        // mainHandler stays null: the postFailure lane must fall back to the
        // direct synchronous publication instead of a Handler dispatch.
        Method postFailure =
                LauncherAppsAgent.class.getDeclaredMethod(
                        "postFailure", String.class, Throwable.class);
        postFailure.setAccessible(true);
        postFailure.invoke(agent, "synthetic-failure", new IllegalStateException("boom"));

        assertEquals(1, readiness.failureCalls);
        assertEquals("synthetic-failure", readiness.reason);
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    private static void assertRejected(Runnable call) {
        try {
            call.run();
            throw new AssertionError("the call must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals("launcher-start-input-required", expected.getMessage());
        }
    }

    private static void assertNullField(LauncherAppsAgent agent, String name) throws Exception {
        assertNull(field(agent, name).get(agent));
    }

    private static void mayWaitImmediately(LauncherAppsAgent agent) throws Exception {
        setField(
                agent,
                "stopWaitPolicy",
                new LauncherAppsAgent.StopWaitPolicy() {
                    @Override
                    public boolean mayWait() {
                        return true;
                    }
                });
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        field(target, name).set(target, value);
    }

    private static Field field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static final class RecordingReadiness implements AgentReadinessCallback {
        int readyCalls;
        int failureCalls;
        String reason;

        @Override
        public void ready(JSONObject details) {
            readyCalls++;
        }

        @Override
        public void failed(String failureReason, JSONObject details) {
            failureCalls++;
            reason = failureReason;
        }
    }
}
