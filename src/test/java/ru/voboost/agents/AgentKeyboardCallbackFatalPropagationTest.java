package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.keyboard.en.KeyboardEnAgent;
import ru.voboost.agents.keyboard.ru.KeyboardRuAgent;

class AgentKeyboardCallbackFatalPropagationTest {
    @Test
    void keyboardEnCallbackRethrowsVmFatalBeforeChangingLifecycleState() throws Exception {
        assertFatalPropagation(new KeyboardEnAgent(), new SyntheticVirtualMachineError());
        assertFatalPropagation(new KeyboardEnAgent(), new ThreadDeath());
    }

    @Test
    void keyboardRuCallbackRethrowsVmFatalBeforeChangingLifecycleState() throws Exception {
        assertFatalPropagation(new KeyboardRuAgent(), new SyntheticVirtualMachineError());
        assertFatalPropagation(new KeyboardRuAgent(), new ThreadDeath());
    }

    @Test
    void keyboardEnActivationFatalReleasesSchedulerCleanupStateWithoutReadinessFailure()
            throws Exception {
        assertActivationFatalCleanup(new KeyboardEnAgent());
    }

    @Test
    void keyboardRuActivationFatalReleasesSchedulerCleanupStateWithoutReadinessFailure()
            throws Exception {
        assertActivationFatalCleanup(new KeyboardRuAgent());
    }

    @Test
    void keyboardEnFatalCleanupOutranksOrdinaryActivationFailure() throws Exception {
        assertFatalCleanupOutranksOrdinaryActivationFailure(new ThreadDeath());
        assertFatalCleanupOutranksOrdinaryActivationFailure(new SyntheticVirtualMachineError());
    }

    private static void assertFatalCleanupOutranksOrdinaryActivationFailure(
            Throwable cleanupFailure) throws Exception {
        RuntimeException activationFailure = new RuntimeException("activation");

        Throwable primary = aggregateKeyboardEnActivationFailure(activationFailure, cleanupFailure);

        assertSame(cleanupFailure, primary);
        assertArrayEquals(new Throwable[] {activationFailure}, primary.getSuppressed());
    }

    @Test
    void keyboardEnFatalActivationFailureRemainsPrimaryOverCleanupFailure() throws Exception {
        SyntheticVirtualMachineError activationFailure = new SyntheticVirtualMachineError();
        RuntimeException cleanupFailure = new RuntimeException("cleanup");

        Throwable primary = aggregateKeyboardEnActivationFailure(activationFailure, cleanupFailure);

        assertSame(activationFailure, primary);
        assertArrayEquals(new Throwable[] {cleanupFailure}, primary.getSuppressed());
    }

    private static Throwable aggregateKeyboardEnActivationFailure(
            Throwable activationFailure, Throwable cleanupFailure) throws Exception {
        Method aggregate =
                KeyboardEnAgent.class.getDeclaredMethod(
                        "aggregateActivationFailure", Throwable.class, Throwable.class);
        aggregate.setAccessible(true);
        return (Throwable) aggregate.invoke(null, activationFailure, cleanupFailure);
    }

    private static void assertActivationFatalCleanup(Object agent) throws Exception {
        set(agent, "startupInFlight", Boolean.TRUE);
        final Object lifecycleLock = get(agent, "lifecycleLock");
        final CountDownLatch waiting = new CountDownLatch(1);
        final AtomicBoolean cleanupWaiterReleased = new AtomicBoolean();
        Thread cleanupWaiter =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                synchronized (lifecycleLock) {
                                    waiting.countDown();
                                    while (booleanFieldUnchecked(agent, "startupInFlight")) {
                                        try {
                                            lifecycleLock.wait();
                                        } catch (InterruptedException failure) {
                                            Thread.currentThread().interrupt();
                                            return;
                                        }
                                    }
                                    cleanupWaiterReleased.set(true);
                                }
                            }
                        });
        cleanupWaiter.start();
        assertTrue(waiting.await(1, TimeUnit.SECONDS));
        final AtomicBoolean published = new AtomicBoolean();
        AgentReadinessCallback callback =
                new AgentReadinessCallback() {
                    @Override
                    public void ready(org.json.JSONObject details) {
                        published.set(true);
                    }

                    @Override
                    public void failed(String reason, org.json.JSONObject details) {
                        published.set(true);
                    }
                };
        final ThreadDeath fatal = new ThreadDeath();
        Method finish =
                agent.getClass()
                        .getDeclaredMethod(
                                "finishStartup", AgentReadinessCallback.class, Throwable.class);
        finish.setAccessible(true);

        InvocationTargetException wrapper =
                assertThrows(
                        InvocationTargetException.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                finish.invoke(agent, callback, fatal);
                            }
                        });

        assertSame(fatal, wrapper.getCause());
        cleanupWaiter.join(1000L);
        assertFalse((Boolean) get(agent, "startupInFlight"));
        assertTrue(cleanupWaiterReleased.get());
        assertFalse(published.get());
    }

    private static void assertFatalPropagation(Object agent, Throwable fatal) throws Exception {
        set(agent, "running", Boolean.TRUE);
        set(agent, "enabled", Boolean.TRUE);
        Method callback =
                agent.getClass()
                        .getDeclaredMethod("failTerminalCallback", String.class, Throwable.class);
        callback.setAccessible(true);

        InvocationTargetException wrapper =
                assertThrows(
                        InvocationTargetException.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                callback.invoke(agent, "synthetic.callback", fatal);
                            }
                        });

        assertSame(fatal, wrapper.getCause());
        assertTrue((Boolean) get(agent, "running"));
        assertTrue((Boolean) get(agent, "enabled"));
    }

    private static Object get(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static boolean booleanFieldUnchecked(Object target, String name) {
        try {
            return (Boolean) get(target, name);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private static final class SyntheticVirtualMachineError extends VirtualMachineError {}
}
