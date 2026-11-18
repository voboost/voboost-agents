package ru.voboost.agents.settings.engineeringmenu;

import java.lang.reflect.InvocationTargetException;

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

/** Preserves the OEM five-tap path and bypasses only successful type 1/2 overlays. */
public final class SettingsEngineeringMenuAgent implements AgentAsync {
    private static final String AGENT_ID = SettingsEngineeringMenuOwnership.AGENT_ID;
    private final Object lifecycleLock = new Object();
    private final SettingsEngineeringMenuPolicy policy = new SettingsEngineeringMenuPolicy();
    private final SettingsEngineeringMenuOwnership ownership =
            new SettingsEngineeringMenuOwnership();

    private AgentContext context;
    private AgentReadinessCallback readiness;
    private AgentScheduler.Task preflightTask;
    private SettingsEngineeringMenuCapabilities capabilities;
    private SettingsEngineeringMenuProfilePolicy.Profile profile;
    private long generation;
    private boolean initialReported;
    private boolean terminalReported;
    private volatile boolean running;
    private volatile boolean stopped;

    @Override
    public AgentStartHandle startAsync(
            final AgentContext ctx,
            final long lifecycleGeneration,
            final AgentReadinessCallback callback) {
        if (ctx == null || callback == null || lifecycleGeneration < 0) {
            throw new IllegalArgumentException("engineering-start-input-required");
        }
        synchronized (lifecycleLock) {
            if (context != null) throw new IllegalStateException("engineering-already-started");
            context = ctx;
            readiness = callback;
            generation = lifecycleGeneration;
        }
        AgentDiagnostics.debug(AGENT_ID, "agent.start", "requested", "generation", generation);
        if (!accepts(ctx.config())) {
            AgentDiagnostics.debug(AGENT_ID, "agent.config", "rejected");
            failStartup("invalid-config-slice", null);
            return cancellation();
        }
        preflightTask =
                ctx.scheduler()
                        .submit(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        preflight(ctx, lifecycleGeneration);
                                    }
                                });
        return cancellation();
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        if (!accepts(config)) {
            AgentDiagnostics.info(AGENT_ID, "agent.config", "rejected");
            scheduleTerminal("invalid-config-slice", null);
        } else {
            AgentDiagnostics.debug(AGENT_ID, "agent.config", "accepted");
        }
    }

    @Override
    public void stop() {
        AgentScheduler.Task preflight;
        synchronized (lifecycleLock) {
            if (stopped && !ownership.ownsHook()) return;
            stopped = true;
            running = false;
            generation++;
            ownership.armPassThrough();
            preflight = preflightTask;
            preflightTask = null;
        }
        AgentDiagnostics.debug(AGENT_ID, "hook.rollback", "pass-through-armed");
        if (preflight != null) preflight.cancel();
        boolean released = ownership.release();
        synchronized (lifecycleLock) {
            capabilities = null;
            profile = null;
            readiness = null;
            context = null;
        }
        AgentDiagnostics.info(AGENT_ID, "hook.rollback", released ? "complete" : "failed");
        if (!released) throw new IllegalStateException("engineering-unhook-failed");
    }

    private AgentStartHandle cancellation() {
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                SettingsEngineeringMenuAgent.this.stop();
            }
        };
    }

    private void preflight(AgentContext ctx, long expectedGeneration) {
        String process;
        AgentDiagnostics.debug(AGENT_ID, "host.process", "resolving");
        try {
            process = readProcessName();
        } catch (Throwable failure) {
            failStartup("unsupported-process", failure);
            return;
        }
        if (!SettingsEngineeringMenuProfilePolicy.TARGET_PROCESS.equals(process)) {
            AgentDiagnostics.debug(AGENT_ID, "host.process", "rejected", "process", process);
            failStartup("unsupported-process", null);
            return;
        }

        Context host = ctx.androidContext();
        if (host == null) {
            failStartup("android-context-unavailable", null);
            return;
        }
        SettingsEngineeringMenuProfilePolicy.Profile matched =
                SettingsEngineeringMenuProfilePolicy.matchProcess(process);
        if (matched == null) {
            AgentDiagnostics.info(AGENT_ID, "host.profile", "rejected");
            failStartup("unsupported-process", null);
            return;
        }
        AgentDiagnostics.info(AGENT_ID, "host.profile", "matched", "profile", matched.id);

        final SettingsEngineeringMenuCapabilities resolved;
        try {
            AgentDiagnostics.debug(AGENT_ID, "host.capabilities", "resolving");
            resolved = SettingsEngineeringMenuCapabilities.resolve(ctx.targetClassLoader());
            AgentDiagnostics.debug(AGENT_ID, "host.capabilities", "matched");
        } catch (Throwable failure) {
            failStartup("profile-member-mismatch", failure);
            return;
        }
        synchronized (lifecycleLock) {
            if (stopped || generation != expectedGeneration) return;
            profile = matched;
        }
        if (!postMain(
                new Runnable() {
                    @Override
                    public void run() {
                        install(resolved, expectedGeneration);
                    }
                })) {
            failStartup("main-bootstrap-dispatch-failed", null);
        }
    }

    private void install(
            final SettingsEngineeringMenuCapabilities resolved, long expectedGeneration) {
        boolean installed = false;
        Throwable failure = null;
        synchronized (lifecycleLock) {
            if (stopped || generation != expectedGeneration) return;
            capabilities = resolved;
            try {
                HookHandle candidate =
                        context.hooker()
                                .hook(
                                        resolved.showValidationView,
                                        new HookMethod() {
                                            @Override
                                            protected void before(HookParam param) {
                                                beforeValidation(param, resolved);
                                            }
                                        });
                installed = ownership.install(candidate);
                if (installed) running = true;
            } catch (Throwable installFailure) {
                failure = installFailure;
                ownership.armPassThrough();
                ownership.release();
            }
        }
        if (!installed) {
            AgentDiagnostics.error(AGENT_ID, "hook.install", "failed");
            failStartup("hook-install-failed", failure);
            return;
        }
        JSONObject details = installationDetails(expectedGeneration);
        if (details == null) {
            ownership.release();
            return;
        }
        AgentDiagnostics.info(AGENT_ID, "hook.install", "complete", "hook_count", 1);
        ready(details);
    }

    JSONObject installationDetails(long expectedGeneration) {
        synchronized (lifecycleLock) {
            if (stopped || generation != expectedGeneration || profile == null) return null;
            JSONObject details = new JSONObject();
            put(details, "profile", profile.id);
            put(details, "hookCount", 1);
            put(details, "types", "1,2");
            return details;
        }
    }

    private void beforeValidation(
            final HookParam param, final SettingsEngineeringMenuCapabilities resolved) {
        if (!running || !ownership.callbackEnabled()) return;
        final Object receiver = param.thiz();
        SettingsEngineeringMenuPolicy.Result result =
                policy.apply(
                        true,
                        Looper.myLooper() == Looper.getMainLooper(),
                        new SettingsEngineeringMenuPolicy.Destination() {
                            @Override
                            public int validationType() throws Exception {
                                return resolved.validationType();
                            }

                            @Override
                            public boolean activityAvailable() throws Exception {
                                return resolved.validationViewClass.isInstance(receiver)
                                        && resolved.usableActivity(
                                                resolved.currentActivity(receiver));
                            }

                            @Override
                            public void openHardware() throws Exception {
                                resolved.openHardware(receiver);
                            }

                            @Override
                            public void openClient() throws Exception {
                                resolved.openClient(receiver);
                            }
                        });
        AgentDiagnostics.info(
                AGENT_ID, "validation.dispatch", result.outcome, "type", boundedType(resolved));
        if (result.suppressOriginal) {
            param.setResult(null);
            return;
        }
        if (result.terminalReason != null) scheduleTerminal(result.terminalReason, null);
    }

    private void scheduleTerminal(final String reason, final Throwable failure) {
        ownership.armPassThrough();
        AgentDiagnostics.debug(AGENT_ID, "hook.rollback", "pass-through-armed");
        try {
            boolean posted =
                    new Handler(Looper.getMainLooper())
                            .post(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            failTerminal(reason, failure);
                                        }
                                    });
            if (posted) return;
        } catch (Throwable ignored) {
        }
        AgentContext current = context;
        if (current != null) {
            current.scheduler()
                    .submit(
                            new Runnable() {
                                @Override
                                public void run() {
                                    failTerminal(reason, failure);
                                }
                            });
        }
    }

    private void failTerminal(String reason, Throwable failure) {
        AgentReadinessCallback callback;
        synchronized (lifecycleLock) {
            if (stopped || terminalReported) return;
            terminalReported = true;
            running = false;
            callback = readiness;
        }
        boolean released = ownership.release();
        AgentDiagnostics.info(
                AGENT_ID,
                "hook.rollback",
                released ? "uninstalled" : "failed",
                "hook_count",
                released ? 0 : 1);
        JSONObject details = new JSONObject();
        put(details, "profile", profile == null ? "unmatched" : profile.id);
        if (failure != null) put(details, "failure", failureClass(failure));
        AgentDiagnostics.error(
                AGENT_ID,
                "agent.runtime",
                "failed",
                "reason",
                reason,
                "hook_released",
                released,
                "exception",
                failureClass(failure));
        if (callback != null) callback.failed(reason, details);
    }

    private void ready(JSONObject details) {
        AgentReadinessCallback callback;
        synchronized (lifecycleLock) {
            if (stopped || initialReported) return;
            initialReported = true;
            callback = readiness;
        }
        if (callback == null) return;
        callback.ready(details);
        AgentDiagnostics.info(AGENT_ID, "agent.start", "complete");
    }

    private void failStartup(String reason, Throwable failure) {
        AgentReadinessCallback callback;
        synchronized (lifecycleLock) {
            if (stopped || initialReported) return;
            initialReported = true;
            running = false;
            ownership.armPassThrough();
            callback = readiness;
        }
        if (callback == null) return;
        boolean released = ownership.release();
        JSONObject details = new JSONObject();
        if (profile != null) put(details, "profile", profile.id);
        if (failure != null) put(details, "failure", failureClass(failure));
        callback.failed(reason, details);
        AgentDiagnostics.error(
                AGENT_ID,
                "agent.start",
                "failed",
                "reason",
                reason,
                "hook_released",
                released,
                "exception",
                failureClass(failure));
    }

    private boolean postMain(Runnable runnable) {
        try {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                runnable.run();
                return true;
            }
            return new Handler(Looper.getMainLooper()).post(runnable);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean accepts(AgentConfig config) {
        return config != null
                && SettingsEngineeringMenuPolicy.acceptsConfig(config.enabled(), config.raw());
    }

    private static String boundedType(SettingsEngineeringMenuCapabilities resolved) {
        try {
            int type = resolved.validationType();
            return type == 1 ? "1" : type == 2 ? "2" : "other";
        } catch (Throwable ignored) {
            return "other";
        }
    }

    private static String readProcessName() throws Exception {
        // Review-tail B1: shared helper; an absent authoritative name stays
        // empty (unsupported), never a PID guess.
        String name = SettingsEngineeringMenuProcessName.current();
        return name == null ? "" : name;
    }

    private static String failureClass(Throwable failure) {
        Throwable value = failure;
        if (failure instanceof InvocationTargetException
                && ((InvocationTargetException) failure).getCause() != null) {
            value = ((InvocationTargetException) failure).getCause();
        }
        return AgentDiagnostics.failureClass(value);
    }

    private static void put(JSONObject target, String key, Object value) {
        try {
            target.put(key, value);
        } catch (Throwable ignored) {
        }
    }
}
