package ru.voboost.agents.login.activationskip;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentReadinessCallback;

class LoginActivationSkipLifecycleTest {
    @Test
    void stopCannotCompleteWhileReadinessIsBeingPublished() throws Exception {
        verifyPublication(false);
    }

    @Test
    void stopCannotCompleteWhileFailureIsBeingPublished() throws Exception {
        verifyPublication(true);
    }

    private static void verifyPublication(final boolean failurePublication) throws Exception {
        final LoginActivationSkipAgent agent = new LoginActivationSkipAgent();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch stopping = new CountDownLatch(1);
        final AtomicBoolean stopped = new AtomicBoolean();
        set(agent, "running", Boolean.TRUE);
        set(
                agent,
                "readiness",
                new AgentReadinessCallback() {
                    @Override
                    public void ready(JSONObject details) {
                        entered.countDown();
                        try {
                            if (!release.await(5, TimeUnit.SECONDS))
                                throw new AssertionError("release timeout");
                        } catch (InterruptedException failure) {
                            throw new AssertionError(failure);
                        }
                    }

                    @Override
                    public void failed(String reason, JSONObject details) {
                        ready(details);
                    }
                });
        final Method report =
                failurePublication
                        ? LoginActivationSkipAgent.class.getDeclaredMethod(
                                "reportFailure", String.class, Throwable.class)
                        : LoginActivationSkipAgent.class.getDeclaredMethod("reportReady");
        report.setAccessible(true);
        Thread publisher =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    if (failurePublication)
                                        report.invoke(agent, "test-failure", null);
                                    else report.invoke(agent);
                                } catch (Exception failure) {
                                    throw new AssertionError(failure);
                                }
                            }
                        });
        Thread stopper =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                stopping.countDown();
                                agent.stop();
                                stopped.set(true);
                            }
                        });
        publisher.start();
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            stopper.start();
            assertTrue(stopping.await(5, TimeUnit.SECONDS));
            stopper.join(100);
            assertFalse(stopped.get());
        } finally {
            release.countDown();
            publisher.join(5000);
            if (stopper.getState() != Thread.State.NEW) stopper.join(5000);
        }
        assertTrue(stopped.get());
    }

    private static void set(Object object, String name, Object value) throws Exception {
        Field field = LoginActivationSkipAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }
}
