package ru.voboost.agents.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import android.app.Application;

import java.lang.reflect.Field;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.keyboard.en.KeyboardEnAgent;
import ru.voboost.agents.keyboard.ru.KeyboardRuAgent;

@RunWith(RobolectricTestRunner.class)
public final class KeyboardAgentAndroidCleanupTest {
    @Test
    public void englishAndRussianStopsPublishExactMainThreadViewCleanupAndRemainIdempotent()
            throws Exception {
        RecordingRefresh englishRefresh = new RecordingRefresh();
        KeyboardEnAgent english = new KeyboardEnAgent();
        prepare(english, context("keyboard-en"), englishRefresh);
        english.stop();
        english.stop();
        assertEquals(1, englishRefresh.hideCalls);
        assertEquals(1, englishRefresh.resetCalls);

        RecordingRefresh russianRefresh = new RecordingRefresh();
        KeyboardRuAgent russian = new KeyboardRuAgent();
        prepare(russian, context("keyboard-ru"), russianRefresh);
        russian.stop();
        russian.stop();
        assertEquals(1, russianRefresh.hideCalls);
        assertEquals(1, russianRefresh.resetCalls);
    }

    @Test
    public void failedViewCleanupRemainsOwnedAndRetryableForBothAgents() throws Exception {
        RecordingRefresh englishRefresh = new RecordingRefresh();
        englishRefresh.failReset = true;
        KeyboardEnAgent english = new KeyboardEnAgent();
        prepare(english, context("keyboard-en"), englishRefresh);
        assertStopFails(english);
        englishRefresh.failReset = false;
        english.stop();
        assertEquals(2, englishRefresh.resetCalls);

        RecordingRefresh russianRefresh = new RecordingRefresh();
        russianRefresh.failReset = true;
        KeyboardRuAgent russian = new KeyboardRuAgent();
        prepare(russian, context("keyboard-ru"), russianRefresh);
        assertStopFails(russian);
        russianRefresh.failReset = false;
        russian.stop();
        assertEquals(2, russianRefresh.resetCalls);
    }

    private static void assertStopFails(Object agent) {
        try {
            if (agent instanceof KeyboardEnAgent) ((KeyboardEnAgent) agent).stop();
            else ((KeyboardRuAgent) agent).stop();
            fail("failed OEM cleanup must remain retryable");
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().contains("cleanup")) throw expected;
        }
    }

    private static void prepare(
            Object agent, AgentContext context, KeyboardViewRefresh.OemContract refresh)
            throws Exception {
        set(agent, "ctx", context);
        set(agent, "running", Boolean.TRUE);
        set(agent, "enabled", Boolean.TRUE);
        set(agent, "cacheResetPending", Boolean.TRUE);
        set(agent, "viewRefreshContract", refresh);
    }

    private static AgentContext context(String id) {
        Application application = RuntimeEnvironment.getApplication();
        return AgentFixtureContexts.create(
                id,
                new JSONObject(),
                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                application,
                KeyboardAgentAndroidCleanupTest.class.getClassLoader(),
                "com.qinggan.app.qgime");
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static final class RecordingRefresh implements KeyboardViewRefresh.OemContract {
        final Object service = new Object();
        int hideCalls;
        int resetCalls;
        boolean failReset;

        @Override
        public Object currentImeService() {
            return service;
        }

        @Override
        public void requestHideSelf(Object imeService) {
            if (imeService != service) throw new AssertionError("wrong IME service");
            hideCalls++;
        }

        @Override
        public void resetCachedKeyboard() {
            resetCalls++;
            if (failReset) throw new IllegalStateException("cleanup-reset-failed");
        }
    }
}
