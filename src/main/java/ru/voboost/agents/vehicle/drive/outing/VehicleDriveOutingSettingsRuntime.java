package ru.voboost.agents.vehicle.drive.outing;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentCallbackFence;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.ui.Registration;

/**
 * Exact VehicleSetting adapter of the Outing agent (review-tail A3): it publishes ONLY the screen
 * mount through the common UI ABI — the stock Drv tip-row button the qinggan materializer clones in
 * Outing mode, whose payload click opens the editor panel through the ScreenHost
 * (activity_individal_edit convention). The legacy startEditIndividual hook and its planned dialog
 * owner are gone: the OEM Individual route stays stock (startEditIndividual keeps launching
 * IndividualEditActivity with user tracking), and no voboost click path may swallow it or open a
 * throwing dialog.
 *
 * <p>Editor events are drafted locally (draft vs confirmed, review-tail A3): each event is
 * submitted as exactly one own-source option mutation, the effective runtime policy changes only
 * through the confirmed daemon snapshot in {@link #onConfigChanged}, which also re-publishes the
 * current mount (including a language change). All runtime callbacks are fenced through {@link
 * AgentCallbackFence} (review-tail A4): admission closes before stop, accepted in-flight callbacks
 * are drained bounded, and a callback released after stop can never re-publish or resurrect a
 * mount.
 */
public final class VehicleDriveOutingSettingsRuntime implements AgentAsync {
    private static final String AGENT_ID = VehicleDriveOutingAgent.AGENT_ID;

    private final Object lifecycleLock = new Object();
    private final AgentCallbackFence editorGate = new AgentCallbackFence();
    private final AgentCallbackFence configGate = new AgentCallbackFence();
    private AgentContext context;
    private Context hostContext;
    private Handler mainHandler;
    private AgentScheduler.Task preflightTask;
    private AgentReadinessCallback readiness;
    private VehicleDriveOutingPolicyHookTransaction hooks;
    private Registration uiPublication;
    private volatile VehicleDriveOutingMutationTracker mutations;
    private long lifecycleGeneration;
    private volatile VehicleDriveOutingPolicyConfig policy =
            VehicleDriveOutingPolicyConfig.original();
    private volatile boolean running;
    private boolean stopped;
    private boolean ready;
    private boolean failureReported;

