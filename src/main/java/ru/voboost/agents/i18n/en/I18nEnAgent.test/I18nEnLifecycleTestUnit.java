package ru.voboost.agents.i18n.en;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Queue;

import android.content.ContextWrapper;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentEntry;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentScheduler;

class I18nEnLifecycleTestUnit {
    public static final class Context extends ContextWrapper {
        String owner;

        public Context() {
            super(null);
        }

        public String getPackageName() {
            return owner;
        }
    }

    private static final class Scheduler extends AgentScheduler {
        final Queue<Runnable> queued = new ArrayDeque<>();
        int mainCalls;

        public Task submit(Runnable action) {
            queued.add(action);
            return new Task() {
                public void cancel() {}
            };
        }

        public void runOnMainThreadAndWait(Runnable action) {
            mainCalls++;
            action.run();
        }

        void drain() {
            while (!queued.isEmpty()) queued.remove().run();
        }
    }

    private static final class Result implements AgentReadinessCallback {
        int ready;
        int failed;

        public void ready(JSONObject details) {
            ready++;
        }

        public void failed(String reason, JSONObject details) {
            failed++;
        }
    }

    private static AgentContext context(JSONObject config, Scheduler scheduler, String owner)
            throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafe.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        Context android =
                (Context)
                        unsafe.getMethod("allocateInstance", Class.class)
                                .invoke(singleton.get(null), Context.class);
        android.owner = owner;
        return AgentFixtureContexts.createDeterministic(
                "i18n-en",
                config,
                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                android,
                I18nEnLifecycleTestUnit.class.getClassLoader(),
                owner,
                scheduler);
    }

    @Test
    void emptyRootAdmissionWaitsWithoutPublishingReadinessOrInstallingHooks() throws Exception {
        Scheduler scheduler = new Scheduler();
        Result result = new Result();
        I18nEnAgent agent = new I18nEnAgent();
        agent.startAsync(
                context(new JSONObject(), scheduler, "com.qinggan.app.setting"), 1, result);
        scheduler.drain();
        assertEquals(0, result.ready);
        assertEquals(0, result.failed);
        assertEquals(0, scheduler.mainCalls);
        agent.stop();
        assertEquals(0, result.ready);
    }

    @Test
    void cancelledQueuedStartCannotInstallHooksOrPublishAResult() throws Exception {
        Scheduler scheduler = new Scheduler();
        Result result = new Result();
        I18nEnAgent agent = new I18nEnAgent();
        agent.startAsync(context(new JSONObject(), scheduler, "com.qinggan.app.setting"), 1, result)
                .cancel();
        int cleanupCalls = scheduler.mainCalls;
        scheduler.drain();
        assertEquals(cleanupCalls, scheduler.mainCalls);
        assertEquals(0, result.ready);
        assertEquals(0, result.failed);
    }

    @Test
    void wrongActualProcessFailsBeforeResourceAdmissionOrLanguageHooks() throws Exception {
        String identity = new String(new char[64]).replace('\0', 'a');
        JSONObject admission =
                new JSONObject()
                        .put("schema", 1)
                        .put("generation", identity)
                        .put("observedGeneration", identity)
                        .put("targetPackage", "com.qinggan.app.setting")
                        .put("profile", "en-setting-a9")
                        .put("overlayPackage", "ru.voboost.translation.setting.en")
                        .put("scope", "complete-ui-owner")
                        .put("enabled", true)
                        .put("omsEnabled", true)
                        .put("expectedReadback", new JSONObject().put("language", "Language"));
        Scheduler scheduler = new Scheduler();
        Result result = new Result();
        I18nEnAgent agent = new I18nEnAgent();
        Field generation = AgentEntry.class.getDeclaredField("generationId");
        generation.setAccessible(true);
        Object previous = generation.get(null);
        try {
            generation.set(null, identity);
            agent.startAsync(
                    context(
                            new JSONObject().put("resourceAdmission", admission),
                            scheduler,
                            "com.qinggan.app.vehiclesetting"),
                    1,
                    result);
            scheduler.drain();
            assertEquals(0, result.ready);
            assertEquals(1, result.failed);
            assertEquals(
                    1,
                    scheduler.mainCalls,
                    "only cleanup reaches main; hook installation does not");
        } finally {
            agent.stop();
            generation.set(null, previous);
        }
    }
}
