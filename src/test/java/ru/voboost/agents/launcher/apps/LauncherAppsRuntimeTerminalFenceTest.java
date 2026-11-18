package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentCallbackFence;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/**
 * Terminal-fence semantics of the launcher runtime that the JVM test seam can
 * observe end to end: one terminal callback fault per lifecycle, fenced
 * mutations reported inactive, cleanup failures accumulated with suppressed
 * causes, and retry authority retained until cleanup completes.
 */
class LauncherAppsRuntimeTerminalFenceTest {
    @Test
    void aSecondCallbackFailureAfterTheClaimedTerminalFaultStopsPublishing() throws Throwable {
        final AtomicInteger faults = new AtomicInteger();
        LauncherAppsRuntime runtime = runtime(faults);
        HookParam param = new FakeParam(null);

        runtime.fencedCallback(
                        new HookMethod() {
                            @Override
                            protected void before(HookParam hookParam) {
                                throw new IllegalStateException("contained-callback-failure");
                            }
                        })
                .dispatchBefore(param);
        assertEquals(1, faults.get(), "exactly one terminal fault must be published");
        assertTrue(runtime.mutationsFenced(), "the first failure must fence this lifecycle");

        runtime.fencedCallback(
                        new HookMethod() {
                            @Override
                            protected void after(HookParam hookParam) {
                                throw new IllegalStateException("later-callback-failure");
                            }
                        })
                .dispatchAfter(param);
        assertEquals(
                1,
                faults.get(),
                "a late callback failure on the fenced generation must not publish again");
    }

    @Test
    void fencedMutationsRejectReconcileBeforeReachingOemCode() throws Exception {
        final LauncherAppsRuntime runtime = new LauncherAppsRuntime(emptyHookTransaction());
        runtime.fenceMutations();
        assertTrue(runtime.mutationsFenced());
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                runtime.reconcile(new LauncherAppsConfig(), null, 0L);
                            }
                        });
        assertEquals("launcher-runtime-inactive", rejected.getMessage());
    }

    @Test
    void stopRetainsRetryAuthorityWhileCleanupFailsAndCompletesOnRetry() throws Exception {
        final AtomicInteger drains = new AtomicInteger();
        AtomicHooks hooks = new AtomicHooks();
        LauncherAppsRuntime runtime =
                new LauncherAppsRuntime(
                        hooks.transaction(),
                        new LauncherAppsRuntime.CallbackDrainer() {
                            @Override
                            public void drain() {
                                if (drains.getAndIncrement() == 0) {
                                    throw new IllegalStateException("callback-still-in-flight");
                                }
                            }
                        });
        // Stop drains first: hooks retain protection while a callback is still in flight.
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.stop();
                    }
                });
        assertEquals(0, unhooksOf(hooks), "failed drain must retain the hooks");
        assertFalse(runtimeCompletedStop(runtime));

        runtime.stop();
        assertEquals(1, unhooksOf(hooks), "retry closes hooks only after the drain succeeds");
        assertTrue(runtimeCompletedStop(runtime));
        assertEquals(2, drains.get());

        runtime.stop();
        assertEquals(2, drains.get(), "a completed stop must stay observable as already-stopped");
    }

    private static int unhooksOf(AtomicHooks hooks) {
        return hooks.unhooks.get();
    }

    private static boolean runtimeCompletedStop(LauncherAppsRuntime runtime) throws Exception {
        Field pending = LauncherAppsRuntime.class.getDeclaredField("cleanupPending");
        pending.setAccessible(true);
        return !pending.getBoolean(runtime);
    }

    @Test
    void appendCleanupFailureKeepsTheFirstFailureAndSuppressesTheSecond() {
        IllegalStateException first = new IllegalStateException("unregister-failed");
        RuntimeException second = new RuntimeException("drain-failed");

        RuntimeException single = LauncherAppsRuntime.appendCleanupFailure(null, second);
        assertSame(second, single);

        RuntimeException combined = LauncherAppsRuntime.appendCleanupFailure(first, second);
        assertSame(first, combined);
        assertEquals(1, first.getSuppressed().length);
        assertSame(second, first.getSuppressed()[0]);

        RuntimeException repeated = LauncherAppsRuntime.appendCleanupFailure(first, first);
        assertSame(first, repeated);
        assertEquals(
                1,
                first.getSuppressed().length,
                "appending the same failure must not suppress itself");
    }

    @Test
    void appendCleanupFailureWrapsCheckedCleanupFailures() {
        Exception checked = new Exception("hooks-close-failed");
        RuntimeException wrapped = LauncherAppsRuntime.appendCleanupFailure(null, checked);
        assertEquals("launcher-runtime-cleanup-failed", wrapped.getMessage());
        assertSame(checked, wrapped.getCause());
    }

    private static LauncherAppsRuntime runtime(final AtomicInteger faults) throws Exception {
        LauncherAppsRuntime runtime = new LauncherAppsRuntime(emptyHookTransaction());
        Field fence = LauncherAppsRuntime.class.getDeclaredField("callbackFence");
        fence.setAccessible(true);
        ((AgentCallbackFence) fence.get(runtime)).open();
        Field requester = LauncherAppsRuntime.class.getDeclaredField("reconcileRequester");
        requester.setAccessible(true);
        requester.set(
                runtime,
                new LauncherAppsRuntime.ReconcileRequester() {
                    @Override
                    public void request() {}

                    @Override
                    public void fail(String reason) {
                        assertEquals("launcher-hook-callback-failed", reason);
                        faults.incrementAndGet();
                    }
                });
        return runtime;
    }

    private static LauncherAppsHookTransaction emptyHookTransaction() throws Exception {
        AtomicHooks hooks = new AtomicHooks();
        return hooks.transaction();
    }

    /** Handle list whose test transaction actually unhooks on close. */
    private static final class AtomicHooks {
        final java.util.concurrent.atomic.AtomicBoolean installed =
                new java.util.concurrent.atomic.AtomicBoolean(true);
        final AtomicInteger unhooks = new AtomicInteger();

        LauncherAppsHookTransaction transaction() throws Exception {
            Constructor<LauncherAppsHookTransaction> constructor =
                    LauncherAppsHookTransaction.class.getDeclaredConstructor(java.util.List.class);
            constructor.setAccessible(true);
            ArrayList<HookHandle> handles = new ArrayList<>();
            handles.add(
                    new HookHandle() {
                        @Override
                        public boolean installed() {
                            return installed.get();
                        }

                        @Override
                        public void unhook() {
                            unhooks.incrementAndGet();
                            installed.set(false);
                        }
                    });
            return constructor.newInstance(handles);
        }
    }

    private static final class FakeParam implements HookParam {
        private Object result;
        private Throwable throwable;

        FakeParam(Throwable originalFailure) {
            this.throwable = originalFailure;
        }

        @Override
        public Object thiz() {
            return null;
        }

        @Override
        public Object[] args() {
            return new Object[] {null};
        }

        @Override
        public Object result() {
            return result;
        }

        @Override
        public void setResult(Object r) {
            result = r;
        }

        @Override
        public Throwable throwable() {
            return throwable;
        }

        @Override
        public void setThrowable(Throwable t) {
            throwable = t;
        }

        @Override
        public Object invokeOriginal(Object... args) {
            return null;
        }
    }
}
