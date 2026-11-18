package ru.voboost.agents.login.activationskip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class LoginActivationSkipDecisionControllerTest {
    @Test
    void activeTruthPassesThroughWithoutLauncherDispatch() {
        Harness harness = new Harness();
        harness.active = true;

        LoginActivationSkipDecisionController.Result result =
                harness.decide(new Object(), true, true);
        harness.apply(result);

        assertEquals(LoginActivationSkipDecisionController.Action.PASS_THROUGH, result.action());
        assertEquals("active-pass-through", result.outcome());
        assertEquals("active", result.activationState());
        assertNull(result.terminalReason());
        assertEquals(1, harness.originalCalls);
        assertEquals(2, harness.overlayCreations);
        assertEquals(0, harness.launcherCalls);
    }

    @Test
    void inactiveTruthDispatchesOnceAndCreatesNoActivationOverlay() {
        Harness harness = new Harness();
        Object activity = new Object();

        LoginActivationSkipDecisionController.Result first = harness.decide(activity, true, true);
        harness.apply(first);
        LoginActivationSkipDecisionController.Result duplicate =
                harness.decide(activity, true, true);
        harness.apply(duplicate);

        assertEquals(
                LoginActivationSkipDecisionController.Action.SUPPRESS_ORIGINAL, first.action());
        assertEquals("inactive-redirected", first.outcome());
        assertEquals("resume-duplicate-skipped", duplicate.outcome());
        assertEquals(1, harness.launcherCalls);
        assertEquals(0, harness.originalCalls);
        assertEquals(0, harness.overlayCreations);
        assertEquals(1, harness.controller.ownedCount());
    }

    @Test
    void stopAndDestroyStartNewEpochAndReleaseOnlyTheirReceiver() {
        Harness harness = new Harness();
        Object first = new Object();
        Object second = new Object();
        harness.apply(harness.decide(first, true, true));
        harness.apply(harness.decide(second, true, true));
        assertEquals(2, harness.controller.ownedCount());

        harness.controller.clearResumeEpoch(first);
        assertEquals(1, harness.controller.ownedCount());
        harness.apply(harness.decide(first, true, true));
        assertEquals(3, harness.launcherCalls);

        harness.controller.clearResumeEpoch(first);
        harness.controller.clearResumeEpoch(second);
        assertEquals(0, harness.controller.ownedCount());
    }

    @Test
    void everyRuntimeFailurePreservesTheOriginalAndReturnsExactReason() {
        assertFallback(Failure.THREAD, "unexpected-thread");
        assertFallback(Failure.ACTIVATION_READ, "activation-read-failed");
        assertFallback(Failure.CONTEXT_THROW, "launcher-context-unavailable");
        assertFallback(Failure.CONTEXT_NULL, "launcher-context-unavailable");
        assertFallback(Failure.LAUNCHER, "launcher-dispatch-failed");
    }

    @Test
    void stoppedLifecyclePassesThroughWithoutReadingOrDispatching() {
        Harness harness = new Harness();
        LoginActivationSkipDecisionController.Result result =
                harness.decide(new Object(), false, true);
        harness.apply(result);

        assertEquals(LoginActivationSkipDecisionController.Action.PASS_THROUGH, result.action());
        assertNull(result.terminalReason());
        assertEquals(0, harness.activationReads);
        assertEquals(0, harness.launcherCalls);
        assertEquals(1, harness.originalCalls);
    }

    private static void assertFallback(Failure failure, String expectedReason) {
        Harness harness = new Harness();
        harness.failure = failure;
        LoginActivationSkipDecisionController.Result result =
                harness.decide(new Object(), true, failure != Failure.THREAD);
        harness.apply(result);

        assertEquals(LoginActivationSkipDecisionController.Action.PASS_THROUGH, result.action());
        assertEquals("original-fallback", result.outcome());
        assertEquals(expectedReason, result.terminalReason());
        assertEquals(1, harness.originalCalls);
        assertEquals(2, harness.overlayCreations);
        assertEquals(0, harness.controller.ownedCount());
    }

    private enum Failure {
        NONE,
        THREAD,
        ACTIVATION_READ,
        CONTEXT_THROW,
        CONTEXT_NULL,
        LAUNCHER
    }

    private static final class Harness {
        final LoginActivationSkipDecisionController controller =
                new LoginActivationSkipDecisionController();
        final Object context = new Object();
        boolean active;
        Failure failure = Failure.NONE;
        int activationReads;
        int launcherCalls;
        int originalCalls;
        int overlayCreations;

        LoginActivationSkipDecisionController.Result decide(
                Object activity, boolean running, boolean mainThread) {
            return controller.decide(
                    activity,
                    running,
                    mainThread,
                    new LoginActivationSkipDecisionController.ActivationReader() {
                        @Override
                        public boolean isActive() {
                            activationReads++;
                            if (failure == Failure.ACTIVATION_READ) {
                                throw new IllegalStateException("synthetic activation failure");
                            }
                            return active;
                        }
                    },
                    new LoginActivationSkipDecisionController.LauncherContextProvider() {
                        @Override
                        public Object context() {
                            if (failure == Failure.CONTEXT_THROW) {
                                throw new IllegalStateException("synthetic context failure");
                            }
                            return failure == Failure.CONTEXT_NULL ? null : context;
                        }
                    },
                    new LoginActivationSkipDecisionController.LauncherDispatcher() {
                        @Override
                        public void goLauncher(Object value) {
                            launcherCalls++;
                            if (failure == Failure.LAUNCHER) {
                                throw new IllegalStateException("synthetic launcher failure");
                            }
                        }
                    });
        }

        void apply(LoginActivationSkipDecisionController.Result result) {
            if (result.action() == LoginActivationSkipDecisionController.Action.PASS_THROUGH) {
                originalCalls++;
                overlayCreations += 2;
            }
        }
    }
}
