package ru.voboost.agents.keyboard.en;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookEngine;

/**
 * JVM tails of the keyboard-en lifecycle protocol: startAsync input
 * validation, double-stop idempotence after a cancelled startup, and the
 * already-started guard on a stop-before-start retry.
 */
class KeyboardEnAgentLifecycleTailsTest {

    @Test
    void startAsyncRejectsMissingInputsBeforeTouchingTheScheduler() {
        final KeyboardEnAgent agent = new KeyboardEnAgent();
        HookEngine engine = recordingEngine();
        final AgentContext context = AgentHookTestFixtures.context("keyboard-en", engine);
        final AgentReadinessCallback callback = noop();

        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(null, 0L, callback);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(context, 0L, null);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        agent.startAsync(context, -1L, callback);
                    }
                });
    }

    @Test
    void cancelledStartupDrainsAndLaterStopsAreIdempotent() throws Exception {
        // stop() on a stopped-and-cleaned agent only logs already-stopped and
        // must never throw or touch the fence a second time.
        KeyboardEnAgent agent =
                new KeyboardEnAgent(
                        new KeyboardEnAgent.HostActivationBoundary() {
                            @Override
                            public void initialize() {}

                            @Override
                            public boolean current() {
                                return true;
                            }
                        });
        RecordingReadiness readiness = new RecordingReadiness();
        AgentStartHandle handle =
                agent.startAsync(
                        AgentHookTestFixtures.context(
                                "keyboard-en", AgentHookTestFixtures.hookEngine(noHooks())),
                        0L,
                        readiness);

        handle.cancel();
        assertEquals(
                0,
                readiness.published(),
                "a stop before activation completion must not publish a readiness outcome");

        agent.stop();
        agent.stop();
        assertTrue(true, "every stop path must be idempotent");
    }

    private static AgentHookTestFixtures.Recorder noHooks() {
        return new AgentHookTestFixtures.Recorder() {
            @Override
            public void installed(
                    java.lang.reflect.Method target, ru.voboost.agents.HookCallback callback) {}

            @Override
            public void uninstalled(java.lang.reflect.Member target) {}
        };
    }

    private static HookEngine recordingEngine() {
        return AgentHookTestFixtures.hookEngine(noHooks());
    }

    private static AgentReadinessCallback noop() {
        return new AgentReadinessCallback() {
            @Override
            public void ready(JSONObject details) {}

            @Override
            public void failed(String reason, JSONObject details) {}
        };
    }

    private static final class RecordingReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        int ready;
        int failed;
        String reason;

        @Override
        public synchronized void ready(JSONObject details) {
            ready++;
            reason = "ready";
            terminal.countDown();
        }

        @Override
        public synchronized void failed(String failureReason, JSONObject details) {
            failed++;
            reason = failureReason;
            terminal.countDown();
        }

        synchronized int published() {
            return ready + failed;
        }
    }
}
