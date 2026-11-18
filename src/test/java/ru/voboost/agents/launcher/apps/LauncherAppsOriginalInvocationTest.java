package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentCallbackFence;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

class LauncherAppsOriginalInvocationTest {
    public static void throwFatalFromOem() {
        throw FATAL_FROM_OEM;
    }

    private static final ThreadDeath FATAL_FROM_OEM = new ThreadDeath();

    @Test
    void reflectiveOemInvocationRethrowsFatalInvocationTargetCause() throws Exception {
        Method invoke =
                LauncherAppsRuntime.class.getDeclaredMethod(
                        "invoke", Method.class, Object.class, Object[].class);
        invoke.setAccessible(true);
        Method oem = LauncherAppsOriginalInvocationTest.class.getMethod("throwFatalFromOem");

        InvocationTargetException wrapper =
                assertThrows(
                        InvocationTargetException.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                invoke.invoke(null, oem, null, new Object[0]);
                            }
                        });

        assertSame(FATAL_FROM_OEM, wrapper.getCause());
    }

    @Test
    void explicitOriginalFailureRunsOncePropagatesSameThrowableAndClaimsOneFault()
            throws Throwable {
        RuntimeException oemFailure = new IllegalStateException("oem-failure");
        FakeParam param = new FakeParam(oemFailure);
        AtomicInteger faults = new AtomicInteger();
        LauncherAppsRuntime runtime = runtime(faults);

        runtime.fencedCallback(
                        new HookMethod() {
                            @Override
                            protected void before(HookParam hookParam) throws Throwable {
                                LauncherAppsRuntime.invokeOriginalTerminally(hookParam);
                            }
                        })
                .dispatchBefore(param);

        assertEquals(1, param.originalCalls);
        assertSame(oemFailure, param.throwable);
        assertEquals(1, faults.get());

        runtime.fencedCallback(
                        new HookMethod() {
                            @Override
                            protected void before(HookParam hookParam) throws Throwable {
                                throw new IllegalArgumentException("later-agent-failure");
                            }
                        })
                .dispatchBefore(new FakeParam(null));
        assertEquals(1, faults.get(), "the lifecycle may claim only one terminal fault");
    }

    @Test
    void agentFailureBeforeExplicitOriginalLeavesHookAsNormalPassThrough() throws Throwable {
        AtomicInteger faults = new AtomicInteger();
        LauncherAppsRuntime runtime = runtime(faults);
        FakeParam param = new FakeParam(null);

        runtime.fencedCallback(
                        new HookMethod() {
                            @Override
                            protected void before(HookParam hookParam) {
                                throw new IllegalStateException("agent-failure-before-original");
                            }
                        })
                .dispatchBefore(param);

        assertEquals(0, param.originalCalls);
        assertNull(param.throwable);
        assertNull(param.result);
        assertEquals(1, faults.get());
    }

    @Test
    void explicitOriginalSuccessRemainsTerminalWhenPostWorkFails() throws Throwable {
        AtomicInteger faults = new AtomicInteger();
        LauncherAppsRuntime runtime = runtime(faults);
        FakeParam param = new FakeParam(null);

        runtime.fencedCallback(
                        new HookMethod() {
                            @Override
                            protected void before(HookParam hookParam) throws Throwable {
                                LauncherAppsRuntime.invokeOriginalTerminally(hookParam);
                                throw new IllegalStateException("post-original-failure");
                            }
                        })
                .dispatchBefore(param);

        assertEquals(1, param.originalCalls);
        assertEquals("original-result", param.result);
        assertNull(param.throwable);
        assertEquals(1, faults.get());
    }

    @Test
    void fatalCallbackFailurePropagatesWithoutClaimingLifecycleFault() throws Exception {
        AtomicInteger faults = new AtomicInteger();
        LauncherAppsRuntime runtime = runtime(faults);
        ThreadDeath fatal = new ThreadDeath();

        ThreadDeath propagated =
                assertThrows(
                        ThreadDeath.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                runtime.fencedCallback(
                                                new HookMethod() {
                                                    @Override
                                                    protected void before(HookParam hookParam) {
                                                        throw fatal;
                                                    }
                                                })
                                        .dispatchBefore(new FakeParam(null));
                            }
                        });

        assertSame(fatal, propagated);
        assertEquals(0, faults.get());
    }

    @Test
    void fatalLifecycleFaultPublicationPropagatesInsteadOfBeingReportedAndSwallowed()
            throws Exception {
        LauncherAppsRuntime runtime = runtime(new AtomicInteger());
        ThreadDeath fatal = new ThreadDeath();
        setRequester(
                runtime,
                new LauncherAppsRuntime.ReconcileRequester() {
                    @Override
                    public void request() {}

                    @Override
                    public void fail(String reason) {
                        throw fatal;
                    }
                });

        ThreadDeath propagated =
                assertThrows(
                        ThreadDeath.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                runtime.fencedCallback(
                                                new HookMethod() {
                                                    @Override
                                                    protected void before(HookParam hookParam) {
                                                        throw new IllegalStateException(
                                                                "contained-callback-failure");
                                                    }
                                                })
                                        .dispatchBefore(new FakeParam(null));
                            }
                        });

        assertSame(fatal, propagated);
    }

    private static LauncherAppsRuntime runtime(final AtomicInteger faults) throws Exception {
        LauncherAppsRuntime runtime = new LauncherAppsRuntime(emptyHookTransaction());
        Field fence = LauncherAppsRuntime.class.getDeclaredField("callbackFence");
        fence.setAccessible(true);
        ((AgentCallbackFence) fence.get(runtime)).open();
        setRequester(
                runtime,
                new LauncherAppsRuntime.ReconcileRequester() {
                    @Override
                    public void request() {}

                    @Override
                    public void fail(String reason) {
                        faults.incrementAndGet();
                    }
                });
        return runtime;
    }

    private static void setRequester(
            LauncherAppsRuntime runtime, LauncherAppsRuntime.ReconcileRequester requester)
            throws Exception {
        Field field = LauncherAppsRuntime.class.getDeclaredField("reconcileRequester");
        field.setAccessible(true);
        field.set(runtime, requester);
    }

    private static LauncherAppsHookTransaction emptyHookTransaction() throws Exception {
        Constructor<LauncherAppsHookTransaction> constructor =
                LauncherAppsHookTransaction.class.getDeclaredConstructor(java.util.List.class);
        constructor.setAccessible(true);
        return constructor.newInstance(new ArrayList<HookHandle>());
    }

    private static final class FakeParam implements HookParam {
        private final Throwable originalFailure;
        private int originalCalls;
        private Object result;
        private Throwable throwable;

        FakeParam(Throwable originalFailure) {
            this.originalFailure = originalFailure;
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
        public void setResult(Object result) {
            this.result = result;
        }

        @Override
        public Throwable throwable() {
            return throwable;
        }

        @Override
        public void setThrowable(Throwable throwable) {
            this.throwable = throwable;
        }

        @Override
        public Object invokeOriginal(Object... arguments) throws Throwable {
            originalCalls++;
            if (originalFailure != null) throw originalFailure;
            return "original-result";
        }
    }
}
