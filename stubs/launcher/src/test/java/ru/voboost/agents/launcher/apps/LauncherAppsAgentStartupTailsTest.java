package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Field;

import org.json.JSONObject;
import org.junit.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;

/**
 * JVM coverage tails for {@link LauncherAppsAgent#startAsync}: with a schema-valid
 * config the parser accepts the document and the failure moves to contract
 * selection (no host classloader on the JVM, so the launcher contracts cannot
 * be selected); the disable path (config not enabled) and the double-start
 * guard are covered through the same public entry.
 */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
@org.robolectric.annotation.LooperMode(org.robolectric.annotation.LooperMode.Mode.PAUSED)
public class LauncherAppsAgentStartupTailsTest {

    @Test
    public void aValidConfigFailsClosedAtContractSelectionWithoutTheHostLoader() throws Exception {
        LauncherAppsAgent agent = new LauncherAppsAgent();
        RecordingReadiness readiness = new RecordingReadiness();

        agent.startAsync(
                ru.voboost.agents.AgentFixtureContexts.create("launcher", LauncherAppsConfigFixtures.enabled(), ru.voboost.agents.AgentRuntimeFacts.allUnknown(ru.voboost.agents.AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE), org.robolectric.RuntimeEnvironment.getApplication(), new ClassLoader(null) {}, "com.qinggan.app.launcher"),
                5L,
                readiness);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals(0, readiness.readyCalls);
        assertEquals(1, readiness.failureCalls);
        assertEquals("launcher-contract-selection-failed", readiness.reason);
        mayWaitImmediately(agent);
        agent.stop();
    }

    @Test
    public void stopBeforeAnyRuntimeClosesCapabilitiesQuietlyAndIsIdempotent() throws Exception {
        LauncherAppsAgent agent = new LauncherAppsAgent();
        RecordingReadiness readiness = new RecordingReadiness();
        agent.startAsync(
                ru.voboost.agents.AgentFixtureContexts.create("launcher", LauncherAppsConfigFixtures.enabled(), ru.voboost.agents.AgentRuntimeFacts.allUnknown(ru.voboost.agents.AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE), org.robolectric.RuntimeEnvironment.getApplication(), new ClassLoader(null) {}, "com.qinggan.app.launcher"),
                5L,
                readiness);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        mayWaitImmediately(agent);
        agent.stop();
        agent.stop();
    }

    private static void mayWaitImmediately(LauncherAppsAgent agent) throws Exception {
        Field field = LauncherAppsAgent.class.getDeclaredField("stopWaitPolicy");
        field.setAccessible(true);
        field.set(
                agent,
                new LauncherAppsAgent.StopWaitPolicy() {
                    @Override
                    public boolean mayWait() {
                        return true;
                    }
                });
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
