package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.AgentStopMode;

class I18nRuLifecycleTest {
    public static final class BlockingContext extends android.content.ContextWrapper {
        java.util.concurrent.CountDownLatch entered;
        java.util.concurrent.CountDownLatch release;

        public BlockingContext() {
            super(null);
        }

        @Override
        public String getPackageName() {
            entered.countDown();
            try {
                if (!release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                    throw new IllegalStateException("fixture-release-timeout");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
            throw new IllegalStateException("old-probe-owner-disappeared");
        }
    }

    @Test
    void supersededPrepareFailureCannotStopNewStartingRequest() throws Exception {
        final Queue scheduler = new Queue();
        final I18nRuAgent agent = new I18nRuAgent();
        Result result = new Result();
        java.lang.reflect.Field generation =
                ru.voboost.agents.AgentEntry.class.getDeclaredField("generationId");
        generation.setAccessible(true);
        Object previous = generation.get(null);
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field unsafeField = unsafe.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        BlockingContext android =
                (BlockingContext)
                        unsafe.getMethod("allocateInstance", Class.class)
                                .invoke(unsafeField.get(null), BlockingContext.class);
        android.entered = new java.util.concurrent.CountDownLatch(1);
        android.release = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicReference<Throwable> uncaught =
                new java.util.concurrent.atomic.AtomicReference<Throwable>();
        Thread old = null;
        try {
            JSONObject admission = I18nRuAdmissionTest.observation();
            generation.set(null, admission.getString("generation"));
            AgentContext context =
                    AgentFixtureContexts.createDeterministic(
                            "i18n-ru",
                            new JSONObject().put("resourceAdmission", admission),
                            AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                            android,
                            I18nRuLifecycleTest.class.getClassLoader(),
                            "com.qinggan.app.setting",
                            scheduler);
            agent.startAsync(context, 1, result);
            final Runnable first = scheduler.queued;
            old =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        first.run();
                                    } catch (Throwable failure) {
                                        uncaught.set(failure);
                                    }
                                }
                            });
            old.start();
            assertTrue(android.entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
            ru.voboost.agents.AgentConfig replacement =
                    new ru.voboost.agents.AgentConfig(new JSONObject(), true);
            java.lang.reflect.Method replace =
                    AgentContext.class.getDeclaredMethod(
                            "replaceConfig", ru.voboost.agents.AgentConfig.class);
            replace.setAccessible(true);
            replace.invoke(context, replacement);
            agent.onConfigChanged(replacement);
            Runnable current = scheduler.queued;
            android.release.countDown();
            old.join(5000);
            assertFalse(old.isAlive());
            assertNull(uncaught.get());
            assertEquals(0, scheduler.mainWaits);
            assertEquals(0, result.failed);
            assertSame(current, scheduler.queued);
            java.lang.reflect.Field prepared = I18nRuAgent.class.getDeclaredField("admission");
            prepared.setAccessible(true);
            assertNull(
                    prepared.get(agent), "a failed stale preparation must not overwrite admission");
            scheduler.runQueued();
            assertEquals(0, result.ready);
            assertEquals(0, result.failed);
        } finally {
            android.release.countDown();
            if (old != null) old.join(5000);
            agent.stop();
            generation.set(null, previous);
        }
    }

    @Test
    void readinessIsPublishedByWorkerAndCancelledBeforeDelivery() throws Exception {
        Queue scheduler = new Queue();
        I18nRuAgent agent = new I18nRuAgent();
        Result result = new Result();
        agent.startAsync(context(new JSONObject(), scheduler), 1, result);
        java.lang.reflect.Field active = I18nRuAgent.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(agent, true);
        java.lang.reflect.Method publish = I18nRuAgent.class.getDeclaredMethod("publishReadiness");
        publish.setAccessible(true);
        publish.invoke(agent);
        assertEquals(0, result.ready);
        scheduler.runQueued();
        assertEquals(1, result.ready);
        publish.invoke(agent);
        agent.stop();
        scheduler.runQueued();
        assertEquals(1, result.ready);
    }

    @Test
    void admissionWithdrawalDoesNotWaitForMainWhileConfigCallerOwnsController() throws Exception {
        Queue scheduler = new Queue();
        I18nRuAgent agent = new I18nRuAgent();
        Result result = new Result();
        agent.startAsync(context(new JSONObject(), scheduler), 1, result);
        java.lang.reflect.Field active = I18nRuAgent.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(agent, true);
        agent.onConfigChanged(new ru.voboost.agents.AgentConfig(new JSONObject(), true));
        assertFalse(active.getBoolean(agent));
        assertEquals(0, scheduler.mainWaits);
        assertEquals(0, result.failed);
        scheduler.runQueued();
        assertEquals(1, scheduler.mainWaits);
        assertEquals(0, result.failed);
        scheduler.runQueued();
        assertEquals(1, result.failed);
    }

    @Test
    void unavailableCurrentDiagnosticCannotStopAnActiveAgent() throws Throwable {
        Queue scheduler = new Queue();
        I18nRuAgent agent = new I18nRuAgent();
        Result result = new Result();
        JSONObject raw = I18nRuAdmissionTest.observation();
        java.lang.reflect.Field generation =
                ru.voboost.agents.AgentEntry.class.getDeclaredField("generationId");
        generation.setAccessible(true);
        Object previous = generation.get(null);
        try {
            generation.set(null, raw.getString("generation"));
            agent.startAsync(
                    context(new JSONObject().put("resourceAdmission", raw), scheduler), 1, result);
            java.lang.reflect.Field active = I18nRuAgent.class.getDeclaredField("active");
            active.setAccessible(true);
            active.setBoolean(agent, true);
            java.lang.reflect.Field admission = I18nRuAgent.class.getDeclaredField("admission");
            admission.setAccessible(true);
            admission.set(agent, I18nRuAdmission.parse(raw));
            java.lang.reflect.Field rawAdmission =
                    I18nRuAgent.class.getDeclaredField("rawAdmission");
            rawAdmission.setAccessible(true);
            rawAdmission.set(agent, raw.toString());
            JSONObject probe =
                    new JSONObject(raw.toString()).put("phase", "current").put("probeRevision", 9L);
            probe.remove("enabled");
            agent.onConfigChanged(
                    new ru.voboost.agents.AgentConfig(
                            new JSONObject()
                                    .put("resourceAdmission", raw)
                                    .put("resourceProbe", probe),
                            true));
            assertNotNull(scheduler.retryStep);
            assertEquals(AgentScheduler.Decision.RETRY, scheduler.retryStep.step());
            scheduler.retryCompletion.completed(
                    scheduler.retryTask, AgentScheduler.CompletionReason.FAILED);
            assertTrue(active.getBoolean(agent));
            assertEquals(0, result.failed);
        } finally {
            agent.stop();
            generation.set(null, previous);
        }
    }

    @Test
    void cancellationBeforeQueuedPreflightPublishesNothing() throws Exception {
        Queue scheduler = new Queue();
        I18nRuAgent agent = new I18nRuAgent();
        Result result = new Result();
        AgentStartHandle handle = agent.startAsync(context(new JSONObject(), scheduler), 1, result);
        handle.cancel();
        scheduler.runQueued();
        assertEquals(0, result.ready);
        assertEquals(0, result.failed);
        assertEquals(AgentStopMode.RESTART_PROCESS, agent.stopMode());
    }

    @Test
    void missingRootAdmissionWaitsWithoutInstallingAnyHook() throws Exception {
        Queue scheduler = new Queue();
        I18nRuAgent agent = new I18nRuAgent();
        Result result = new Result();
        agent.startAsync(context(new JSONObject(), scheduler), 1, result);
        scheduler.runQueued();
        assertEquals(0, result.ready);
        assertEquals(0, result.failed);
        assertTrue(agent.acceptsConfigDuringStartup());
        agent.stop();
    }

    @Test
    void incompleteProbeFailsBeforeContextOrResourcesAreAccessed() throws Exception {
        Queue scheduler = new Queue();
        I18nRuAgent agent = new I18nRuAgent();
        Result result = new Result();
        agent.startAsync(
                context(
                        new JSONObject()
                                .put(
                                        "resourceAdmission",
                                        I18nRuAdmissionTest.observation()
                                                .put("scope", "admission-subset")),
                        scheduler),
                1,
                result);
        scheduler.runQueued();
        scheduler.runQueued();
        assertEquals(0, result.ready);
        assertEquals(1, result.failed);
    }

    private static AgentContext context(JSONObject config, Queue scheduler) throws Exception {
        return AgentFixtureContexts.createDeterministic(
                "i18n-ru",
                config,
                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                fakeContext(),
                I18nRuLifecycleTest.class.getClassLoader(),
                "com.qinggan.app.setting",
                scheduler);
    }

    private static android.content.Context fakeContext() throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (android.content.Context)
                unsafe.getMethod("allocateInstance", Class.class)
                        .invoke(field.get(null), android.content.ContextWrapper.class);
    }

    private static final class Queue extends AgentScheduler {
        volatile Runnable queued;
        int mainWaits;
        RetryStep retryStep;
        RetryCompletion retryCompletion;
        Task retryTask;

        @Override
        public Task retry(
                RetryPolicy policy,
                RetryStep step,
                TaskRegistration registration,
                RetryCompletion completion) {
            retryStep = step;
            retryCompletion = completion;
            retryTask =
                    new Task() {
                        public void cancel() {}
                    };
            if (registration != null) registration.registered(retryTask);
            return retryTask;
        }

        @Override
        public Task submit(Runnable action) {
            queued = action;
            return new Task() {
                @Override
                public void cancel() {}
            };
        }

        @Override
        public void runOnMainThreadAndWait(Runnable action) {
            mainWaits++;
            action.run();
        }

        void runQueued() {
            queued.run();
        }
    }

    private static final class Result implements AgentReadinessCallback {
        int ready;
        int failed;
        String reason;

        @Override
        public void ready(JSONObject details) {
            ready++;
        }

        @Override
        public void failed(String value, JSONObject details) {
            failed++;
            reason = value;
        }
    }
}
