package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.keyboard.en.KeyboardEnAgent;
import ru.voboost.agents.keyboard.ru.KeyboardRuAgent;

class KeyboardAgentsLifecycleTest {
    @Test
    void englishAgentFailsClosedOnceWhenAndroidDiscoveryIsUnavailableAndCleansUp()
            throws Exception {
        KeyboardEnAgent agent = new KeyboardEnAgent();
        RecordingReadiness readiness = new RecordingReadiness();

        AgentStartHandle handle =
                agent.startAsync(
                        AgentContext.create("keyboard-en", new JSONObject()), 1L, readiness);

        readiness.await();
        assertEquals(0, readiness.readyCalls);
        assertEquals(1, readiness.failureCalls);
        assertEquals("keyboard-en-contract-selection-failed", readiness.reason);
        assertNotNull(readiness.details);
        handle.cancel();
        handle.cancel();
        assertEquals(1, readiness.failureCalls);
    }

    @Test
    void russianAgentFailsClosedOnceWhenAndroidDiscoveryIsUnavailableAndCleansUp()
            throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        RecordingReadiness readiness = new RecordingReadiness();

        AgentStartHandle handle =
                agent.startAsync(
                        AgentContext.create("keyboard-ru", new JSONObject()), 2L, readiness);

        readiness.await();
        assertEquals(0, readiness.readyCalls);
        assertEquals(1, readiness.failureCalls);
        assertEquals("keyboard-ru-contract-selection-failed", readiness.reason);
        assertNotNull(readiness.details);
        handle.cancel();
        handle.cancel();
        assertEquals(1, readiness.failureCalls);
    }

    @Test
    void bothAgentsRejectMalformedLifecycleInputsBeforeScheduling() {
        assertInvalidStart(new KeyboardEnAgent(), "keyboard-en");
        assertInvalidStart(new KeyboardRuAgent(), "keyboard-ru");
    }

    private static void assertInvalidStart(final Object agent, String id) {
        AgentContext context = AgentContext.create(id, new JSONObject());
        RecordingReadiness callback = new RecordingReadiness();
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        if (agent instanceof KeyboardEnAgent) {
                            ((KeyboardEnAgent) agent).startAsync(null, 0L, callback);
                        } else {
                            ((KeyboardRuAgent) agent).startAsync(null, 0L, callback);
                        }
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        if (agent instanceof KeyboardEnAgent) {
                            ((KeyboardEnAgent) agent).startAsync(context, -1L, callback);
                        } else {
                            ((KeyboardRuAgent) agent).startAsync(context, -1L, callback);
                        }
                    }
                });
    }

    private static final class RecordingReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        volatile int readyCalls;
        volatile int failureCalls;
        volatile String reason;
        volatile JSONObject details;

        @Override
        public void ready(JSONObject details) {
            readyCalls++;
            this.details = details;
            terminal.countDown();
        }

        @Override
        public void failed(String reason, JSONObject details) {
            failureCalls++;
            this.reason = reason;
            this.details = details;
            terminal.countDown();
        }

        void await() throws InterruptedException {
            if (!terminal.await(2, TimeUnit.SECONDS)) {
                throw new AssertionError("keyboard lifecycle did not publish a terminal result");
            }
        }
    }
}
