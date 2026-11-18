package ru.voboost.agents.login.activationskip;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Suppresses the capability-detected inactive startup surface without changing activation. */
public final class LoginActivationSkipAgent implements AgentAsync {
    public static final String AGENT_ID = "login-activation-skip";

    private final Object lifecycleLock = new Object();
    private final LoginActivationSkipDecisionController decisions =
            new LoginActivationSkipDecisionController();

    private AgentContext context;
    private Context hostContext;
    private Handler mainHandler;
    private AgentScheduler.Task preflightTask;
    private AgentReadinessCallback readiness;
    private LoginActivationSkipCapabilityPolicy.Capabilities capabilities;
    private LoginActivationSkipHookTransaction hooks;
    private long lifecycleGeneration;
    private volatile boolean running;
    private boolean stopped;
    private boolean ready;
    private boolean failureReported;
    private boolean terminalFailureScheduled;

    @Override
    public AgentStartHandle startAsync(
            final AgentContext ctx, final long generation, final AgentReadinessCallback callback) {
        if (ctx == null || callback == null || generation < 0) {
            AgentDiagnostics.error(AGENT_ID, "agent.start", "rejected", "reason", "invalid-input");
            throw new IllegalArgumentException("activation-start-input-required");
        }
        synchronized (lifecycleLock) {
            if (context != null) throw new IllegalStateException("activation-already-started");
            context = ctx;
            readiness = callback;
            lifecycleGeneration = generation;
        }
        AgentDiagnostics.info(
                AGENT_ID, "agent.start", "requested", "lifecycle_generation", generation);
        if (!LoginActivationSkipProfilePolicy.isExactEmptyConfig(ctx.config().raw())) {
            reportFailure("invalid-config-slice", null);
            return cancellation();
        }
        AgentDiagnostics.debug(AGENT_ID, "config.validate", "accepted");
        hostContext = ctx.androidContext();
        if (hostContext == null) {
            reportFailure("android-context-unavailable", null);
            return cancellation();
        }
        AgentDiagnostics.debug(
                AGENT_ID,
                "runtime.profile",
                "host-observed",
                "package",
                hostContext.getPackageName());
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper == null) throw new IllegalStateException("main-looper-unavailable");
            mainHandler = new Handler(mainLooper);
            AgentDiagnostics.debug(AGENT_ID, "main.dispatch", "ready");
        } catch (Throwable failure) {
            reportFailure("main-bootstrap-dispatch-failed", failure);
            return cancellation();
        }
        preflightTask =
                ctx.scheduler()
                        .submit(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        preflight(generation);
                                    }
                                });
        AgentDiagnostics.debug(
                AGENT_ID, "preflight.schedule", "submitted", "lifecycle_generation", generation);
        return cancellation();
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        if (config == null || !LoginActivationSkipProfilePolicy.isExactEmptyConfig(config.raw())) {
            reportFailure("invalid-config-slice", null);
            return;
        }
        AgentDiagnostics.debug(AGENT_ID, "config.change", "accepted");
    }

    @Override
    public void stop() {
        final AgentScheduler.Task task;
        final LoginActivationSkipHookTransaction transaction;
        final LoginActivationSkipCapabilityPolicy.Capabilities selectedCapabilities;
        synchronized (lifecycleLock) {
            running = false;
            stopped = true;
            task = preflightTask;
            preflightTask = null;
            transaction = hooks;
            selectedCapabilities = capabilities;
        }
        AgentDiagnostics.debug(
                AGENT_ID,
                "agent.stop",
                "requested",
                "hook_count",
                transaction == null ? 0 : transaction.installedCount());
        decisions.clearAll();
        if (task != null) {
            task.cancel();
            AgentDiagnostics.debug(AGENT_ID, "preflight.schedule", "cancelled");
        }
        if (transaction != null) {
            try {
                transaction.close();
            } catch (RuntimeException failure) {
                AgentDiagnostics.error(
                        AGENT_ID,
                        "hook.remove",
                        "failed",
                        "hook_count",
                        transaction.installedCount(),
                        "exception",
                        AgentDiagnostics.failureClass(failure));
                throw failure;
            }
        }
        if (selectedCapabilities != null) {
            selectedCapabilities.close();
        }
        synchronized (lifecycleLock) {
            if (hooks == transaction) hooks = null;
            capabilities = null;
            hostContext = null;
            mainHandler = null;
            context = null;
            readiness = null;
        }
        AgentDiagnostics.info(
                AGENT_ID,
                "agent.stop",
                "complete",
                "hook_count",
                transaction == null ? 0 : transaction.installedCount());
    }

    private AgentStartHandle cancellation() {
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                LoginActivationSkipAgent.this.stop();
            }
        };
    }

    private void preflight(final long expectedGeneration) {
        AgentDiagnostics.debug(
                AGENT_ID, "preflight.run", "started", "lifecycle_generation", expectedGeneration);
        try {
            final String process;
            try {
                process = readProcessCmdline();
            } catch (Throwable failure) {
                throw new PreflightFailure("unsupported-process", failure);
            }
            AgentDiagnostics.debug(
                    AGENT_ID, "runtime.profile", "process-observed", "process", process);
            if (!LoginActivationSkipProfilePolicy.isSupportedProcess(process)) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "runtime.profile",
                        "rejected",
                        "profile",
                        LoginActivationSkipProfilePolicy.PROFILE_ID,
                        "reason",
                        "process-mismatch");
                throw new PreflightFailure("unsupported-process");
            }
            Context host = hostContext;
            String hostPackage = host == null ? "" : host.getPackageName();
            if (host == null || !LoginActivationSkipProfilePolicy.isSupportedProcess(hostPackage)) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "runtime.profile",
                        "rejected",
                        "package",
                        hostPackage,
                        "reason",
                        "package-mismatch");
                throw new PreflightFailure("unsupported-process");
            }
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "runtime.profile",
                    "matched",
                    "profile",
                    LoginActivationSkipProfilePolicy.PROFILE_ID,
                    "match_class",
                    "semantic-capabilities");
            final LoginActivationSkipCapabilityPolicy.Capabilities resolved;
            try {
                resolved = LoginActivationSkipCapabilityPolicy.resolve(context);
            } catch (Throwable failure) {
                throw new PreflightFailure("profile-member-mismatch", failure);
            }
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "capability.resolve",
                    "complete",
                    "profile",
                    resolved.profile,
                    "hook_count",
                    resolved.hookCount());
            Handler handler = mainHandler;
            if (handler == null
                    || !handler.post(
                            new Runnable() {
                                @Override
                                public void run() {
                                    bootstrapOnMain(expectedGeneration, resolved);
                                }
                            })) {
                resolved.close();
                throw new PreflightFailure("main-bootstrap-dispatch-failed");
            }
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "main.dispatch",
                    "scheduled",
                    "lifecycle_generation",
                    expectedGeneration);
        } catch (PreflightFailure failure) {
            reportFailure(failure.reason, failure.getCause());
        } catch (Throwable failure) {
            reportFailure("capability-detection-failed", failure);
        }
    }

    private void bootstrapOnMain(
            long expectedGeneration,
            final LoginActivationSkipCapabilityPolicy.Capabilities resolved) {
        synchronized (lifecycleLock) {
            bootstrapOnMainLocked(expectedGeneration, resolved);
        }
    }

    private void bootstrapOnMainLocked(
            long expectedGeneration,
            final LoginActivationSkipCapabilityPolicy.Capabilities resolved) {
        synchronized (lifecycleLock) {
            if (stopped
                    || failureReported
                    || expectedGeneration != lifecycleGeneration
                    || context == null) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "hook.install",
                        "skipped-stale",
                        "expected_generation",
                        expectedGeneration,
                        "current_generation",
                        lifecycleGeneration);
                resolved.close();
                return;
            }
        }
        List<LoginActivationSkipHookTransaction.Request> requests = new ArrayList<>();
        requests.add(
                new LoginActivationSkipHookTransaction.Request(
                        resolved.onStop,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam param) {
                                decisions.clearResumeEpoch(param.thiz());
                                AgentDiagnostics.debug(
                                        AGENT_ID,
                                        "resume.ownership",
                                        "cleared",
                                        "lifecycle_event",
                                        "onStop",
                                        "owned_count",
                                        decisions.ownedCount());
                            }
                        }));
        requests.add(
                new LoginActivationSkipHookTransaction.Request(
                        resolved.onDestroy,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam param) {
                                decisions.clearResumeEpoch(param.thiz());
                                AgentDiagnostics.debug(
                                        AGENT_ID,
                                        "resume.ownership",
                                        "cleared",
                                        "lifecycle_event",
                                        "onDestroy",
                                        "owned_count",
                                        decisions.ownedCount());
                            }
                        }));
        requests.add(
                new LoginActivationSkipHookTransaction.Request(
                        resolved.checkActive,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                onCheckActive(param, resolved);
                            }
                        }));

        final LoginActivationSkipHookTransaction installed;
        AgentDiagnostics.debug(AGENT_ID, "hook.install", "started", "hook_count", requests.size());
        try {
            installed =
                    LoginActivationSkipHookTransaction.install(
                            new LoginActivationSkipHookTransaction.Installer() {
                                @Override
                                public HookHandle install(
                                        java.lang.reflect.Member member, HookMethod callback) {
                                    return context.hooker().hook(member, callback);
                                }
                            },
                            requests);
        } catch (LoginActivationSkipHookTransaction.InstallFailure failure) {
            LoginActivationSkipHookTransaction pending = failure.pendingCleanup();
            if (pending != null) {
                synchronized (lifecycleLock) {
                    hooks = pending;
                    capabilities = resolved;
                }
                AgentDiagnostics.error(
                        AGENT_ID,
                        "hook.rollback",
                        "rolled-back",
                        "hook_count",
                        failure.installedBeforeFailure(),
                        "cleanup",
                        "pending");
            } else {
                resolved.close();
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "hook.rollback",
                        "rolled-back",
                        "hook_count",
                        failure.installedBeforeFailure(),
                        "cleanup",
                        "complete");
            }
            reportFailure("hook-install-failed", failure);
            return;
        }

        synchronized (lifecycleLock) {
            if (stopped || failureReported || expectedGeneration != lifecycleGeneration) {
                try {
                    installed.close();
                    resolved.close();
                } catch (Throwable cleanupFailure) {
                    hooks = installed;
                    capabilities = resolved;
                    throw cleanupFailure;
                }
                return;
            }
            capabilities = resolved;
            hooks = installed;
            running = true;
        }
        AgentDiagnostics.debug(
                AGENT_ID, "hook.install", "complete", "hook_count", installed.installedCount());
        reportReady();
    }

    private void onCheckActive(
            HookParam param, final LoginActivationSkipCapabilityPolicy.Capabilities resolved) {
        final Object receiver = param.thiz();
        LoginActivationSkipDecisionController.Result decision =
                decisions.decide(
                        receiver,
                        running,
                        Looper.myLooper() == Looper.getMainLooper(),
                        new LoginActivationSkipDecisionController.ActivationReader() {
                            @Override
                            public boolean isActive() throws Throwable {
                                Object value = invoke(resolved.isActive, null);
                                if (!(value instanceof Boolean)) {
                                    throw new IllegalStateException("activation-result-mismatch");
                                }
                                return ((Boolean) value).booleanValue();
                            }
                        },
                        new LoginActivationSkipDecisionController.LauncherContextProvider() {
                            @Override
                            public Object context() throws Throwable {
                                Object value = invoke(resolved.getInstance, null);
                                return value instanceof Context ? value : null;
                            }
                        },
                        new LoginActivationSkipDecisionController.LauncherDispatcher() {
                            @Override
                            public void goLauncher(Object launcherContext) throws Throwable {
                                invoke(resolved.goLauncher, null, launcherContext);
                            }
                        });
        logDecision(decision);
        if (decision.terminalReason() != null) {
            scheduleTerminalFailure(decision.terminalReason());
        }
        if (decision.action() == LoginActivationSkipDecisionController.Action.SUPPRESS_ORIGINAL) {
            param.setResult(null);
        }
    }

    private void logDecision(LoginActivationSkipDecisionController.Result decision) {
        if ("inactive-redirected".equals(decision.outcome())) {
            AgentDiagnostics.info(
                    AGENT_ID,
                    "activation.decision",
                    decision.outcome(),
                    "activation_state",
                    decision.activationState(),
                    "action",
                    decision.action().name(),
                    "owned_count",
                    decisions.ownedCount());
            return;
        }
        AgentDiagnostics.debug(
                AGENT_ID,
                "activation.decision",
                decision.outcome(),
                "activation_state",
                decision.activationState(),
                "action",
                decision.action().name(),
                "terminal_reason",
                decision.terminalReason());
    }

    private void scheduleTerminalFailure(final String reason) {
        final Handler handler;
        final AgentContext currentContext;
        synchronized (lifecycleLock) {
            if (stopped || failureReported || terminalFailureScheduled) {
                AgentDiagnostics.debug(
                        AGENT_ID, "agent.failure", "schedule-skipped", "reason", reason);
                return;
            }
            terminalFailureScheduled = true;
            running = false;
            handler = mainHandler;
            currentContext = context;
        }
        AgentDiagnostics.debug(AGENT_ID, "agent.failure", "scheduled", "reason", reason);
        Runnable terminal =
                new Runnable() {
                    @Override
                    public void run() {
                        reportFailure(reason, null);
                    }
                };
        if (handler != null && handler.post(terminal)) return;
        if (currentContext != null) {
            currentContext.scheduler().submit(terminal);
        } else {
            reportFailure(reason, null);
        }
    }

    private void reportReady() {
        final AgentReadinessCallback callback;
        synchronized (lifecycleLock) {
            if (stopped || failureReported || ready || !running) return;
            ready = true;
            callback = readiness;
            JSONObject details = new JSONObject();
            LoginActivationSkipCapabilityPolicy.Capabilities selected = capabilities;
            String profile = selected == null ? "none" : selected.profile;
            int hookCount = selected == null ? 0 : selected.hookCount();
            put(details, "profile", profile);
            put(details, "hookCount", hookCount);
            put(details, "effectiveFrom", "next-check-active");
            AgentDiagnostics.info(
                    AGENT_ID,
                    "agent.start",
                    "initialized",
                    "profile",
                    profile,
                    "hook_count",
                    hookCount);
            callback.ready(details);
        }
    }

    private void reportFailure(String reason, Throwable failure) {
        final AgentReadinessCallback callback;
        synchronized (lifecycleLock) {
            if (stopped || failureReported) return;
            failureReported = true;
            running = false;
            callback = readiness;
            AgentDiagnostics.error(
                    AGENT_ID,
                    "agent.failure",
                    "terminal",
                    "reason",
                    reason,
                    "exception",
                    AgentDiagnostics.failureClass(failure),
                    "lifecycle_generation",
                    lifecycleGeneration);
            JSONObject details = new JSONObject();
            LoginActivationSkipCapabilityPolicy.Capabilities selected = capabilities;
            put(details, "profile", selected == null ? "none" : selected.profile);
            put(details, "exception", AgentDiagnostics.failureClass(failure));
            if (callback != null) callback.failed(reason, details);
        }
    }

    private static Object invoke(java.lang.reflect.Method method, Object receiver, Object... args)
            throws Throwable {
        try {
            return method.invoke(receiver, args);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            throw cause == null ? failure : cause;
        }
    }

    private static String readProcessCmdline() throws Exception {
        // Review-tail B1: shared helper; an absent authoritative name stays
        // empty (unsupported), never a PID guess.
        String name = LoginActivationSkipProcessName.current();
        return name == null ? "" : name;
    }

    private static void put(JSONObject target, String key, Object value) {
        try {
            target.put(key, value);
        } catch (Throwable ignored) {
            // Readiness still returns a bounded object if JSON allocation is degraded.
        }
    }

    private static final class PreflightFailure extends Exception {
        final String reason;

        PreflightFailure(String reason) {
            this(reason, null);
        }

        PreflightFailure(String reason, Throwable cause) {
            super(reason, cause);
            this.reason = reason;
        }
    }
}
