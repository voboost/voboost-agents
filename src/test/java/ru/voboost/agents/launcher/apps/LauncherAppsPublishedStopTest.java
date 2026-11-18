package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;

/** JVM stop-path coverage for the published LauncherAppsAgent runtime. */
class LauncherAppsPublishedStopTest {

    @Test
    void stopAfterPublicationCleansRuntimeAndClearsRetainedReferences() throws Exception {
        final LauncherAppsAgent agent = new LauncherAppsAgent();
        final AgentContext context = AgentContext.create("launcher-apps", new JSONObject());
        final RecordingReadiness readiness = new RecordingReadiness();

        published(agent, context);
        final LauncherAppsRuntime runtime = runtime(agent);

        setField(
                agent,
                "mainCleanupExecutor",
                new LauncherAppsAgent.MainCleanupExecutor() {
                    @Override
                    public void run(AgentContext ignored, Runnable action) {
                        action.run();
                    }
                });
        setField(
                agent,
                "stopWaitPolicy",
                new LauncherAppsAgent.StopWaitPolicy() {
                    @Override
                    public boolean mayWait() {
                        return true;
                    }
                });

        agent.stop();

        assertTrue(field(agent, "stopped").getBoolean(agent));
        assertNull(field(agent, "agentContext").get(agent), "retained references must clear");
        assertNull(field(agent, "runtime").get(agent), "the published runtime must detach");
        assertEquals(0, readiness.readyCalls);
        assertEquals(0, readiness.failureCalls);
    }

    @Test
    void reportClaimedFailurePublishesTerminalFaultToTheOwnerAfterReadiness() throws Exception {
        final LauncherAppsAgent agent = new LauncherAppsAgent();
        final AgentContext context = AgentContext.create("launcher-apps", new JSONObject());
        final RecordingReadiness readiness = new RecordingReadiness();

        setField(agent, "readiness", readiness);
        setField(agent, "agentContext", context);
        final CountingProxy reporter = new CountingProxy();
        setField(context, "faultReporter", reporter.proxy());
        Method ready = LauncherAppsAgent.class.getDeclaredMethod("reportReady", JSONObject.class);
        ready.setAccessible(true);
        ready.invoke(agent, new JSONObject());
        assertEquals(1, readiness.readyCalls);

        Method failed =
                LauncherAppsAgent.class.getDeclaredMethod(
                        "reportFailure", String.class, Throwable.class);
        failed.setAccessible(true);
        failed.invoke(agent, "post-ready-fault", new IllegalStateException("fault"));

        // The post-ready path never publishes a readiness failure; it reports the terminal fault.
        assertEquals(1, readiness.readyCalls);
        assertEquals(0, readiness.failureCalls);
        assertTrue(field(agent, "failureReported").getBoolean(agent));
        assertEquals(1, reporter.terminal);
    }

    private static void published(LauncherAppsAgent agent, AgentContext context) throws Exception {
        setField(agent, "agentContext", context);
        // Drive the real Bootstrap transaction found in startAsync, but with a test runtime.
        @SuppressWarnings("unchecked")
        LauncherAppsBootstrapHandshake<LauncherAppsRuntime> handshake =
                (LauncherAppsBootstrapHandshake<LauncherAppsRuntime>)
                        field(agent, "bootstrapHandshake").get(agent);
        handshake.schedule();
        // A transaction with one installed fixture handle; runtime cleanup unhooks it.
        final LauncherAppsRuntime runtime =
                new LauncherAppsRuntime(
                        LauncherAppsHookTransaction.install(
                                new LauncherAppsHookTransaction.Installer() {
                                    @Override
                                    public HookHandle install(Member member, HookMethod callback) {
                                        return new FixedHookHandle();
                                    }
                                },
                                java.util.Collections.singletonList(
                                        new LauncherAppsHookTransaction.Request(
                                                LauncherAppsAgent.class.getDeclaredMethod("stop"),
                                                new HookMethod() {}))));
        new LauncherAppsBootstrapTransaction<>(
                        handshake,
                        new LauncherAppsBootstrapTransaction.Factory<LauncherAppsRuntime>() {
                            @Override
                            public LauncherAppsRuntime create() {
                                return runtime;
                            }
                        },
                        new LauncherAppsBootstrapTransaction.Starter<LauncherAppsRuntime>() {
                            @Override
                            public void start(LauncherAppsRuntime ignored) {}
                        },
                        new LauncherAppsBootstrapTransaction.Cleanup<LauncherAppsRuntime>() {
                            @Override
                            public void cleanup(LauncherAppsRuntime owned) {
                                owned.stop();
                            }

                            @Override
                            public void cleanupWithoutRuntime() {}
                        },
                        new LauncherAppsBootstrapTransaction.Listener<LauncherAppsRuntime>() {
                            @Override
                            public void published(LauncherAppsRuntime owned) {
                                try {
                                    setField(agent, "runtime", owned);
                                } catch (Exception failure) {
                                    throw new RuntimeException(failure);
                                }
                            }

                            @Override
                            public void detached(LauncherAppsRuntime owned) {}

                            @Override
                            public void cleanupFailed(
                                    LauncherAppsRuntime owned, Throwable failure) {}

                            @Override
                            public void startupFailed(Throwable failure) {}
                        })
                .run();
        setField(agent, "runtime", runtime);
    }

    private static LauncherAppsRuntime runtime(LauncherAppsAgent agent) throws Exception {
        return (LauncherAppsRuntime) field(agent, "runtime").get(agent);
    }

    private static final class FailingRuntimePoison {
        boolean inRuntimeCleanup;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        field(target, name).set(target, value);
    }

    private static Field field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static final class FixedHookHandle implements HookHandle {
        private boolean installed = true;

        @Override
        public boolean installed() {
            return installed;
        }

        @Override
        public void unhook() {
            installed = false;
        }
    }

    private static final class CountingProxy {
        int terminal;

        Object proxy() throws Exception {
            ClassLoader loader = AgentContext.class.getClassLoader();
            Class<?> iface =
                    Class.forName("ru.voboost.agents.AgentContext$FaultReporter", false, loader);
            return java.lang.reflect.Proxy.newProxyInstance(
                    loader,
                    new Class<?>[] {iface},
                    new java.lang.reflect.InvocationHandler() {
                        @Override
                        public Object invoke(
                                Object proxy, java.lang.reflect.Method method, Object[] args) {
                            if ("report".equals(method.getName()) && Boolean.TRUE.equals(args[4])) {
                                terminal++;
                            }
                            return null;
                        }
                    });
        }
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
        public void failed(String value, JSONObject details) {
            failureCalls++;
            reason = value;
        }
    }
}
