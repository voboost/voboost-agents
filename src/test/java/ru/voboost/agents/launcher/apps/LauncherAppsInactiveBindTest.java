package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentCallbackFence;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Real HookCallback dispatch protects only registered identities while terminal cleanup is queued. */
class LauncherAppsInactiveBindTest {
    public static final class Adapter {
        public List<Object> beans;
        public Object item;
        public final AtomicInteger originals = new AtomicInteger();

        Adapter(Object bean) {
            beans = Collections.singletonList(bean);
        }

        public Object bind(Object holder, int position) {
            originals.incrementAndGet();
            return beans.get(position);
        }
    }

    @Test
    void backgroundFenceWhileMainBeforeIsBlockedNeverExposesOwnedBean() throws Exception {
        LauncherAppsRuntime runtime = runtime();
        Object owned = new Object();
        register(runtime, owned);
        Adapter adapter = new Adapter(owned);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger after = new AtomicInteger();
        HookCallback callback =
                callback(
                        runtime,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) throws Throwable {
                                entered.countDown();
                                assertTrue(release.await(3, TimeUnit.SECONDS));
                            }

                            @Override
                            protected void after(HookParam param) {
                                after.incrementAndGet();
                            }
                        });
        AtomicReference<Object> result = new AtomicReference<>("not-called");
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread main =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    result.set(callback.invoke(new Object[] {adapter, null, 0}));
                                } catch (Throwable thrown) {
                                    failure.set(thrown);
                                }
                            }
                        });
        main.start();
        try {
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            runtime.fenceMutations("first-cause");
            release.countDown();
            main.join(3000);
            assertFalse(main.isAlive());
            assertNull(failure.get());
            assertNull(result.get());
            assertEquals(0, adapter.originals.get());
            assertEquals(0, after.get(), "real HookCallback skips after when before is terminal");
        } finally {
            release.countDown();
            main.join(3000);
        }
    }

    @Test
    void inactiveUnknownBeanPassesThroughEvenWhenEqualToRegisteredBean() throws Throwable {
        LauncherAppsRuntime runtime = runtime();
        Object owned = new EqualBean();
        register(runtime, owned);
        Object unknown = new EqualBean();
        Adapter adapter = new Adapter(unknown);
        AtomicInteger delegate = new AtomicInteger();
        HookCallback callback =
                callback(
                        runtime,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                delegate.incrementAndGet();
                            }
                        });
        runtime.fenceMutations("failed");
        assertSame(unknown, callback.invoke(new Object[] {adapter, null, 0}));
        assertEquals(1, adapter.originals.get());
        assertEquals(0, delegate.get());
    }

    @Test
    void inactiveKnownBeanIsTerminalBeforeDelegateAndOriginal() throws Throwable {
        LauncherAppsRuntime runtime = runtime();
        Object owned = new Object();
        register(runtime, owned);
        Adapter adapter = new Adapter(owned);
        HookCallback callback =
                callback(
                        runtime,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                fail("fenced delegate");
                            }
                        });
        runtime.fenceMutations("first");
        runtime.fenceMutations("second");
        assertNull(callback.invoke(new Object[] {adapter, null, 0}));
        assertEquals(0, adapter.originals.get());
        Field first = LauncherAppsRuntime.class.getDeclaredField("firstFailureReason");
        first.setAccessible(true);
        assertEquals("first", first.get(runtime));
    }

    @Test
    void healthyPassThroughRetainsExactOriginalResultAndAfter() throws Throwable {
        LauncherAppsRuntime runtime = runtime();
        Object bean = new Object();
        Adapter adapter = new Adapter(bean);
        AtomicInteger after = new AtomicInteger();
        HookCallback callback =
                callback(
                        runtime,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam param) {
                                assertSame(bean, param.result());
                                after.incrementAndGet();
                            }
                        });
        assertSame(bean, callback.invoke(new Object[] {adapter, null, 0}));
        assertEquals(1, adapter.originals.get());
        assertEquals(1, after.get());
    }

    @Test
    void healthyManagedBindKeepsItsTerminalResult() throws Throwable {
        LauncherAppsRuntime runtime = runtime();
        Object owned = new Object();
        register(runtime, owned);
        Adapter adapter = new Adapter(owned);
        Object managed = new Object();
        HookCallback callback =
                callback(
                        runtime,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                param.setResult(managed);
                            }

                            @Override
                            protected void after(HookParam param) {
                                fail("short circuit skips after");
                            }
                        });
        assertSame(managed, callback.invoke(new Object[] {adapter, null, 0}));
        assertEquals(0, adapter.originals.get());
    }

    @Test
    void failureAlreadyMarkedByBeforeRemainsExactWhenLifecycleIsFenced() throws Throwable {
        LauncherAppsRuntime runtime = runtime();
        Object owned = new Object();
        register(runtime, owned);
        Adapter adapter = new Adapter(owned);
        IllegalStateException original = new IllegalStateException("original-failure");
        HookCallback callback =
                callback(
                        runtime,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                param.setThrowable(original);
                                runtime.fenceMutations("before-failed");
                            }
                        });
        assertSame(
                original,
                assertThrows(
                        IllegalStateException.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                callback.invoke(new Object[] {adapter, null, 0});
                            }
                        }));
        assertEquals(0, adapter.originals.get());
    }

    private static LauncherAppsRuntime runtime() throws Exception {
        Constructor<LauncherAppsHookTransaction> constructor =
                LauncherAppsHookTransaction.class.getDeclaredConstructor(List.class);
        constructor.setAccessible(true);
        LauncherAppsRuntime runtime =
                new LauncherAppsRuntime(constructor.newInstance(Collections.emptyList()));
        Field field = LauncherAppsRuntime.class.getDeclaredField("callbackFence");
        field.setAccessible(true);
        ((AgentCallbackFence) field.get(runtime)).open();
        return runtime;
    }

    private static void register(LauncherAppsRuntime runtime, Object bean) throws Exception {
        Field field = LauncherAppsRuntime.class.getDeclaredField("registry");
        field.setAccessible(true);
        ((LauncherAppsItemRegistry) field.get(runtime))
                .register(
                        bean,
                        new LauncherAppsInstalledAppDescriptor(
                                "installed.pkg", "installed.pkg/.Main", "App", 1),
                        1);
    }

    private static HookCallback callback(LauncherAppsRuntime runtime, HookMethod delegate)
            throws Exception {
        HookMethod shield =
                runtime
                .new OwnedBinderHook(
                        delegate, Adapter.class.getField("beans"), Adapter.class.getField("item"));
        HookMethod selected = runtime.installationCallback(shield);
        assertSame(
                shield,
                selected,
                "production installer must never fence the outer identity shield");
        Method target = Adapter.class.getMethod("bind", Object.class, int.class);
        Constructor<HookCallback> constructor =
                HookCallback.class.getDeclaredConstructor(
                        HookMethod.class, java.lang.reflect.Member.class);
        constructor.setAccessible(true);
        HookCallback callback = constructor.newInstance(selected, target);
        callback.setBackup(target);
        return callback;
    }

    private static final class EqualBean {
        @Override
        public boolean equals(Object other) {
            return other instanceof EqualBean;
        }

        @Override
        public int hashCode() {
            return 1;
        }
    }
}
