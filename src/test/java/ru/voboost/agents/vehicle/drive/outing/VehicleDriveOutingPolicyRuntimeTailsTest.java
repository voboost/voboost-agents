package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.HookEngine;
import ru.voboost.reflect.Reflect;

/**
 * JVM coverage tails for {@link VehicleDriveOutingPolicyRuntime}: the
 * startAsync input gate, the already-started guard, and the main-thread
 * bootstrap degradation when the JVM cannot provide a Looper (the exact
 * fail-closed path a misbound host would take before preflight).
 */
class VehicleDriveOutingPolicyRuntimeTailsTest {

    @AfterEach
    void drainBootstrapThreads() {
        // The scheduler submit leaves no parked task on these paths; the
        // readiness was already claimed synchronously.
    }

    @Test
    void startAsyncRejectsEveryMissingInput() {
        final VehicleDriveOutingPolicyRuntime runtime = new VehicleDriveOutingPolicyRuntime();
        final AgentContext context = AgentContext.create("outing-policy", new JSONObject());
        assertThrows(IllegalArgumentException.class, start(runtime, null, 1L, noop()));
        assertThrows(IllegalArgumentException.class, start(runtime, context, 1L, null));
        assertThrows(IllegalArgumentException.class, start(runtime, context, -1L, noop()));
    }

    @Test
    void aJvmHostWithoutALooperFailsClosedBeforePreflight() throws Exception {
        final VehicleDriveOutingPolicyRuntime runtime = new VehicleDriveOutingPolicyRuntime();
        // A non-null android context unlocks the bootstrap, whose very first
        // platform call (Looper.getMainLooper) stubs out on the JVM: the
        // runtime must report main-bootstrap-dispatch-failed and return a
        // cancellable handle without ever scheduling a preflight.
        final CountDownLatch failed = new CountDownLatch(1);
        final AtomicReference<String> reason = new AtomicReference<>();
        AgentContext context = contextWithAndroidOverride("outing-policy");
        runtime.startAsync(
                context,
                1L,
                new AgentReadinessCallback() {
                    @Override
                    public void ready(JSONObject details) {}

                    @Override
                    public void failed(String failureReason, JSONObject details) {
                        reason.set(failureReason);
                        failed.countDown();
                    }
                });
        assertTrue(failed.await(3, TimeUnit.SECONDS), "the bootstrap failure must surface");
        assertEquals("main-bootstrap-dispatch-failed", reason.get());
        // A second start after the fail-closed bootstrap is refused.
        assertThrows(
                IllegalStateException.class,
                start(runtime, contextWithAndroidOverride("outing-policy"), 2L, noop()));
        runtime.stop();
        // Stopping twice is the logged already-stopped short-circuit.
        runtime.stop();
    }

    private static Executable start(
            final VehicleDriveOutingPolicyRuntime runtime,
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
                androidContextStub(),
                null,
                null);
    }

    private static android.content.Context androidContextStub() throws Exception {
        // Only the NON-NULL identity matters: every android.jar constructor
        // throws Stub! on the JVM, so the probe instance is materialized
        // without running any constructor at all.
        Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
        Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
        java.lang.reflect.Constructor<?> objectCtor = Object.class.getDeclaredConstructor();
        java.lang.reflect.Constructor<?> silent =
                (java.lang.reflect.Constructor<?>)
                        factoryClass
                                .getMethod(
                                        "newConstructorForSerialization",
                                        Class.class,
                                        java.lang.reflect.Constructor.class)
                                .invoke(
                                        factory,
                                        ru.voboost.agents.AgentProbeContext.class,
                                        objectCtor);
        silent.setAccessible(true);
        return (android.content.Context) silent.newInstance();
    }
}
