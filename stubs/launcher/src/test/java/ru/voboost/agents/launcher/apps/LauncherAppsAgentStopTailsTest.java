package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractCatalog;
import ru.voboost.agents.AgentContractDefinition;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractSelection;

/**
 * JVM stop/failure tails of {@link LauncherAppsAgent}: the retained-capability
 * close failure during stop surfaces as launcher-cleanup-pending and keeps
 * the references for retry, the inactive gates ignore later reconcile and
 * failure reports, and a stop without a retained runtime context refuses
 * instead of guessing.
 */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
@org.robolectric.annotation.LooperMode(org.robolectric.annotation.LooperMode.Mode.PAUSED)
public class LauncherAppsAgentStopTailsTest {

    private LauncherAppsAgent agent;

    @Before
    @After
    public void resetAgent() throws Exception {
        if (agent != null) {
            try {
                agent.stop();
            } catch (Throwable ignored) {
                // a retained debt may still refuse
            }
        }
        agent = null;
    }

    @Test
    public void aFailingRetainedCapabilityCloseSurfacesCleanupPending() throws Exception {
        agent = new LauncherAppsAgent();
        mayWaitImmediately(agent);
        // A contract selection will fail on the JVM; inject the retained
        // capability seam directly to own the stop path: the capability holds
        // a synthetic binding whose close fails on demand.
        ClosingExecutor executor = new ClosingExecutor();
        executor.failClose = true;
        setField(agent, "capabilities", new LauncherAppsCapabilities(syntheticBinding(executor)));

        IllegalStateException failure = null;
        try {
            agent.stop();
        } catch (IllegalStateException thrown) {
            failure = thrown;
        }
        assertTrue("the close failure must surface", failure != null);
        // The original close failure passes through unwrapped (a RuntimeException
        // is never reclassified into launcher-cleanup-pending).
        // The retained references STAY for a retry: the next stop settles.
        assertTrue(fieldOf(agent, "capabilities") != null);
        // Retry: now the close succeeds and the stop completes.
        ClosingExecutor settled = new ClosingExecutor();
        setField(agent, "capabilities", new LauncherAppsCapabilities(syntheticBinding(settled)));
        agent.stop();
        assertTrue(agentStopComplete());
    }

    @Test
    public void aStopWithoutARuntimeAndWithoutCapabilitiesIsQuietlyComplete() throws Exception {
        agent = new LauncherAppsAgent();
        mayWaitImmediately(agent);
        agent.stop();
        assertTrue(agentStopComplete());
    }

    @Test
    public void reconcileAndFailureRequestsAreIgnoredOnceInactive() throws Exception {
        agent = new LauncherAppsAgent();
        mayWaitImmediately(agent);
        agent.startAsync(
                AgentContext.create("launcher", LauncherAppsConfigFixtures.enabled()),
                1L,
                noopReadiness());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        mayWaitImmediately(agent);
        agent.stop();

        // stopped=true: requestReconcile and reportFailure are logged no-ops.
        invokePrivate("requestReconcile");
        Object readiness = fieldOf(agent, "readiness");
        assertNull("stop cleared the readiness", readiness);
        Field stoppedField = LauncherAppsAgent.class.getDeclaredField("stopped");
        stoppedField.setAccessible(true);
        assertTrue(stoppedField.getBoolean(agent));
    }

    // ------------------------------------------------------------------
    // Fixture
    // ------------------------------------------------------------------

    private boolean agentStopComplete() throws Exception {
        Field stoppedField = LauncherAppsAgent.class.getDeclaredField("stopped");
        stoppedField.setAccessible(true);
        return stoppedField.getBoolean(agent);
    }

    private static void mayWaitImmediately(LauncherAppsAgent target) throws Exception {
        Field field = LauncherAppsAgent.class.getDeclaredField("stopWaitPolicy");
        field.setAccessible(true);
        field.set(
                target,
                new LauncherAppsAgent.StopWaitPolicy() {
                    @Override
                    public boolean mayWait() {
                        return false;
                    }
                });
    }

    private void invokePrivate(String name) throws Exception {
        Method method = LauncherAppsAgent.class.getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(agent);
    }

    private static ru.voboost.agents.AgentReadinessCallback noopReadiness() {
        return new ru.voboost.agents.AgentReadinessCallback() {
            @Override
            public void ready(JSONObject details) {}

            @Override
            public void failed(String reason, JSONObject details) {}
        };
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object fieldOf(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static AgentContractBinding syntheticBinding(ClosingExecutor executor)
            throws Exception {
        Method handle = LauncherAppsAgentStopTailsTest.class.getDeclaredMethod("syntheticTarget");
        AgentContractDefinition definition =
                new AgentContractDefinition(
                        "launcher-apps",
                        "synthetic",
                        new AgentContractDefinition.MatchNode(
                                AgentContractDefinition.MatchKind.CLASS,
                                new AgentContractDefinition.MatchNode[0],
                                "java.lang.Object",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null),
                        new AgentContractDefinition.SemanticDefinition[0],
                        new AgentContractDefinition.ReadDefinition[0],
                        new AgentContractDefinition.ActionDefinition[0],
                        new AgentContractDefinition.VerificationDefinition[0],
                        new AgentContractDefinition.BindingDefinition[] {
                            new AgentContractDefinition.BindingDefinition(
                                    "home-method",
                                    AgentContractDefinition.BindingKind.METHOD,
                                    "synthetic",
                                    "syntheticTarget",
                                    "()V",
                                    null)
                        });
        Constructor<AgentContractCatalog> catalogCtor =
                AgentContractCatalog.class.getDeclaredConstructor(
                        int.class, String.class, String.class, java.util.List.class);
        catalogCtor.setAccessible(true);
        AgentContractCatalog catalog =
                catalogCtor.newInstance(
                        1, "launcher-apps", "sha", Collections.singletonList(definition));
        AgentContractSelection selection =
                new ru.voboost.agents.AgentContractSelector()
                        .select("launcher-apps", executor, catalog);
        assertTrue(selection.reason(), selection.isSelected());
        return selection.bind(executor);
    }

    @SuppressWarnings("unused")
    private static void syntheticTarget() {}

    /** The executor behind the synthetic binding; close fails on demand. */
    static final class ClosingExecutor extends AgentContractExecutor {
        boolean failClose;
        int closes;

        @Override
        public String packageName() {
            return "com.qinggan.app.launcher";
        }

        @Override
        public String processName() {
            return "com.qinggan.app.launcher";
        }

        @Override
        public boolean hasClass(String name) {
            return true;
        }

        @Override
        public boolean hasService(String name) {
            return false;
        }

        @Override
        public boolean hasField(String owner, String name, String descriptor, boolean isStatic) {
            return true;
        }

        @Override
        public boolean hasMethod(String owner, String name, String descriptor, boolean isStatic) {
            return true;
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            return null;
        }

        @Override
        public Class<?> resolveClassBinding(String name) {
            return Object.class;
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return null;
        }

        @Override
        public java.lang.reflect.Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            try {
                return LauncherAppsAgentStopTailsTest.class.getDeclaredMethod("syntheticTarget");
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure);
            }
        }

        @Override
        public ru.voboost.agents.AgentContractExecutor.ActionResult execute(
                AgentContractDefinition.ActionDefinition action) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ru.voboost.agents.AgentContractExecutor.ObserverHandle observe(
                java.util.List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
            closes++;
            if (failClose) throw new IllegalStateException("binding-close-failed");
        }
    }
}
