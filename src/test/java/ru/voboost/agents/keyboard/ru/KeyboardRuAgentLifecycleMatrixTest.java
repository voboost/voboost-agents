package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentHookTestFixtures;

/**
 * Lifecycle failure matrix for keyboard-ru: the coercion/refresh cleanup chain that suppresses
 * secondary failures, the reverse unhook sweep after a mid-activation failure, and the
 * startup-drain wait when stop overlaps an in-flight activation.
 */
class KeyboardRuAgentLifecycleMatrixTest {
    /** A profile with only the instance/pool/switcher handles (harness fills the rest). */
    private Object minimalProfile() throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "pool-get-instance", KeyboardRuMatrixFixtures.method(Pool.class, "getInstance"));
        handles.put(
                "pool-reset-cache", KeyboardRuMatrixFixtures.method(Pool.class, "resetCachedSkb"));
        handles.put(
                "switcher-get-input-mode",
                KeyboardRuMatrixFixtures.method(
                        KeyboardRuMatrixFixtures.Oem.class, "getInputModeProbe"));
        return ru.voboost.agents.AgentKeyboardResolvedProfileHarness.russian(handles);
    }

    private static Object set(Object target, String name, Object value) throws Exception {
        KeyboardRuMatrixFixtures.set(target, name, value);
        return target;
    }

    /** Listener recording the single terminal readiness outcome. */
    private static final class Outcome implements ru.voboost.agents.AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        int ready;
        int failed;
        String reason;

        @Override
        public void ready(org.json.JSONObject details) {
            ready++;
            terminal.countDown();
        }

        @Override
        public void failed(String reason, org.json.JSONObject details) {
            failed++;
            this.reason = reason;
            terminal.countDown();
        }
    }

    static final class Pool {
        static final Pool INSTANCE = new Pool();
        static int resets;

        public static Pool getInstance() {
            return INSTANCE;
        }

        public void resetCachedSkb() {
            resets++;
        }
    }

    @Test
    void hooksUninstallWhenActivationFailsAfterInstall() throws Exception {
        // Activation reaches the hooks, then fails during the single-mode coercion
        // (switcher primitive call sees an unusable receiver), so the cleanup chain
        // unhooks everything in reverse and the failed readiness is terminal.
        final KeyboardRuAgent agent =
                new KeyboardRuAgent(
                        new KeyboardRuAgent.HostActivationBoundary() {
                            @Override
                            public void initialize() {}

                            @Override
                            public boolean current() {
                                return true;
                            }
                        });
        final Recording recorder = new Recording();
        set(agent, "oemProfile", minimalProfile());
        // A receiver the switcher method cannot accept: the reflective call throws.
        set(agent, "inputModeSwitcherInstance", new Object());
        Outcome readiness = new Outcome();
        agent.startAsync(
                AgentHookTestFixtures.context(
                        "keyboard-ru", AgentHookTestFixtures.hookEngine(recorder)),
                4L,
                readiness);
        assertTrue(readiness.terminal.await(20L, TimeUnit.SECONDS));
        assertEquals(1, readiness.failed);
        assertEquals("keyboard-ru-start-failed", readiness.reason);
        assertEquals(10, recorder.uninstalled);
        // cleanup incomplete (the pending refresh cannot run without a refresh contract):
        // stop surfaces that debt
        assertThrows(
                RuntimeException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        agent.stop();
                    }
                });
    }

    @Test
    void stopDrainsAStartupStillInFlight() throws Exception {
        final CountDownLatch initializeEntered = new CountDownLatch(1);
        final AtomicBoolean released = new AtomicBoolean(false);
        final KeyboardRuAgent agent =
                new KeyboardRuAgent(
                        new KeyboardRuAgent.HostActivationBoundary() {
                            @Override
                            public void initialize() {
                                initializeEntered.countDown();
                                // Hold the worker inside activation so the stop below
                                // definitely overlaps the in-flight startup. The stop's
                                // task cancel interrupts this thread, so a plain latch
                                // would release the worker instantly: poll instead.
                                while (!released.get()) {
                                    try {
                                        Thread.sleep(20L);
                                    } catch (InterruptedException interrupted) {
                                        // keep holding: the drain contract is what we test
                                    }
                                }
                            }

                            @Override
                            public boolean current() {
                                return true;
                            }
                        });
        final Recording recorder = new Recording();
        set(agent, "oemProfile", minimalProfile());
        set(agent, "inputModeSwitcherInstance", new KeyboardRuMatrixFixtures.Oem());
        Outcome readiness = new Outcome();
        agent.startAsync(
                AgentHookTestFixtures.context(
                        "keyboard-ru", AgentHookTestFixtures.hookEngine(recorder)),
                4L,
                readiness);
        assertTrue(initializeEntered.await(20L, TimeUnit.SECONDS));
        // stop() on a helper thread blocks in the startup drain while the worker is
        // held; release the worker and the drain completes, then the reverse unhook.
        final CountDownLatch stopDone = new CountDownLatch(1);
        final AtomicBoolean stopThrew = new AtomicBoolean(false);
        Thread stopper =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    agent.stop();
                                } catch (RuntimeException tolerated) {
                                    // refresh contract unavailable: pending-cache debt
                                    stopThrew.set(true);
                                } finally {
                                    stopDone.countDown();
                                }
                            }
                        });
        stopper.start();
        Thread.sleep(150L);
        assertTrue(stopper.isAlive(), "stop must be blocked in the startup drain");
        released.set(true);
        assertTrue(stopDone.await(20L, TimeUnit.SECONDS));
        // stop() won the race: every hook the activation installed was uninstalled in
        // reverse order, and the suppressed startup published no readiness outcome
        // (publishReadinessOutcome is a no-op once the lifecycle is stopped).
        assertEquals(10, recorder.uninstalled);
        assertEquals(0, readiness.ready);
        assertEquals(0, readiness.failed);
        KeyboardRuMatrixFixtures.set(agent, "cacheResetPending", Boolean.FALSE);
        // No final refresh debt left: a further stop reports already-stopped.
        agent.stop();
    }

    private static final class Recording implements AgentHookTestFixtures.Recorder {
        final AtomicInteger installed = new AtomicInteger();
        int uninstalled;

        @Override
        public void installed(
                java.lang.reflect.Method target, ru.voboost.agents.HookCallback callback) {
            installed.incrementAndGet();
        }

        @Override
        public void uninstalled(java.lang.reflect.Member target) {
            uninstalled++;
        }
    }
}
