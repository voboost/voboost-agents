package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.lang.reflect.Method;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class HookCallbackTest {
    static final class Target {
        private final String name;

        Target(String name) {
            this.name = name;
        }

        public String original(String value) {
            return name + ":" + value;
        }

        public String throwing(String value) {
            throw new IllegalStateException(value);
        }
    }

    @Test
    void reentrantInvocationRetainsOuterReceiverAndArguments() throws Throwable {
        Method backup = Target.class.getMethod("original", String.class);
        HookCallback[] callback = new HookCallback[1];
        Target outer = new Target("outer");
        Target inner = new Target("inner");

        callback[0] =
                new HookCallback(
                        new HookMethod() {
                            @Override
                            protected void before(HookParam p) throws Throwable {
                                if ("outer-arg".equals(p.arg(0))) {
                                    assertEquals(
                                            "inner:inner-arg",
                                            callback[0].invoke(new Object[] {inner, "inner-arg"}));
                                    p.setResult(p.invokeOriginal(p.thiz(), p.arg(0)));
                                }
                            }
                        });
        callback[0].setBackup(backup);

        assertEquals("outer:outer-arg", callback[0].invoke(new Object[] {outer, "outer-arg"}));
    }

    @Test
    void concurrentInvocationsDoNotShareReceiverOrArguments() throws Exception {
        CountDownLatch entered = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        HookCallback callback =
                new HookCallback(
                        new HookMethod() {
                            @Override
                            protected void before(HookParam p) throws Throwable {
                                entered.countDown();
                                release.await();
                                Target target = (Target) p.thiz();
                                p.setResult(target.name + ":" + p.<String>arg(0));
                            }
                        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Object> first =
                    pool.submit(
                            new Callable<Object>() {
                                @Override
                                public Object call() {
                                    return invoke(callback, new Target("one"), "a");
                                }
                            });
            Future<Object> second =
                    pool.submit(
                            new Callable<Object>() {
                                @Override
                                public Object call() {
                                    return invoke(callback, new Target("two"), "b");
                                }
                            });
            assertTrue(entered.await(5, TimeUnit.SECONDS), "both callbacks must reach the barrier");
            release.countDown();

            assertEquals("one:a", first.get());
            assertEquals("two:b", second.get());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void staticArgumentZeroSkipsReservedReceiverSlot() throws Throwable {
        HookCallback callback =
                new HookCallback(
                        new HookMethod() {
                            @Override
                            protected void before(HookParam p) {
                                p.setResult(p.arg(0));
                            }
                        });

        assertEquals("value", callback.invoke(new Object[] {null, "value"}));
    }

    @Test
    void afterHookReplacesTheReturnedResult() throws Throwable {
        HookCallback callback =
                new HookCallback(
                        new HookMethod() {
                            @Override
                            protected void after(HookParam p) {
                                assertEquals("target:value", p.result());
                                p.setResult("replacement");
                            }
                        });
        callback.setBackup(Target.class.getMethod("original", String.class));

        assertEquals("replacement", callback.invoke(new Object[] {new Target("target"), "value"}));
    }

    @Test
    void afterCleanupRunsWithoutMaskingTheOriginalThrowable() throws Exception {
        boolean[] cleaned = {false};
        HookCallback callback =
                new HookCallback(
                        new HookMethod() {
                            @Override
                            protected void after(HookParam p) {
                                cleaned[0] = true;
                                assertTrue(p.throwable() instanceof IllegalStateException);
                                throw new IllegalArgumentException("cleanup");
                            }
                        });
        callback.setBackup(Target.class.getMethod("throwing", String.class));

        try {
            callback.invoke(new Object[] {new Target("target"), "original"});
            fail("original throwable must be rethrown");
        } catch (Throwable failure) {
            assertTrue(cleaned[0]);
            assertTrue(failure instanceof IllegalStateException);
            assertEquals("original", failure.getMessage());
            assertEquals(1, failure.getSuppressed().length);
            assertSame(IllegalArgumentException.class, failure.getSuppressed()[0].getClass());
        }
    }

    @Test
    void missingBackupFailsInsteadOfReturningNull() {
        HookCallback callback = new HookCallback(new HookMethod() {});

        try {
            callback.invoke(new Object[] {new Target("target"), "value"});
            fail("missing backup must fail");
        } catch (IllegalStateException expected) {
            // Expected fail-closed behavior.
        } catch (Throwable t) {
            fail("unexpected exception", t);
        }
    }

    @Test
    void nativeInstallationFailureReturnsUninstalledHandle() throws Exception {
        Method target = Target.class.getMethod("original", String.class);

        HookHandle handle = new HookEngine().hook(target, new HookMethod() {});

        assertFalse(handle.installed());
        handle.unhook();
        handle.unhook();
    }

    private static Object invoke(HookCallback callback, Target target, String value) {
        try {
            return callback.invoke(new Object[] {target, value});
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }
}
