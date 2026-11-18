package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;

class LauncherAppsBootstrapLifecycleTest {
    @Test
    void realAgentStopRetriesPartialHookCleanupAndReleasesAuthorityOnlyAfterSuccess()
            throws Exception {
        final RetryableHookHandle retained = new RetryableHookHandle(3);
        LauncherAppsHookTransaction.InstallCleanupPending installFailure =
                org.junit.jupiter.api.Assertions.assertThrows(
                        LauncherAppsHookTransaction.InstallCleanupPending.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                LauncherAppsHookTransaction.install(
                                        new LauncherAppsHookTransaction.Installer() {
                                            @Override
                                            public HookHandle install(
                                                    Member member, HookMethod callback) {
                                                return "first".equals(member.getName())
                                                        ? retained
                                                        : notInstalled();
                                            }
                                        },
                                        Arrays.asList(hookRequest("first"), hookRequest("second")));
                            }
                        });
        final LauncherAppsRuntime runtime = new LauncherAppsRuntime(installFailure.transaction());
        final LauncherAppsAgent agent = new LauncherAppsAgent();
        final AgentContext context = AgentContext.create("launcher-apps", new JSONObject());
        final RecordingReadiness readiness = new RecordingReadiness();
        setField(agent, "agentContext", context);
        setField(agent, "readiness", readiness);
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

        @SuppressWarnings("unchecked")
        LauncherAppsBootstrapHandshake<LauncherAppsRuntime> handshake =
                (LauncherAppsBootstrapHandshake<LauncherAppsRuntime>)
                        field(agent, "bootstrapHandshake").get(agent);
        handshake.schedule();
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
                            public void start(LauncherAppsRuntime ignored) {
                                throw new IllegalStateException("startup-failed");
                            }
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
                            public void published(LauncherAppsRuntime owned)
                                    throws RuntimeException {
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

        assertTrue(retained.installed());
        assertEquals(0, readiness.readyCalls);
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.stop();
                    }
                });
        assertSame(context, field(agent, "agentContext").get(agent));
        assertSame(runtime, field(agent, "runtime").get(agent));
        assertSame(runtime, handshake.awaitStop(handshake.requestStop(), true).authority);

        assertDoesNotThrow(
                new Executable() {
                    @Override
                    public void execute() {
                        agent.stop();
                    }
                });
        assertFalse(retained.installed());
        assertNull(field(agent, "agentContext").get(agent));
        assertNull(field(agent, "runtime").get(agent));
        assertNull(handshake.awaitStop(handshake.requestStop(), true).authority);
        assertEquals(0, readiness.readyCalls);
        assertEquals(0, readiness.failureCalls);
    }

    @Test
    void constructorCutBeforeRuntimePublicationLeavesNoPreferenceArtifact() {
        final RecordingStateBackend backend = new RecordingStateBackend();
        LauncherAppsBootstrapHandshake<Object> handshake = new LauncherAppsBootstrapHandshake<>();
        handshake.schedule();
        final RecordingListener listener = new RecordingListener(false);
        LauncherAppsBootstrapTransaction<Object> transaction =
                new LauncherAppsBootstrapTransaction<>(
                        handshake,
                        new LauncherAppsBootstrapTransaction.Factory<Object>() {
                            @Override
                            public Object create() {
                                new LauncherAppsStateStore(backend);
                                throw new IllegalStateException("constructor-cut");
                            }
                        },
                        new LauncherAppsBootstrapTransaction.Starter<Object>() {
                            @Override
                            public void start(Object runtime) {}
                        },
                        new LauncherAppsBootstrapTransaction.Cleanup<Object>() {
                            @Override
                            public void cleanup(Object runtime) {}

                            @Override
                            public void cleanupWithoutRuntime() {}
                        },
                        new LauncherAppsBootstrapTransaction.Listener<Object>() {
                            @Override
                            public void published(Object runtime) {}

                            @Override
                            public void detached(Object runtime) {}

                            @Override
                            public void cleanupFailed(Object runtime, Throwable failure) {}

                            @Override
                            public void startupFailed(Throwable failure) {
                                listener.startupFailed(failure);
                            }
                        });

        transaction.run();

        assertEquals(1, listener.startupFailures);
        assertTrue(backend.values.isEmpty());
        assertEquals(0, backend.updateCalls);
        assertFalse(backend.deleted);
    }

    @Test
    void realAgentReportsInvalidConfigOnceBeforeAndroidHandlerBoundary() throws Exception {
        LauncherAppsAgent agent = new LauncherAppsAgent();
        RecordingReadiness readiness = new RecordingReadiness();

        agent.startAsync(
                AgentContext.create(
                        "launcher-apps", new JSONObject().put("unexpected", Boolean.TRUE)),
                17L,
                readiness);

        assertEquals(0, readiness.readyCalls);
        assertEquals(1, readiness.failureCalls);
        assertEquals("invalid-launcher-config-fields", readiness.reason);
        agent.onConfigChanged(new AgentConfig(new JSONObject(), true));
        assertEquals(1, readiness.failureCalls);
    }

    @Test
    void postReadyOperationalFailureNeverPublishesSecondReadinessTerminal() throws Exception {
        LauncherAppsAgent agent = new LauncherAppsAgent();
        RecordingReadiness readiness = new RecordingReadiness();
        setField(agent, "readiness", readiness);
        setField(agent, "agentContext", AgentContext.create("launcher-apps", new JSONObject()));

        Method ready = LauncherAppsAgent.class.getDeclaredMethod("reportReady", JSONObject.class);
        ready.setAccessible(true);
        ready.invoke(agent, new JSONObject());
        Method failed =
                LauncherAppsAgent.class.getDeclaredMethod(
                        "reportFailure", String.class, Throwable.class);
        failed.setAccessible(true);
        failed.invoke(agent, "post-ready-fault", new IllegalStateException("fault"));
        failed.invoke(agent, "duplicate-post-ready-fault", new IllegalStateException("fault-2"));

        assertEquals(1, readiness.readyCalls);
        assertEquals(0, readiness.failureCalls);
        assertTrue((Boolean) field(agent, "failureReported").get(agent));
    }

    @Test
    void failedCleanupRetainsSchedulerContextUntilSuccessfulCleanupReleasesIt() throws Exception {
        LauncherAppsAgent agent = new LauncherAppsAgent();
        AgentContext context = AgentContext.create("launcher-apps", new JSONObject());
        setField(agent, "agentContext", context);

        Method retain = LauncherAppsAgent.class.getDeclaredMethod("clearNonRetryReferences");
        retain.setAccessible(true);
        retain.invoke(agent);
        assertSame(context, field(agent, "agentContext").get(agent));

        Method release = LauncherAppsAgent.class.getDeclaredMethod("clearRetainedReferences");
        release.setAccessible(true);
        release.invoke(agent);
        assertNull(field(agent, "agentContext").get(agent));
    }

    @Test
    void stopDuringConstructionWaitsForCleanupAndLeavesNoPreferences() throws Exception {
        final LauncherAppsBootstrapHandshake<FakeRuntime> handshake =
                new LauncherAppsBootstrapHandshake<>();
        handshake.schedule();
        final FakeRuntime runtime = new FakeRuntime();
        final CountDownLatch factoryEntered = new CountDownLatch(1);
        final CountDownLatch allowConstruction = new CountDownLatch(1);
        final RecordingListener listener = new RecordingListener(false);
        final AtomicReference<Throwable> escaped = new AtomicReference<>();
        final LauncherAppsBootstrapTransaction<FakeRuntime> transaction =
                transaction(handshake, runtime, factoryEntered, allowConstruction, false, listener);
        Thread bootstrap =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    transaction.run();
                                } catch (Throwable failure) {
                                    escaped.set(failure);
                                }
                            }
                        });
        bootstrap.start();
        factoryEntered.await();

        LauncherAppsBootstrapHandshake.StopTicket ticket = handshake.requestStop();
        allowConstruction.countDown();
        LauncherAppsBootstrapHandshake.StopState<FakeRuntime> state =
                handshake.awaitStop(ticket, true);
        bootstrap.join();

        assertNull(escaped.get());
        assertFalse(state.inFlight);
        assertFalse(state.cleanupFailedWhileWaiting);
        assertNull(state.authority);
        assertTrue(runtime.backend.values.isEmpty());
        assertTrue(runtime.backend.deleted);
        assertEquals(1, runtime.cleanupCalls);
        assertEquals(0, listener.startupFailures);
    }

    @Test
    void startupAndCleanupFailureAreContainedRetainedAndRetryable() throws Exception {
        final LauncherAppsBootstrapHandshake<FakeRuntime> handshake =
                new LauncherAppsBootstrapHandshake<>();
        handshake.schedule();
        final FakeRuntime runtime = new FakeRuntime();
        runtime.cleanupFailuresRemaining = 1;
        final CountDownLatch factoryEntered = new CountDownLatch(1);
        final CountDownLatch allowConstruction = new CountDownLatch(0);
        final RecordingListener listener = new RecordingListener(true);
        final LauncherAppsBootstrapTransaction<FakeRuntime> transaction =
                transaction(handshake, runtime, factoryEntered, allowConstruction, true, listener);

        assertDoesNotThrow(
                new Executable() {
                    @Override
                    public void execute() {
                        transaction.run();
                    }
                });

        LauncherAppsBootstrapHandshake.StopTicket ticket = handshake.requestStop();
        LauncherAppsBootstrapHandshake.StopState<FakeRuntime> state =
                handshake.awaitStop(ticket, true);
        assertSame(runtime, state.authority);
        assertFalse(runtime.backend.values.isEmpty());
        assertEquals(1, listener.startupFailures);
        assertEquals(1, listener.cleanupFailures);
        assertEquals(1, listener.startupFailure.getSuppressed().length);

        runtime.cleanup();
        handshake.cleanupSucceeded(runtime);

        assertTrue(runtime.backend.values.isEmpty());
        assertTrue(runtime.backend.deleted);
        assertEquals(2, runtime.cleanupCalls);
        LauncherAppsBootstrapHandshake.StopState<FakeRuntime> retried =
                handshake.awaitStop(handshake.requestStop(), true);
        assertNull(retried.authority);
        assertNull(retried.cleanupFailure);
    }

    private static LauncherAppsBootstrapTransaction<FakeRuntime> transaction(
            LauncherAppsBootstrapHandshake<FakeRuntime> handshake,
            final FakeRuntime runtime,
            final CountDownLatch factoryEntered,
            final CountDownLatch allowConstruction,
            final boolean failStartup,
            RecordingListener listener) {
        return new LauncherAppsBootstrapTransaction<>(
                handshake,
                new LauncherAppsBootstrapTransaction.Factory<FakeRuntime>() {
                    @Override
                    public FakeRuntime create() throws Throwable {
                        factoryEntered.countDown();
                        allowConstruction.await();
                        runtime.createPreference();
                        return runtime;
                    }
                },
                new LauncherAppsBootstrapTransaction.Starter<FakeRuntime>() {
                    @Override
                    public void start(FakeRuntime ignored) {
                        if (failStartup) throw new IllegalStateException("startup-failed");
                    }
                },
                new LauncherAppsBootstrapTransaction.Cleanup<FakeRuntime>() {
                    @Override
                    public void cleanup(FakeRuntime owned) {
                        owned.cleanup();
                    }

                    @Override
                    public void cleanupWithoutRuntime() {}
                },
                listener);
    }

    private static final class FakeRuntime {
        final RecordingStateBackend backend = new RecordingStateBackend();
        final LauncherAppsStateStore stateStore = new LauncherAppsStateStore(backend);
        final LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("owner", "all_apps", 0);
        int cleanupFailuresRemaining;
        int cleanupCalls;

        void createPreference() {
            LinkedHashSet<String> tokens = new LinkedHashSet<>();
            tokens.add("added.package");
            stateStore.replaceOwnedTokens(bucket, tokens);
        }

        void cleanup() {
            cleanupCalls++;
            if (cleanupFailuresRemaining > 0) {
                cleanupFailuresRemaining--;
                throw new IllegalStateException("cleanup-failed");
            }
            stateStore.replaceOwnedTokens(bucket, java.util.Collections.<String>emptySet());
            stateStore.deleteBackingStoreIfEmpty();
        }
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        field(target, name).set(target, value);
    }

    private static LauncherAppsHookTransaction.Request hookRequest(String method) throws Exception {
        return new LauncherAppsHookTransaction.Request(
                LauncherAppsBootstrapLifecycleTest.class.getDeclaredMethod(method),
                new HookMethod() {});
    }

    private static HookHandle notInstalled() {
        return new HookHandle() {
            @Override
            public boolean installed() {
                return false;
            }

            @Override
            public void unhook() {}
        };
    }

    private static final class RetryableHookHandle implements HookHandle {
        private boolean installed = true;
        private int failuresRemaining;

        RetryableHookHandle(int failuresRemaining) {
            this.failuresRemaining = failuresRemaining;
        }

        @Override
        public boolean installed() {
            return installed;
        }

        @Override
        public void unhook() {
            if (failuresRemaining-- > 0) throw new IllegalStateException("unhook-failed");
            installed = false;
        }
    }

    private static void first() {}

    private static void second() {}

    private static Field field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class RecordingStateBackend implements LauncherAppsStateBackend {
        final Map<String, String> values = new HashMap<>();
        boolean deleted;
        int updateCalls;

        @Override
        public String get(String key) {
            return values.get(key);
        }

        @Override
        public Set<String> keys() {
            return new HashSet<>(values.keySet());
        }

        @Override
        public boolean update(Map<String, String> updates, Set<String> removals) {
            updateCalls++;
            values.putAll(updates);
            for (String removal : removals) values.remove(removal);
            return true;
        }

        @Override
        public boolean deleteStore() {
            deleted = true;
            return true;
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

    private static final class RecordingListener
            implements LauncherAppsBootstrapTransaction.Listener<FakeRuntime> {
        final boolean throwFromFailureCallback;
        int startupFailures;
        int cleanupFailures;
        Throwable startupFailure;

        RecordingListener(boolean throwFromFailureCallback) {
            this.throwFromFailureCallback = throwFromFailureCallback;
        }

        @Override
        public void published(FakeRuntime runtime) {}

        @Override
        public void detached(FakeRuntime runtime) {}

        @Override
        public void cleanupFailed(FakeRuntime runtime, Throwable failure) {
            cleanupFailures++;
        }

        @Override
        public void startupFailed(Throwable failure) {
            startupFailures++;
            startupFailure = failure;
            if (throwFromFailureCallback) throw new IllegalStateException("callback-failed");
        }
    }
}
