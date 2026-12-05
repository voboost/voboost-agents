package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.HookEngine;
import ru.voboost.reflect.Reflect;
import ru.voboost.ui.AgentUi;
import ru.voboost.ui.Registration;
import ru.voboost.ui.Show;
import ru.voboost.ui.State;

/**
 * JVM coverage tails for {@link VehicleDriveOutingSettingsRuntime}: the
 * startAsync input gate and the main-thread bootstrap degradation when the
 * JVM host has no Looper behind a live android context.
 */
class VehicleDriveOutingSettingsRuntimeTailsTest {
    @Test
    void stopRemovesTheMountAfterOverlappingPolicyRefreshes() throws Exception {
        VehicleDriveOutingSettingsRuntime runtime = new VehicleDriveOutingSettingsRuntime();
        String owner = VehicleDriveOutingAgent.AGENT_ID;
        AgentContext context = AgentContext.create(owner, new JSONObject());
        AgentUi original = context.ui();
        AtomicBoolean first = new AtomicBoolean(true);
        CountDownLatch firstPublished = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        setField(
                context,
                "ui",
                new AgentUi() {
                    @Override
                    public Show show(String surface, String tab) {
                        return original.show(surface, tab);
                    }

                    @Override
                    public Registration on(
                            String source, String key, java.util.function.Consumer<String> listener) {
                        if (first.compareAndSet(true, false)) {
                            firstPublished.countDown();
                            try {
                                assertTrue(releaseFirst.await(5, TimeUnit.SECONDS));
                            } catch (InterruptedException failure) {
                                Thread.currentThread().interrupt();
                                throw new AssertionError(failure);
                            }
                        }
                        return original.on(source, key, listener);
                    }
                });
        setField(runtime, "context", context);
        setField(runtime, "mutations", unusedMutations());
        setField(runtime, "running", true);
        java.lang.reflect.Field gate = runtime.getClass().getDeclaredField("editorGate");
        gate.setAccessible(true);
        ((ru.voboost.agents.AgentCallbackFence) gate.get(runtime)).open();
        FutureTask<Void> earlier =
                new FutureTask<>(
                        () -> {
                            runtime.onConfigChanged(
                                    new AgentConfig(new JSONObject().put("exit-target", "previous"), true));
                            return null;
                        });
        FutureTask<Void> later =
                new FutureTask<>(
                        () -> {
                            runtime.onConfigChanged(
                                    new AgentConfig(new JSONObject().put("above-speed", "keep"), true));
                            return null;
                        });
        Thread laterThread = new Thread(later, "later-outing-refresh");
        try {
            new Thread(earlier, "earlier-outing-refresh").start();
            assertTrue(firstPublished.await(3, TimeUnit.SECONDS), "first mount must be published");
            assertTrue(State.get().latest().stream().anyMatch(mount -> owner.equals(mount.owner())));
            laterThread.start();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (!later.isDone() && laterThread.getState() != Thread.State.BLOCKED
                    && System.nanoTime() < deadline) {
                Thread.sleep(1);
            }
            assertTrue(later.isDone() || laterThread.getState() == Thread.State.BLOCKED);
            releaseFirst.countDown();
            earlier.get(3, TimeUnit.SECONDS);
            later.get(3, TimeUnit.SECONDS);
            runtime.stop();
            assertTrue(State.get().latest().stream().noneMatch(mount -> owner.equals(mount.owner())),
                    "disabling Outing must remove the last published Settings row");
        } finally {
            releaseFirst.countDown();
            runtime.stop();
            VehicleDriveOutingUiPublication.publish(
                            original, VehicleDriveOutingPolicyConfig.original(), unusedMutations())
                    .close();
        }
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        java.lang.reflect.Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static VehicleDriveOutingMutationTracker unusedMutations() {
        return new VehicleDriveOutingMutationTracker(
                new VehicleDriveOutingMutationTracker.Host() {
                    public long now() {
                        return 0L;
                    }

                    public long emit(String key, String value) {
                        throw new AssertionError("unexpected write");
                    }

                    public String poll(long request) {
                        throw new AssertionError("unexpected read");
                    }

                    public boolean confirm(String acknowledgement) {
                        return false;
                    }

                    public void schedule(Runnable action) {}

                    public void cancel(Runnable action) {}

                    public void finished(boolean confirmed) {}
                });
    }

    @Test
    void readinessCanSynchronouslyStopTheSettingsRuntime() throws Exception {
        final VehicleDriveOutingSettingsRuntime runtime = new VehicleDriveOutingSettingsRuntime();
        java.lang.reflect.Field contextField = runtime.getClass().getDeclaredField("context");
        contextField.setAccessible(true);
        contextField.set(runtime, AgentContext.create("vehicle-drive-outing", new JSONObject()));
        java.lang.reflect.Field mutationsField = runtime.getClass().getDeclaredField("mutations");
        mutationsField.setAccessible(true);
        mutationsField.set(runtime, unusedMutations());
        java.lang.reflect.Field readinessField = runtime.getClass().getDeclaredField("readiness");
        readinessField.setAccessible(true);
        final java.util.concurrent.atomic.AtomicInteger ready =
                new java.util.concurrent.atomic.AtomicInteger();
        readinessField.set(
                runtime,
                new AgentReadinessCallback() {
                    @Override
                    public void ready(JSONObject details) {
                        runtime.stop();
                        ready.incrementAndGet();
                    }

                    @Override
                    public void failed(String reason, JSONObject details) {
                        throw new AssertionError(reason);
                    }
                });
        for (String fieldName : new String[] {"editorGate", "configGate"}) {
            java.lang.reflect.Field gate = runtime.getClass().getDeclaredField(fieldName);
            gate.setAccessible(true);
            ((ru.voboost.agents.AgentCallbackFence) gate.get(runtime)).open();
        }
        java.lang.reflect.Method bootstrap =
                runtime.getClass().getDeclaredMethod("bootstrapOnMain", long.class);
        bootstrap.setAccessible(true);
        try {
            bootstrap.invoke(runtime, 0L);
            assertEquals(1, ready.get());
            assertEquals(null, contextField.get(runtime));
            assertTrue(ru.voboost.ui.State.get().latest().isEmpty());
        } finally {
            runtime.stop();
        }
    }

    @Test
    void startAsyncRejectsEveryMissingInput() throws InterruptedException {
        final VehicleDriveOutingSettingsRuntime runtime = new VehicleDriveOutingSettingsRuntime();
        final AgentContext context = AgentContext.create("outing-settings", new JSONObject());
        assertThrows(
                IllegalArgumentException.class,
                start(runtime, null, 1L, noop()),
                "outing-settings-start-input-required");
        assertThrows(
                IllegalArgumentException.class,
                start(runtime, context, 1L, null),
                "outing-settings-start-input-required");
        assertThrows(
                IllegalArgumentException.class,
                start(runtime, context, -1L, noop()),
                "outing-settings-start-input-required");
        // Null android context fails closed before the Looper probe.
        CountDownLatch unavailable = new CountDownLatch(1);
        AtomicReference<String> reason = new AtomicReference<>();
        runtime.startAsync(context, 1L, failed(reason, unavailable));
        reasonCheck(unavailable, reason, "android-context-unavailable");
        runtime.stop();
    }

    @Test
    void aJvmHostWithoutALooperFailsClosedBeforePreflight() throws Exception {
        final VehicleDriveOutingSettingsRuntime runtime = new VehicleDriveOutingSettingsRuntime();
        final CountDownLatch failed = new CountDownLatch(1);
        final AtomicReference<String> reason = new AtomicReference<>();
        runtime.startAsync(
                contextWithAndroidOverride("outing-settings"), 1L, failed(reason, failed));
        reasonCheck(failed, reason, "main-bootstrap-dispatch-failed");
        // Stopping the failed runtime twice stays silent.
        runtime.stop();
        runtime.stop();
    }

    private static AgentReadinessCallback failed(
            final AtomicReference<String> reason, final CountDownLatch latch) {
        return new AgentReadinessCallback() {
            @Override
            public void ready(JSONObject details) {}

            @Override
            public void failed(String failureReason, JSONObject details) {
                reason.set(failureReason);
                latch.countDown();
            }
        };
    }

    private static void reasonCheck(
            CountDownLatch latch, AtomicReference<String> reason, String expected)
            throws InterruptedException {
        assertTrue(latch.await(3, TimeUnit.SECONDS), "the failure must surface");
        assertEquals(expected, reason.get());
    }

    private static Executable start(
            final VehicleDriveOutingSettingsRuntime runtime,
            final AgentContext context,
            final long generation,
            final AgentReadinessCallback callback) {
        return new Executable() {
            @Override
            public void execute() {
                runtime.startAsync(context, generation, callback);
            }
        };
    }

    private static AgentReadinessCallback noop() {
        return new AgentReadinessCallback() {
            @Override
            public void ready(JSONObject details) {}

            @Override
            public void failed(String reason, JSONObject details) {}
        };
    }

    private static AgentContext contextWithAndroidOverride(String agentId) throws Exception {
        Constructor<AgentContext> constructor =
                AgentContext.class.getDeclaredConstructor(
                        String.class,
                        AgentConfig.class,
                        AgentRuntimeFacts.class,
                        HookEngine.class,
                        AgentScheduler.class,
                        Reflect.class,
                        android.content.Context.class,
                        ClassLoader.class,
                        String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(
                agentId,
                new AgentConfig(new JSONObject(), true),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                new HookEngine(agentId),
                new AgentScheduler(agentId),
                new Reflect(),
                silentProbeContext(),
                null,
                null);
    }

    private static android.content.Context silentProbeContext() throws Exception {
        Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
        Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
        Constructor<?> objectCtor = Object.class.getDeclaredConstructor();
        Constructor<?> silent =
                (Constructor<?>)
                        factoryClass
                                .getMethod(
                                        "newConstructorForSerialization",
                                        Class.class,
                                        Constructor.class)
                                .invoke(
                                        factory,
                                        ru.voboost.agents.AgentProbeContext.class,
                                        objectCtor);
        silent.setAccessible(true);
        return (android.content.Context) silent.newInstance();
    }
}