    @Override
    public AgentStartHandle startAsync(
            final AgentContext ctx, final long generation, final AgentReadinessCallback callback) {
        if (ctx == null || callback == null || generation < 0) {
            throw new IllegalArgumentException("outing-settings-start-input-required");
        }
        synchronized (lifecycleLock) {
            if (context != null) throw new IllegalStateException("outing-settings-already-started");
            context = ctx;
            readiness = callback;
            lifecycleGeneration = generation;
            policy = VehicleDriveOutingPolicyConfig.parse(ctx.config().raw());
        }
        hostContext = ctx.androidContext();
        if (hostContext == null) {
            reportFailure("android-context-unavailable", null);
            return cancellation();
        }
        try {
            Looper looper = Looper.getMainLooper();
            if (looper == null) throw new IllegalStateException("main-looper-unavailable");
            mainHandler = new Handler(looper);
            mutations =
                    new VehicleDriveOutingMutationTracker(
                            new VehicleDriveOutingMutationTracker.Host() {
                                @Override
                                public long now() {
                                    return android.os.SystemClock.elapsedRealtime();
                                }

                                @Override
                                public long emit(String key, String value) {
                                    return VehicleDriveOutingCanonicalSubmitter.submitRequest(
                                            key, value);
                                }

                                @Override
                                public String poll(long request) {
                                    return AgentEvents.pollMutationAck(request);
                                }

                                @Override
                                public boolean confirm(String acknowledgement) {
                                    return AgentEntry.confirmMutationSnapshot(acknowledgement);
                                }

                                @Override
                                public void schedule(Runnable action) {
                                    Handler handler = mainHandler;
                                    if (handler == null || !handler.postDelayed(action, 250L)) {
                                        throw new IllegalStateException(
                                                "outing-ack-dispatch-rejected");
                                    }
                                }

                                @Override
                                public void cancel(Runnable action) {
                                    Handler handler = mainHandler;
                                    if (handler != null) handler.removeCallbacks(action);
                                }

                                @Override
                                public void finished(boolean confirmed) {
                                    republishConfirmedPolicy();
                                    if (!confirmed && running && !stopped) {
                                        ru.voboost.ui.Events.get()
                                                .emit(
                                                        "ui-qinggan",
                                                        "toast",
                                                        ru.voboost.ui.Lang.of(
                                                                        "ru",
                                                                        "Не удалось сохранить"
                                                                                + " изменение."
                                                                                + " Попробуйте ещё"
                                                                                + " раз.",
                                                                        "en",
                                                                        "Could not save the change."
                                                                                + " Try again.",
                                                                        "zh",
                                                                        "无法保存更改，请重试。")
                                                                .resolve(policy.voboostLanguage));
                                    }
                                }
                            });
        } catch (Throwable failure) {
            reportFailure("main-bootstrap-dispatch-failed", failure);
            return cancellation();
        }
        editorGate.open();
        configGate.open();
        AgentDiagnostics.info(
                AGENT_ID,
                "agent.start",
                "requested",
                "generation",
                generation,
                "surface",
                "settings");
        preflightTask =
                ctx.scheduler()
                        .submit(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        preflight(generation);
                                    }
                                });
        return cancellation();
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        if (config == null) {
            return;
        }
        final VehicleDriveOutingPolicyConfig updated =
                VehicleDriveOutingPolicyConfig.parse(config.raw());
        boolean republish;
        synchronized (lifecycleLock) {
            republish = policy == null || !policy.equals(updated);
            policy = updated;
        }
        if (republish) {
            republishConfirmedPolicy();
        }
    }

    /**
     * Re-publishes the mount from the current CONFIRMED policy (the daemon snapshot applied through
     * onConfigChanged — including language — is the sole effective policy source; the per-axis
     * drafts of a republishing user stay inside the publication's own editor state).
     */
    private void republishConfirmedPolicy() {
        final AgentContext ctx;
        final VehicleDriveOutingPolicyConfig current;
        AgentCallbackFence.Ticket ticket = editorGate.enter();
        if (ticket == null) {
            // Stop closed the admission before this confirmed change
            // landed: the mount transition belongs to no live publication.
            return;
        }
        try {
            synchronized (lifecycleLock) {
                if (!running || stopped || context == null) {
                    return;
                }
                ctx = context;
                current = policy;
            }
            Registration previous;
            synchronized (lifecycleLock) {
                previous = uiPublication;
            }
            try {
                final Registration created =
                        VehicleDriveOutingUiPublication.publish(
                                ctx.ui(), current, mutations, mutationActive());
                synchronized (lifecycleLock) {
                    if (running && !stopped) {
                        uiPublication = created;
                        if (previous != null) previous.close();
                    } else {
                        created.close();
                    }
                }
            } catch (Throwable failure) {
                AgentDiagnostics.error(
                        AGENT_ID,
                        "outing.ui.publish",
                        "failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        } finally {
            ticket.close();
        }
    }

    private java.util.function.BooleanSupplier mutationActive() {
        final VehicleDriveOutingMutationTracker accepted = mutations;
        return new java.util.function.BooleanSupplier() {
            @Override
            public boolean getAsBoolean() {
                return running && mutations == accepted;
            }
        };
    }

    @Override
    public void stop() {
        final AgentScheduler.Task task;
        final AgentContext activeContext;
        synchronized (lifecycleLock) {
            if (stopped && context == null) {
                AgentDiagnostics.debug(AGENT_ID, "agent.stop", "already-stopped");
                return;
            }
            stopped = true;
            running = false;
            task = preflightTask;
            preflightTask = null;
            activeContext = context;
        }
        // Admission closes FIRST: no new callback may enter after this
        // point, then the accepted in-flight callbacks drain bounded. A
        // drain that cannot complete keeps the lifecycle cleanup-pending —
        // replacement is refused until the pending callback finishes.
        editorGate.closeAndDrain();
        configGate.closeAndDrain();
        if (mutations != null) mutations.close();
        if (task != null) task.cancel();
        Registration publication;
        VehicleDriveOutingPolicyHookTransaction transaction;
        synchronized (lifecycleLock) {
            publication = uiPublication;
            uiPublication = null;
            transaction = hooks;
            hooks = null;
            context = null;
            hostContext = null;
            mainHandler = null;
            readiness = null;
        }
        if (publication != null) publication.close();
        if (transaction != null) {
            try {
                transaction.close();
            } catch (Throwable failure) {
                AgentDiagnostics.error(
                        AGENT_ID,
                        "outing.ui.hook",
                        "cleanup-failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        }
        AgentDiagnostics.info(AGENT_ID, "outing.ui.rollback", "complete");
    }

    private AgentStartHandle cancellation() {
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                VehicleDriveOutingSettingsRuntime.this.stop();
            }
        };
    }

    private void preflight(final long expectedGeneration) {
        try {
            String process = VehicleDriveOutingPolicyIdentity.readProcessCmdline();
            Context host = hostContext;
            if (host == null || context == null || stopped) {
                throw new PreflightFailure("unsupported-process");
            }
            try {
                VehicleDriveOutingRuntimeProbe.requireSettings(
                        process, host.getPackageName(), context.targetClassLoader());
            } catch (Throwable failure) {
                throw new PreflightFailure("semantic-runtime-probe-rejected", failure);
            }
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "profile.gate",
                    "accepted",
                    "process",
                    process,
                    "profile",
                    VehicleDriveOutingPolicySettingsProfile.PROFILE_ID);
            Handler handler = mainHandler;
            if (handler == null
                    || !handler.post(
                            new Runnable() {
                                @Override
                                public void run() {
                                    bootstrapOnMain(expectedGeneration);
                                }
                            })) {
                throw new PreflightFailure("main-bootstrap-dispatch-failed");
            }
        } catch (PreflightFailure failure) {
            reportFailure(failure.reason, failure.getCause());
        } catch (Throwable failure) {
            reportFailure("capability-detection-failed", failure);
        }
    }

    private void bootstrapOnMain(long expectedGeneration) {
        AgentCallbackFence.Ticket ticket = editorGate.enter();
        if (ticket == null) return;
        Throwable publicationFailure = null;
        try {
            synchronized (lifecycleLock) {
                if (stopped
                        || failureReported
                        || expectedGeneration != lifecycleGeneration
                        || context == null) return;
                running = true;
                try {
                    Registration previous = uiPublication;
                    uiPublication =
                            VehicleDriveOutingUiPublication.publish(
                                    context.ui(), policy, mutations, mutationActive());
                    if (previous != null) previous.close();
                } catch (Throwable failure) {
                    publicationFailure = failure;
                }
            }
        } finally {
            ticket.close();
        }
        // Readiness may synchronously stop this runtime. Release callback
        // admission first so cleanup never tries to drain its own ticket.
        if (publicationFailure != null) {
            reportFailure("ui-publication-failed", publicationFailure);
            return;
        }
        AgentDiagnostics.info(
                AGENT_ID,
                "outing.ui.hook",
                "installed",
                "profile",
                VehicleDriveOutingPolicySettingsProfile.PROFILE_ID,
                "route",
                "oem-start-edit-individual-stock");
        reportReady();
    }

    private void reportReady() {
        AgentReadinessCallback callback;
        synchronized (lifecycleLock) {
            if (stopped || failureReported || ready || !running) return;
            ready = true;
            callback = readiness;
        }
        JSONObject details = new JSONObject();
        put(details, "profile", VehicleDriveOutingPolicySettingsProfile.PROFILE_ID);
        put(details, "adapter", VehicleDriveOutingPolicySettingsProfile.ADAPTER_ID);
        put(details, "hookCount", 0);
        put(details, "effectiveFrom", "next-outing-settings-click");
        put(details, "stockIndividualRoute", "preserved");
        callback.ready(details);
    }

    private void reportFailure(String reason, Throwable failure) {
        AgentReadinessCallback callback;
        synchronized (lifecycleLock) {
            if (stopped || failureReported) return;
            failureReported = true;
            running = false;
            callback = readiness;
        }
        AgentDiagnostics.error(
                AGENT_ID,
                "agent.failure",
                "terminal",
                "reason",
                reason,
                "exception",
                AgentDiagnostics.failureClass(failure));
        JSONObject details = new JSONObject();
        put(details, "profile", VehicleDriveOutingPolicySettingsProfile.PROFILE_ID);
        put(details, "adapter", VehicleDriveOutingPolicySettingsProfile.ADAPTER_ID);
        put(details, "exception", AgentDiagnostics.failureClass(failure));
        if (callback != null) callback.failed(reason, details);
    }

    private static void put(JSONObject target, String key, Object value) {
        try {
            target.put(key, value);
        } catch (Throwable ignored) {
        }
    }

    private static final class PreflightFailure extends Exception {
        final String reason;

        PreflightFailure(String reason) {
            this(reason, null);
        }

        PreflightFailure(String reason, Throwable cause) {
            super(cause);
            this.reason = reason;
        }
    }
}
