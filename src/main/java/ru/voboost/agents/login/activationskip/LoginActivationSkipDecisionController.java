package ru.voboost.agents.login.activationskip;

import ru.voboost.agents.*;

/** Pure fail-closed decision path used by the hooked Login callback. */
final class LoginActivationSkipDecisionController {
    interface ActivationReader {
        boolean isActive() throws Throwable;
    }

    interface LauncherContextProvider {
        Object context() throws Throwable;
    }

    interface LauncherDispatcher {
        void goLauncher(Object context) throws Throwable;
    }

    enum Action {
        PASS_THROUGH,
        SUPPRESS_ORIGINAL
    }

    static final class Result {
        private final Action action;
        private final String outcome;
        private final String activationState;
        private final String terminalReason;

        Result(Action action, String outcome, String activationState, String terminalReason) {
            this.action = action;
            this.outcome = outcome;
            this.activationState = activationState;
            this.terminalReason = terminalReason;
        }

        Action action() {
            return action;
        }

        String outcome() {
            return outcome;
        }

        String activationState() {
            return activationState;
        }

        String terminalReason() {
            return terminalReason;
        }
    }

    private final LoginActivationSkipResumeOwnership ownership =
            new LoginActivationSkipResumeOwnership();

    Result decide(
            Object receiver,
            boolean running,
            boolean mainThread,
            ActivationReader activationReader,
            LauncherContextProvider contextProvider,
            LauncherDispatcher launcherDispatcher) {
        if (!running) return passThrough("original-fallback", "unavailable", null);
        if (!mainThread) {
            return passThrough("original-fallback", "unavailable", "unexpected-thread");
        }

        final boolean active;
        try {
            active = activationReader.isActive();
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return passThrough("original-fallback", "unavailable", "activation-read-failed");
        }
        if (active) return passThrough("active-pass-through", "active", null);
        if (receiver == null) {
            return passThrough("original-fallback", "inactive", "launcher-context-unavailable");
        }
        if (ownership.contains(receiver)) {
            return new Result(
                    Action.SUPPRESS_ORIGINAL, "resume-duplicate-skipped", "inactive", null);
        }

        final Object launcherContext;
        try {
            launcherContext = contextProvider.context();
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return passThrough("original-fallback", "inactive", "launcher-context-unavailable");
        }
        if (launcherContext == null) {
            return passThrough("original-fallback", "inactive", "launcher-context-unavailable");
        }
        try {
            launcherDispatcher.goLauncher(launcherContext);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return passThrough("original-fallback", "inactive", "launcher-dispatch-failed");
        }
        ownership.mark(receiver);
        return new Result(Action.SUPPRESS_ORIGINAL, "inactive-redirected", "inactive", null);
    }

    void clearResumeEpoch(Object receiver) {
        ownership.clear(receiver);
    }

    void clearAll() {
        ownership.clearAll();
    }

    int ownedCount() {
        return ownership.size();
    }

    private static Result passThrough(String outcome, String state, String terminalReason) {
        return new Result(Action.PASS_THROUGH, outcome, state, terminalReason);
    }
}
