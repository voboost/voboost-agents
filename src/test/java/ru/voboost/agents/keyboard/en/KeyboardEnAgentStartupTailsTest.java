package ru.voboost.agents.keyboard.en;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentHookTestFixtures;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.HookEngine;

/**
 * JVM coverage tails for {@link KeyboardEnAgent}: the real-contract startup
 * path with no host boundary (probeReadiness drives KeyboardContractRuntime
 * end to end), whose selection failure publishes a terminal readiness.
 */
class KeyboardEnAgentStartupTailsTest {

    @Test
    void realContractSelectionFailureIsTerminalWithoutHostBoundary() throws Exception {
        // No host-boundary seam: probeReadiness runs the real
        // KeyboardContractRuntime.select against an empty target loader, and
        // the resulting IllegalStateException must surface as a single
        // terminal keyboard-en-contract-selection-failed readiness.
        final KeyboardEnAgent agent = new KeyboardEnAgent();
        final CountDownLatch terminal = new CountDownLatch(1);
        final AtomicInteger failures = new AtomicInteger();
        final AtomicReference<String> reason = new AtomicReference<>();
        AgentReadinessCallback callback =
                new AgentReadinessCallback() {
                    @Override
                    public void ready(JSONObject details) {
                        terminal.countDown();
                    }

                    @Override
                    public void failed(String failureReason, JSONObject details) {
                        failures.incrementAndGet();
                        reason.set(failureReason);
                        terminal.countDown();
                    }
                };
        HookEngine engine = recordingEngine();
        AgentContext context = AgentHookTestFixtures.context("keyboard-en", engine);

        agent.startAsync(context, 1L, callback);

        assertTrue(terminal.await(5, TimeUnit.SECONDS), "readiness must terminate");
        assertEquals(1, failures.get());
        assertEquals("keyboard-en-contract-selection-failed", reason.get());
        // Doubling start on the same instance is rejected even after failure.
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(
                                AgentHookTestFixtures.context("keyboard-en", engine),
                                2L,
                                new AgentReadinessCallback() {
                                    @Override
                                    public void ready(JSONObject details) {}

                                    @Override
                                    public void failed(String r, JSONObject details) {}
                                });
                    }
                });
    }

    @Test
    void aSecondStartIsRejectedWhileTheFirstIsStillOwned() {
        final KeyboardEnAgent agent = new KeyboardEnAgent();
        HookEngine engine = recordingEngine();
        final AgentContext first = AgentHookTestFixtures.context("keyboard-en", engine);
        agent.startAsync(first, 0L, noop());
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        agent.startAsync(first, 1L, noop());
                    }
                });
    }

    private static HookEngine recordingEngine() {
        return AgentHookTestFixtures.hookEngine(
                new AgentHookTestFixtures.Recorder() {
                    @Override
                    public void installed(
                            java.lang.reflect.Method target,
                            ru.voboost.agents.HookCallback callback) {}

                    @Override
                    public void uninstalled(java.lang.reflect.Member target) {}
                });
    }

    private static AgentReadinessCallback noop() {
        return new AgentReadinessCallback() {
            @Override
            public void ready(JSONObject details) {}

            @Override
            public void failed(String reason, JSONObject details) {}
        };
    }
}
