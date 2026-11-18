package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.keyboard.en.KeyboardEnAgent;

class AgentKeyboardEnLifecycleTest {
    @Test
    void activationFailureClearsStartupBeforeControllerStopsAgent() throws Exception {
        AgentContext context = AgentContext.create("keyboard-en", new JSONObject());
        KeyboardEnAgent agent = configured(context);
        set(agent, "startupInFlight", Boolean.TRUE);
        AtomicBoolean failed = new AtomicBoolean();
        AgentReadinessCallback callback =
                new AgentReadinessCallback() {
                    @Override
                    public void ready(JSONObject details) {}

                    @Override
                    public void failed(String reason, JSONObject details) {
                        failed.set(true);
                        agent.stop();
                    }
                };

        assertTimeout(
                Duration.ofSeconds(1),
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        invoke(
                                agent,
                                "finishStartup",
                                new Class<?>[] {AgentReadinessCallback.class, Throwable.class},
                                callback,
                                new IllegalStateException("activation-failed"));
                    }
                });

        assertTrue(failed.get());
        assertTrue(booleanField(agent, "cleanupComplete"));
    }

    @Test
    void readinessExhaustionDoesNotHoldLifecycleLockWhileWaitingForController() throws Exception {
        AgentContext context = AgentContext.create("keyboard-en", new JSONObject());
        KeyboardEnAgent agent = configured(context);
        Cancellation task = new Cancellation();
        set(agent, "readinessTask", task);
        Object lifecycleLock = field(agent, "lifecycleLock");
        Object controllerMonitor = new Object();
        CountDownLatch controllerHeld = new CountDownLatch(1);
        CountDownLatch callbackEntered = new CountDownLatch(1);
        AtomicBoolean callbackInvoked = new AtomicBoolean();
        AtomicBoolean stopCompleted = new AtomicBoolean();
        AgentReadinessCallback callback =
                new AgentReadinessCallback() {
                    @Override
                    public void ready(JSONObject details) {}

                    @Override
                    public void failed(String reason, JSONObject details) {
                        assertFalse(
                                Thread.holdsLock(lifecycleLock),
                                "readiness callback must run outside the lifecycle lock");
                        callbackEntered.countDown();
                        synchronized (controllerMonitor) {
                            callbackInvoked.set(true);
                        }
                    }
                };
        Thread reconcile =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                synchronized (controllerMonitor) {
                                    controllerHeld.countDown();
                                    await(callbackEntered);
                                    agent.stop();
                                    stopCompleted.set(true);
                                }
                            }
                        });
        Thread exhaustion =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    invoke(
                                            agent,
                                            "completeReadinessRetry",
                                            new Class<?>[] {
                                                AgentScheduler.Task.class,
                                                AgentScheduler.CompletionReason.class,
                                                AgentReadinessCallback.class
                                            },
                                            task,
                                            AgentScheduler.CompletionReason.EXHAUSTED,
                                            callback);
                                } catch (Exception failure) {
                                    throw new AssertionError(failure);
                                }
                            }
                        });
        reconcile.start();
        assertTrue(controllerHeld.await(1, TimeUnit.SECONDS));
        exhaustion.start();
        reconcile.join(1000L);
        exhaustion.join(1000L);

        assertTrue(callbackInvoked.get());
        assertTrue(stopCompleted.get());
        assertFalse(reconcile.isAlive(), "controller reconcile must reach terminal cleanup");
        assertFalse(exhaustion.isAlive(), "readiness completion must not deadlock");
        assertTrue(booleanField(agent, "cleanupComplete"));
    }

    @Test
    void stopDuringPendingCancelsRetryAndReleasesLifecycle() throws Exception {
        AgentContext context = AgentContext.create("keyboard-en", new JSONObject());
        KeyboardEnAgent agent = configured(context);
        Cancellation pending = new Cancellation();
        set(agent, "readinessTask", pending);
        set(agent, "running", Boolean.FALSE);

        agent.stop();

        assertTrue(pending.cancelled);
        assertNull(field(agent, "ctx"));
        assertFalse(booleanField(agent, "running"));
    }

    @Test
    void replacementDuringPendingCannotReceiveOldFailure() throws Exception {
        Faults oldFaults = new Faults();
        AgentContext oldContext = AgentContext.create("keyboard-en", new JSONObject());
        oldContext.bindFaultReporter(oldFaults);
        KeyboardEnAgent oldAgent = configured(oldContext);
        set(oldAgent, "running", Boolean.FALSE);
        oldAgent.stop();

        Faults replacementFaults = new Faults();
        AgentContext replacementContext = AgentContext.create("keyboard-en", new JSONObject());
        replacementContext.bindFaultReporter(replacementFaults);
        configured(replacementContext);
        failCallback(oldAgent, "readiness.retry");

        assertTrue(oldFaults.reasons.isEmpty());
        assertTrue(replacementFaults.reasons.isEmpty());
    }

    @Test
    void terminalCallbackIsFencedFromReplacementLifecycle() throws Exception {
        Faults oldFaults = new Faults();
        AgentContext oldContext = AgentContext.create("keyboard-en", new JSONObject());
        oldContext.bindFaultReporter(oldFaults);
        KeyboardEnAgent oldAgent = configured(oldContext);

        failCallback(oldAgent, "keyboard.load");

        assertFalse(booleanField(oldAgent, "running"));
        assertFalse(booleanField(oldAgent, "enabled"));
        assertEquals(1, oldFaults.reasons.size());
        assertEquals("keyboard-en-callback-failed", oldFaults.reasons.get(0));

        oldContext.closeFaultChannel();
        Faults replacementFaults = new Faults();
        AgentContext replacementContext = AgentContext.create("keyboard-en", new JSONObject());
        replacementContext.bindFaultReporter(replacementFaults);
        configured(replacementContext);

        failCallback(oldAgent, "keyboard.icon");

        assertEquals(1, oldFaults.reasons.size());
        assertTrue(replacementFaults.reasons.isEmpty());
    }

    @Test
    void concurrentTerminalCallbacksPublishExactlyOnceAndCloseAdmission() throws Exception {
        Faults faults = new Faults();
        AgentContext context = AgentContext.create("keyboard-en", new JSONObject());
        context.bindFaultReporter(faults);
        KeyboardEnAgent agent = configured(context);
        AgentCallbackFence fence = (AgentCallbackFence) field(agent, "callbackFence");
        fence.open();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch complete = new CountDownLatch(2);
        Runnable failure =
                new Runnable() {
                    @Override
                    public void run() {
                        await(start);
                        try {
                            failCallback(agent, "keyboard.load");
                        } catch (Exception exception) {
                            throw new AssertionError(exception);
                        } finally {
                            complete.countDown();
                        }
                    }
                };
        new Thread(failure).start();
        new Thread(failure).start();

        start.countDown();
        await(complete);

        assertEquals(1, faults.reasons.size());
        assertNull(fence.enter(), "terminal transition must reject later callbacks");
    }

    private static KeyboardEnAgent configured(AgentContext context) throws Exception {
        KeyboardEnAgent agent = new KeyboardEnAgent();
        set(agent, "ctx", context);
        set(agent, "running", Boolean.TRUE);
        set(agent, "enabled", Boolean.TRUE);
        return agent;
    }

    private static void failCallback(KeyboardEnAgent agent, String event) throws Exception {
        Method method =
                KeyboardEnAgent.class.getDeclaredMethod(
                        "failTerminalCallback", String.class, Throwable.class);
        method.setAccessible(true);
        method.invoke(agent, event, new IllegalStateException("synthetic-callback-failure"));
    }

    private static boolean booleanField(KeyboardEnAgent agent, String name) throws Exception {
        Field field = KeyboardEnAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Boolean) field.get(agent);
    }

    private static Object field(KeyboardEnAgent agent, String name) throws Exception {
        Field field = KeyboardEnAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(agent);
    }

    private static void set(KeyboardEnAgent agent, String name, Object value) throws Exception {
        Field field = KeyboardEnAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(agent, value);
    }

    private static Object invoke(
            KeyboardEnAgent agent, String name, Class<?>[] parameterTypes, Object... args)
            throws Exception {
        Method method = KeyboardEnAgent.class.getDeclaredMethod(name, parameterTypes);
        method.setAccessible(true);
        return method.invoke(agent, args);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(1, TimeUnit.SECONDS)) throw new AssertionError("timeout");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError(failure);
        }
    }

    private static final class Faults implements AgentContext.FaultReporter {
        final List<String> reasons = Collections.synchronizedList(new ArrayList<String>());

        @Override
        public void report(
                long sequence, String key, String reason, JSONObject details, boolean terminal) {
            reasons.add(reason);
        }

        @Override
        public void clear(long sequence, String key) {}
    }

    private static final class Cancellation implements AgentScheduler.Task {
        boolean cancelled;

        @Override
        public void cancel() {
            cancelled = true;
        }
    }
}
