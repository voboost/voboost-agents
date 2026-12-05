package ru.voboost.agents.vehicle.drive.outing;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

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
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Exact VehicleAir adapter for the OEM delayed Outing speed fallback. */
public final class VehicleDriveOutingPolicyRuntime implements AgentAsync {
    private static final String AGENT_ID = VehicleDriveOutingAgent.AGENT_ID;
    private static final int HOOK_COUNT = 8;
    private static final String SERVICE_FAULT = "outing-service-transition";

    private final VehicleDriveOutingNotifications notifications =
            new VehicleDriveOutingNotifications();
    private VehicleDriveOutingNotifications.Surface notificationSurface;

    private final ThreadLocal<Object> startupService = new ThreadLocal<>();
    private final ThreadLocal<Boolean> automaticRequest = new ThreadLocal<>();
    private java.util.concurrent.Executor notificationExecutor;
    private final Object lifecycleLock = new Object();
    private final VehicleDriveOutingPolicyState state = new VehicleDriveOutingPolicyState();
    private final AgentCallbackFence callbackFence = new AgentCallbackFence();

    private AgentContext context;
    private Context hostContext;
    private Handler mainHandler;
    private AgentScheduler.Task preflightTask;
    private AgentReadinessCallback readiness;
    private VehicleDriveOutingPolicyHookTransaction hooks;
    private VehicleDriveOutingPolicyHookTransaction serviceHooks;
    private boolean installingPolicy;
    private boolean serviceLossPending;
    private Object confirmedService;
    private int serviceTransitions;
    private long serviceEpoch;
    private String serviceWaitReason;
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
            throw new IllegalArgumentException("outing-start-input-required");
        }
        synchronized (lifecycleLock) {
            if (context != null) throw new IllegalStateException("outing-already-started");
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
            final Handler notificationHandler = mainHandler;
            notificationExecutor =
                    new java.util.concurrent.Executor() {
                        @Override
                        public void execute(Runnable task) {
                            if (!notificationHandler.post(task))
                                throw new IllegalStateException(
                                        "outing-notification-dispatch-rejected");
                        }
                    };
        } catch (Throwable failure) {
            reportFailure("main-bootstrap-dispatch-failed", failure);
            return cancellation();
        }
        AgentDiagnostics.info(AGENT_ID, "agent.start", "requested", "generation", generation);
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
        notifications.clear();
        policy = VehicleDriveOutingPolicyConfig.parse(config == null ? "{}" : config.raw());
        AgentDiagnostics.info(
                AGENT_ID,
                "outing.config",
                "applied",
                "exit_target",
                policy.exitTarget,
                "above_speed",
                policy.aboveSpeed);
    }

    @Override
    public void stop() {
        final AgentScheduler.Task task;
        final VehicleDriveOutingPolicyHookTransaction transaction;
        final VehicleDriveOutingPolicyHookTransaction observer;
        synchronized (lifecycleLock) {
            if (stopped && context == null && hooks == null && serviceHooks == null) {
                AgentDiagnostics.debug(AGENT_ID, "agent.stop", "already-stopped");
                return;
            }
            stopped = true;
            running = false;
            callbackFence.close();
            // Return cleanup debt to the lifecycle controller, not a successful stop with
            // a transaction still in flight. The installer publishes any retained handles.
            if (installingPolicy) throw new IllegalStateException("outing-policy-install-pending");
            task = preflightTask;
            preflightTask = null;
            transaction = hooks;
            observer = serviceHooks;
        }
        // Admission closes first, then the accepted in-flight callbacks
        // drain bounded: a stop never claims completion while a CAN read
        // or write accepted before the stop is still executing (review-tail
        // A4); a held drain surfaces agent-callback-drain-pending and keeps
        // the cleanup pending instead.
        callbackFence.closeAndDrain();
        state.stop();
        notifications.clear();
        if (task != null) task.cancel();
        if (observer != null) observer.close();
        if (transaction != null) transaction.close();
        synchronized (lifecycleLock) {
            if (hooks == transaction) hooks = null;
            if (serviceHooks == observer) serviceHooks = null;
            confirmedService = null;
            context = null;
            hostContext = null;
            mainHandler = null;
            notificationExecutor = null;
            readiness = null;
        }
        AgentDiagnostics.info(AGENT_ID, "outing.rollback", "complete");
    }

    private AgentStartHandle cancellation() {
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                VehicleDriveOutingPolicyRuntime.this.stop();
            }
        };
    }

    private void preflight(final long expectedGeneration) {
        try {
            String process = VehicleDriveOutingPolicyIdentity.readProcessCmdline();
            final Context host = hostContext;
            if (host == null) throw new PreflightFailure("unsupported-process");
            final VehicleDriveOutingPolicyProfile.Capabilities resolved;
            try {
                resolved =
                        VehicleDriveOutingRuntimeProbe.requireVehicle(
                                process, host.getPackageName(), context.targetClassLoader());
            } catch (Throwable failure) {
                throw new PreflightFailure("semantic-runtime-probe-rejected", failure);
            }
            notificationSurface =
                    VehicleDriveOutingNotifications.Surface.resolve(context.targetClassLoader());
            final VehicleDriveOutingRuntimeProbe.ServiceLifecycle services;
            try {
                services =
                        VehicleDriveOutingRuntimeProbe.ServiceLifecycle.resolve(
                                context.targetClassLoader());
            } catch (Throwable failure) {
                throw new PreflightFailure("oem-service-observer-unavailable", failure);
            }
            final Executor dispatch = notificationExecutor;
            Handler handler = mainHandler;
            if (handler == null
                    || !handler.post(
                            new Runnable() {
                                @Override
                                public void run() {
                                    observeServicesOnMain(
                                            expectedGeneration, resolved, services, dispatch);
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

    void observeServicesOnMain(
            final long generation,
            final VehicleDriveOutingPolicyProfile.Capabilities resolved,
            final VehicleDriveOutingRuntimeProbe.ServiceLifecycle lifecycle,
            final Executor dispatch) {
        final HookMethod observer =
                new HookMethod() {
                    @Override
                    protected void before(HookParam param) {
                        suspendForServiceTransition(generation);
                    }

                    @Override
                    protected void after(HookParam param) {
                        onServiceChanged(generation, resolved, lifecycle.services, dispatch);
                    }
                };
        try {
            synchronized (lifecycleLock) {
                if (!isCurrent(generation) || serviceHooks != null) return;
                try {
                    final AgentContext installingContext = context;
                    serviceHooks =
                            VehicleDriveOutingPolicyHookTransaction.install(
                                    installer(installingContext),
                                    Arrays.asList(
                                            new VehicleDriveOutingPolicyHookTransaction.Request(
                                                    lifecycle.create, observer),
                                            new VehicleDriveOutingPolicyHookTransaction.Request(
                                                    lifecycle.stop, observer)));
                } catch (VehicleDriveOutingPolicyHookTransaction.InstallFailure failure) {
                    serviceHooks = failure.pendingCleanup();
                    throw failure;
                }
            }
        } catch (Exception failure) {
            reportFailure("oem-service-observer-install-failed", failure);
            return;
        }
        // Observe first, then take the initial snapshot on the same looper.
        bootstrapOnMain(generation, resolved, lifecycle.services);
    }

    private static VehicleDriveOutingPolicyHookTransaction.Installer installer(
            final AgentContext context) {
        return new VehicleDriveOutingPolicyHookTransaction.Installer() {
            @Override
            public HookHandle install(java.lang.reflect.Member member, HookMethod callback) {
                return context.hooker().hook(member, callback);
            }
        };
    }

    // Called with lifecycleLock held.
    private boolean isCurrent(long generation) {
        return !stopped && !failureReported && context != null && generation == lifecycleGeneration;
    }

    private void suspendForServiceTransition(long generation) {
        final AgentContext suspended;
        synchronized (lifecycleLock) {
            if (!isCurrent(generation)) return;
            serviceTransitions++;
            serviceEpoch++;
            if (!running) return;
            running = false;
            callbackFence.close();
            state.suspend();
            notifications.clear();
            suspended = context;
        }
        try {
            suspended.reportRetryableFault(
                    SERVICE_FAULT, "oem-service-transition", new JSONObject());
        } catch (Throwable failure) {
            logServiceFailure("transition-status-failed", failure);
        }
    }

    private void onServiceChanged(
            final long generation,
            final VehicleDriveOutingPolicyProfile.Capabilities resolved,
            final VehicleDriveOutingRuntimeProbe.Resolver<Map<String, Object>> services,
            Executor dispatch) {
        try {
            final long epoch;
            final boolean wasReady;
            final Object expectedService;
            synchronized (lifecycleLock) {
                if (!isCurrent(generation) || serviceTransitions == 0) return;
                if (--serviceTransitions != 0 || serviceLossPending) return;
                epoch = serviceEpoch;
                wasReady = ready;
                expectedService = confirmedService;
            }
            // Record a completed loss now; a later service start must not hide it.
            PreflightFailure rejection = null;
            if (wasReady) {
                try {
                    requireActiveService(services, expectedService);
                } catch (PreflightFailure failure) {
                    rejection = failure;
                }
            }
            final PreflightFailure loss = rejection;
            synchronized (lifecycleLock) {
                if (!stableServiceEpoch(generation, epoch)) return;
                if (loss != null) serviceLossPending = true;
            }
            // The terminal callback can remove the observer; leave the OEM stack first.
            dispatch.execute(
                    new Runnable() {
                        @Override
                        public void run() {
                            if (loss != null) reportFailure(loss.reason, loss.getCause());
                            else if (wasReady)
                                resumeServicePolicy(generation, epoch, resolved, services);
                            else bootstrapOnMain(generation, resolved, services);
                        }
                    });
        } catch (final Throwable failure) {
            final AgentContext activeContext;
            synchronized (lifecycleLock) {
                if (!isCurrent(generation)) return;
                serviceLossPending = true;
                activeContext = context;
            }
            // If the main looper rejects dispatch, report via the existing worker scheduler.
            try {
                activeContext
                        .scheduler()
                        .submit(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        reportFailure("oem-service-dispatch-failed", failure);
                                    }
                                });
            } catch (Throwable dispatchFailure) {
                logServiceFailure("fault-report-failed", dispatchFailure);
            }
        }
    }

    // Called with lifecycleLock held.
    private boolean stableServiceEpoch(long generation, long epoch) {
        return isCurrent(generation)
                && serviceTransitions == 0
                && !serviceLossPending
                && serviceEpoch == epoch;
    }

    private void resumeServicePolicy(
            long generation,
            long epoch,
            VehicleDriveOutingPolicyProfile.Capabilities resolved,
            VehicleDriveOutingRuntimeProbe.Resolver<Map<String, Object>> services) {
        try {
            final Object expectedService;
            synchronized (lifecycleLock) {
                if (!stableServiceEpoch(generation, epoch) || running) return;
                expectedService = confirmedService;
            }
            callbackFence.drain();
            requireActiveService(services, expectedService);
            long sampledAccGeneration = state.accGeneration();
            boolean liveAccOn = false;
            Integer liveMode = null;
            try {
                liveAccOn = readAccOn(resolved);
                if (liveAccOn) liveMode = Integer.valueOf(readMode(resolved));
            } catch (Throwable failure) {
                logServiceFailure("resume-readback-unavailable", failure);
            }
            final AgentContext resumed;
            synchronized (lifecycleLock) {
                if (!stableServiceEpoch(generation, epoch)) return;
                state.resume(sampledAccGeneration, liveAccOn, liveMode);
                callbackFence.open();
                running = true;
                resumed = context;
            }
            resumed.clearFault(SERVICE_FAULT);
        } catch (PreflightFailure failure) {
            reportFailure(failure.reason, failure.getCause());
        } catch (Throwable failure) {
            reportFailure("oem-service-revalidation-failed", failure);
        }
    }

    private static void logServiceFailure(String reason, Throwable failure) {
        AgentDiagnostics.error(
                AGENT_ID,
                "outing.service",
                reason,
                "exception",
                AgentDiagnostics.failureClass(failure));
    }

    private void bootstrapOnMain(
            long expectedGeneration,
            VehicleDriveOutingPolicyProfile.Capabilities resolved,
            VehicleDriveOutingRuntimeProbe.Resolver<Map<String, Object>> startedServices) {
        try {
            bootstrapTransactionOnMain(expectedGeneration, resolved, startedServices);
        } catch (Throwable failure) {
            state.stop();
            synchronized (lifecycleLock) {
                running = false;
            }
            AgentDiagnostics.error(
                    AGENT_ID,
                    "outing.bootstrap",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
            try {
                reportFailure("main-bootstrap-failed", failure);
            } catch (Throwable callbackFailure) {
                AgentDiagnostics.error(
                        AGENT_ID,
                        "outing.bootstrap",
                        "failure-callback-rejected",
                        "exception",
                        AgentDiagnostics.failureClass(callbackFailure));
            }
        }
    }

    private void bootstrapTransactionOnMain(
            long expectedGeneration,
            final VehicleDriveOutingPolicyProfile.Capabilities resolved,
            VehicleDriveOutingRuntimeProbe.Resolver<Map<String, Object>> startedServices)
            throws Exception {
        final long epoch;
        synchronized (lifecycleLock) {
            if (!isCurrent(expectedGeneration)
                    || serviceTransitions != 0
                    || serviceLossPending
                    || ready
                    || hooks != null
                    || installingPolicy) return;
            epoch = serviceEpoch;
        }
        final Object service;
        try {
            service = requireActiveService(startedServices, null);
        } catch (PreflightFailure rejection) {
            if (!rejection.reason.equals(serviceWaitReason)) {
                serviceWaitReason = rejection.reason;
                AgentDiagnostics.debug(
                        AGENT_ID, "outing.service", "waiting", "reason", rejection.reason);
            }
            return;
        }
        AgentDiagnostics.debug(
                AGENT_ID,
                "profile.gate",
                "accepted",
                "process",
                VehicleDriveOutingPolicyProfile.PROCESS,
                "profile",
                VehicleDriveOutingPolicyProfile.PROFILE_ID);
        refreshPolicyState(expectedGeneration, resolved);

        List<VehicleDriveOutingPolicyHookTransaction.Request> requests = new ArrayList<>();
        requests.add(
                new VehicleDriveOutingPolicyHookTransaction.Request(
                        resolved.feedback,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam param) {
                                observeFeedback(param, resolved);
                            }
                        }));
        requests.add(
                new VehicleDriveOutingPolicyHookTransaction.Request(
                        resolved.acc,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam param) {
                                observeAcc(param, resolved, expectedGeneration);
                            }
                        }));
        requests.add(
                new VehicleDriveOutingPolicyHookTransaction.Request(
                        resolved.fallbackRun,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                onFallback(param, resolved);
                            }
                        }));

        requests.add(
                new VehicleDriveOutingPolicyHookTransaction.Request(
                        resolved.setDriveMode,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                AgentCallbackFence.Ticket ticket = callbackFence.enter();
                                if (ticket == null) return;
                                try {
                                    if (running) {
                                        Object scopedStartup = startupService.get();
                                        boolean automatic =
                                                Boolean.TRUE.equals(automaticRequest.get())
                                                        || (scopedStartup != null
                                                                && resolved.driveManager.get(
                                                                                scopedStartup)
                                                                        == param.thiz());
                                        if (!automatic) notifications.clear();
                                        // Read before the OEM setter writes CAN. A mode-change
                                        // notification may be delayed or absent; never record
                                        // the requested value as a confirmed previous mode.
                                        long readToken = state.beginModeRead();
                                        int liveMode = readMode(resolved);
                                        if (!state.completeModeRead(readToken, liveMode)) return;
                                        Object startup = startupService.get();
                                        Integer requested = param.arg(0);
                                        if (startup != null
                                                && resolved.driveManager.get(startup)
                                                        == param.thiz()
                                                && requested != null
                                                && requested.intValue()
                                                        == VehicleDriveOutingPolicyState
                                                                .MODE_COMFORT
                                                && liveMode
                                                        == VehicleDriveOutingPolicyState
                                                                .MODE_OUTING) {
                                            VehicleDriveOutingPolicyState.Decision decision =
                                                    state.decide(policy, liveMode);
                                            if (decision.action
                                                    == VehicleDriveOutingPolicyState.Action
                                                            .KEEP_OUTING) {
                                                param.setResult(null);
                                            } else if (decision.action
                                                    == VehicleDriveOutingPolicyState.Action
                                                            .RESTORE_PREVIOUS) {
                                                notifications.requested(decision.targetMode);
                                                param.args()[1] =
                                                        Integer.valueOf(decision.targetMode);
                                            }
                                            AgentDiagnostics.info(
                                                    AGENT_ID,
                                                    "outing.startup-fallback",
                                                    "decided",
                                                    "action",
                                                    decision.action.name());
                                        }
                                    }
                                } catch (Throwable failure) {
                                    AgentDiagnostics.error(
                                            AGENT_ID,
                                            "outing.transition",
                                            "mode-unavailable",
                                            "exception",
                                            AgentDiagnostics.failureClass(failure));
                                } finally {
                                    ticket.close();
                                }
                            }

                            @Override
                            protected void after(HookParam param) {
                                AgentCallbackFence.Ticket ticket = callbackFence.enter();
                                if (ticket == null) return;
                                try {
                                    if (running && startupService.get() != null) {
                                        if (param.throwable() != null) notifications.clear();
                                        else announceConfirmed(readMode(resolved), resolved);
                                    }
                                } catch (Throwable failure) {
                                    notifications.clear();
                                    AgentDiagnostics.error(
                                            AGENT_ID,
                                            "outing.notification",
                                            "readback-unavailable",
                                            "exception",
                                            AgentDiagnostics.failureClass(failure));
                                } finally {
                                    ticket.close();
                                }
                            }
                        }));

        requests.add(
                new VehicleDriveOutingPolicyHookTransaction.Request(
                        resolved.driveManager.getDeclaringClass().getDeclaredMethod("onCreate"),
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) throws Throwable {
                                AgentCallbackFence.Ticket ticket = callbackFence.enter();
                                if (ticket == null) return;
                                Object previous = startupService.get();
                                VehicleDriveOutingNotifications.Scope notificationScope =
                                        notifications.enter();
                                startupService.set(param.thiz());
                                try {
                                    try {
                                        param.setResult(param.invokeOriginal(param.args()));
                                    } catch (Throwable failure) {
                                        param.setThrowable(failure);
                                    }
                                } finally {
                                    notifications.leave(notificationScope);
                                    if (previous == null) startupService.remove();
                                    else startupService.set(previous);
                                    ticket.close();
                                }
                            }
                        }));

        if (notificationSurface != null) {
            requests.add(
                    new VehicleDriveOutingPolicyHookTransaction.Request(
                            notificationSurface.speedChanged,
                            new HookMethod() {
                                @Override
                                protected void before(HookParam param) throws Throwable {
                                    AgentCallbackFence.Ticket ticket = callbackFence.enter();
                                    if (ticket == null) return;
                                    if (!running
                                            || !resolved.listenerClass.isInstance(param.thiz())) {
                                        ticket.close();
                                        return;
                                    }
                                    VehicleDriveOutingNotifications.Scope value =
                                            notifications.enter();
                                    try {
                                        try {
                                            param.setResult(param.invokeOriginal(param.args()));
                                        } catch (Throwable failure) {
                                            param.setThrowable(failure);
                                        }
                                    } finally {
                                        notifications.leave(value);
                                        ticket.close();
                                    }
                                }
                            }));
            requests.add(
                    new VehicleDriveOutingPolicyHookTransaction.Request(
                            notificationSurface.makeText,
                            new HookMethod() {
                                @Override
                                protected void after(HookParam param) {
                                    AgentCallbackFence.Ticket ticket = callbackFence.enter();
                                    if (ticket == null) return;
                                    try {
                                        if (!running
                                                || !notifications.active()
                                                || param.throwable() != null
                                                || !notificationSurface.isFallbackText(
                                                        param.<Context>arg(0), param.arg(1)))
                                            return;
                                        int liveMode = readMode(resolved);
                                        state.onConfirmedMode(liveMode);
                                        VehicleDriveOutingPolicyState.Decision decision =
                                                state.decide(policy, liveMode);
                                        if (decision.action
                                                != VehicleDriveOutingPolicyState.Action.OEM) {
                                            notifications.capture(param.result());
                                            if (decision.action
                                                    == VehicleDriveOutingPolicyState.Action
                                                            .KEEP_OUTING) {
                                                notifications.requested(liveMode);
                                            }
                                        }
                                    } catch (Throwable failure) {
                                        AgentDiagnostics.error(
                                                AGENT_ID,
                                                "outing.notification",
                                                "oem-pass-through",
                                                "exception",
                                                AgentDiagnostics.failureClass(failure));
                                    } finally {
                                        ticket.close();
                                    }
                                }
                            }));
            requests.add(
                    new VehicleDriveOutingPolicyHookTransaction.Request(
                            notificationSurface.show,
                            new HookMethod() {
                                @Override
                                protected void before(HookParam param) {
                                    AgentCallbackFence.Ticket ticket = callbackFence.enter();
                                    if (ticket == null) return;
                                    try {
                                        if (running && notifications.suppress(param.thiz())) {
                                            param.setResult(null);
                                            announceConfirmed(readMode(resolved), resolved);
                                        }
                                    } catch (Throwable failure) {
                                        AgentDiagnostics.error(
                                                AGENT_ID,
                                                "outing.notification",
                                                "readback-unavailable",
                                                "exception",
                                                AgentDiagnostics.failureClass(failure));
                                    } finally {
                                        ticket.close();
                                    }
                                }
                            }));
        }

        final AgentContext installingContext;
        synchronized (lifecycleLock) {
            if (!stableServiceEpoch(expectedGeneration, epoch)
                    || hooks != null
                    || installingPolicy) {
                state.stop();
                return;
            }
            installingPolicy = true;
            installingContext = context;
        }
        VehicleDriveOutingPolicyHookTransaction installed = null;
        VehicleDriveOutingPolicyHookTransaction.InstallFailure installFailure = null;
        try {
            installed =
                    VehicleDriveOutingPolicyHookTransaction.install(
                            installer(installingContext), requests);
        } catch (VehicleDriveOutingPolicyHookTransaction.InstallFailure failure) {
            installFailure = failure;
        } finally {
            synchronized (lifecycleLock) {
                hooks = installFailure == null ? installed : installFailure.pendingCleanup();
                installingPolicy = false;
            }
        }
        if (installFailure != null) {
            reportFailure("hook-install-failed", installFailure);
            return;
        }
        final boolean invalidated;
        synchronized (lifecycleLock) {
            if (stopped) return; // The controller owns cleanup, including late handles.
            invalidated = !stableServiceEpoch(expectedGeneration, epoch);
            if (!invalidated) {
                confirmedService = service;
                callbackFence.open();
                running = true;
            }
        }
        if (invalidated) {
            reportFailure("oem-service-changed-during-install", null);
            return;
        }
        AgentDiagnostics.info(
                AGENT_ID,
                "outing.hook",
                "installed",
                "profile",
                VehicleDriveOutingPolicyProfile.PROFILE_ID,
                "hook_count",
                HOOK_COUNT);
        reportReady();
    }

    private void refreshPolicyState(
            long expectedGeneration, VehicleDriveOutingPolicyProfile.Capabilities resolved) {
        boolean initialAccOn = false;
        try {
            initialAccOn = readAccOn(resolved);
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "outing.bootstrap",
                    "acc-unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
        state.start(expectedGeneration, initialAccOn);
        if (initialAccOn) {
            try {
                state.onConfirmedMode(readMode(resolved));
            } catch (Throwable failure) {
                AgentDiagnostics.error(
                        AGENT_ID,
                        "outing.bootstrap",
                        "mode-unavailable",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        }
    }

    private static Object requireActiveService(
            VehicleDriveOutingRuntimeProbe.Resolver<Map<String, Object>> activeServices,
            Object expected)
            throws PreflightFailure {
        final Map<String, Object> services;
        try {
            services = activeServices.resolve();
        } catch (Throwable failure) {
            throw new PreflightFailure("oem-service-unconfirmed", failure);
        }
        if (services != null
                && services.containsKey(VehicleDriveOutingPolicyProfile.ALTERNATE_SERVICE_CLASS)) {
            throw new PreflightFailure("oem-service-unsupported");
        }
        Object service =
                services == null
                        ? null
                        : services.get(VehicleDriveOutingPolicyProfile.SERVICE_CLASS);
        if (service == null || (expected != null && service != expected)) {
            throw new PreflightFailure("oem-service-unconfirmed");
        }
        return service;
    }

    private void observeAcc(
            HookParam param,
            VehicleDriveOutingPolicyProfile.Capabilities resolved,
            long generation) {
        if (!resolved.listenerClass.isInstance(param.thiz())) return;
        Integer value = param.arg(0);
        if (value == null) return;
        final AgentCallbackFence.Ticket ticket;
        final long snapshotToken;
        synchronized (lifecycleLock) {
            if (!isCurrent(generation) || serviceLossPending) return;
            if (!running) {
                // Retain continuity evidence only. Never read CAN or act while suspended.
                if (ready) state.onAccState(value.intValue());
                return;
            }
            ticket = callbackFence.enter();
            if (ticket == null) return;
            snapshotToken = state.onAccState(value.intValue());
            if (value.intValue() <= 0) notifications.clear();
        }
        try {
            if (snapshotToken >= 0) {
                state.onAccSnapshot(snapshotToken, readMode(resolved));
            }
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "outing.acc",
                    "mode-unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        } finally {
            ticket.close();
        }
    }

    private void observeFeedback(
            HookParam param, VehicleDriveOutingPolicyProfile.Capabilities resolved) {
        AgentCallbackFence.Ticket ticket = callbackFence.enter();
        if (ticket == null) return;
        try {
            observeFeedbackAdmitted(param, resolved);
        } finally {
            ticket.close();
        }
    }

    /** The admitted feedback observation (the ticket gates the mode read). */
    private void observeFeedbackAdmitted(
            HookParam param, VehicleDriveOutingPolicyProfile.Capabilities resolved) {
        if (!running || !resolved.listenerClass.isInstance(param.thiz())) return;
        Object changed = param.arg(0);
        Integer status = param.arg(1);
        if (changed != resolved.modeChanged || status == null || status.intValue() != 1) return;
        long readToken = state.beginModeRead();
        try {
            int mode = readMode(resolved);
            if (!state.completeModeRead(readToken, mode)) return;
            announceConfirmed(mode, resolved);
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "outing.feedback",
                    "confirmed",
                    "mode",
                    mode,
                    "previous_mode",
                    state.previousMode());
        } catch (Throwable failure) {
            if (!state.failModeRead(readToken)) return;
            notifications.clear();
            AgentDiagnostics.error(
                    AGENT_ID,
                    "outing.feedback",
                    "read-unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private void onFallback(
            HookParam param, VehicleDriveOutingPolicyProfile.Capabilities resolved) {
        AgentCallbackFence.Ticket ticket = callbackFence.enter();
        if (ticket == null) return;
        try {
            if (!running || !resolved.fallbackClass.isInstance(param.thiz())) return;
            onFallbackAdmitted(param, resolved);
        } finally {
            ticket.close();
        }
    }

    /** The admitted fallback decision (the ticket gates the CAN reads). */
    private void onFallbackAdmitted(
            HookParam param, VehicleDriveOutingPolicyProfile.Capabilities resolved) {
        if (!running || !resolved.fallbackClass.isInstance(param.thiz())) return;
        try {
            int liveMode = readMode(resolved);
            // The current CAN read is authoritative even when the BCM notification
            // was missed. Keep the last observed non-Outing mode for restoration.
            state.onConfirmedMode(liveMode);
            VehicleDriveOutingPolicyState.Decision decision = state.decide(policy, liveMode);
            if (decision.action == VehicleDriveOutingPolicyState.Action.KEEP_OUTING) {
                param.setResult(null);
                AgentDiagnostics.info(
                        AGENT_ID, "outing.fallback", "suppressed", "live_mode", liveMode);
                return;
            }
            if (decision.action == VehicleDriveOutingPolicyState.Action.RESTORE_PREVIOUS) {
                Object listener = resolved.runnableOwner.get(param.thiz());
                Object service = resolved.listenerService.get(listener);
                Object manager = resolved.driveManager.get(service);
                if (manager == null) throw new IllegalStateException("drive-manager-unavailable");
                notifications.requested(decision.targetMode);
                Boolean previousAutomatic = automaticRequest.get();
                automaticRequest.set(Boolean.TRUE);
                try {
                    invoke(resolved.setDriveMode, manager, Integer.valueOf(decision.targetMode));
                } finally {
                    if (previousAutomatic == null) automaticRequest.remove();
                    else automaticRequest.set(previousAutomatic);
                }
                param.setResult(null);
                // A successful request owns this fallback. An unavailable
                // readback must never re-admit the OEM Comfort write.
                try {
                    announceConfirmed(readMode(resolved), resolved);
                } catch (Throwable readbackFailure) {
                    AgentDiagnostics.info(
                            AGENT_ID,
                            "outing.fallback",
                            "awaiting-confirmation",
                            "exception",
                            AgentDiagnostics.failureClass(readbackFailure));
                }
                AgentDiagnostics.info(
                        AGENT_ID,
                        "outing.fallback",
                        "previous-requested",
                        "targetMode",
                        decision.targetMode);
            }
        } catch (Throwable failure) {
            notifications.clear();
            AgentDiagnostics.error(
                    AGENT_ID,
                    "outing.fallback",
                    "oem-pass-through",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private void announceConfirmed(
            int mode, final VehicleDriveOutingPolicyProfile.Capabilities resolved) {
        final java.util.concurrent.Executor executor = notificationExecutor;
        if (notificationSurface == null || executor == null) return;
        final long token = notifications.enqueue(mode);
        if (token < 0) return;
        final long generation = lifecycleGeneration;
        try {
            executor.execute(
                    new Runnable() {
                        @Override
                        public void run() {
                            AgentCallbackFence.Ticket ticket = callbackFence.enter();
                            if (ticket == null) return;
                            try {
                                if (!running
                                        || stopped
                                        || generation != lifecycleGeneration
                                        || !readAccOn(resolved)) {
                                    notifications.clear();
                                    return;
                                }
                                int liveMode = readMode(resolved);
                                if (!notifications.consume(token, liveMode)) return;
                                notificationSurface.showConfirmed(hostContext, liveMode);
                                AgentDiagnostics.info(
                                        AGENT_ID,
                                        "outing.notification",
                                        "confirmed",
                                        "mode",
                                        liveMode);
                            } catch (Throwable failure) {
                                notifications.clear();
                                AgentDiagnostics.error(
                                        AGENT_ID,
                                        "outing.notification",
                                        "display-failed",
                                        "exception",
                                        AgentDiagnostics.failureClass(failure));
                            } finally {
                                ticket.close();
                            }
                        }
                    });
        } catch (Throwable failure) {
            notifications.clear();
            AgentDiagnostics.error(
                    AGENT_ID,
                    "outing.notification",
                    "dispatch-failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private static boolean readAccOn(VehicleDriveOutingPolicyProfile.Capabilities resolved)
            throws Throwable {
        Object manager = invoke(resolved.canBusGetInstance, null);
        Object value = invoke(resolved.getAccStatus, manager);
        return value instanceof Integer && ((Integer) value).intValue() > 0;
    }

    private static int readMode(VehicleDriveOutingPolicyProfile.Capabilities resolved)
            throws Throwable {
        Object manager = invoke(resolved.canBusGetInstance, null);
        Object value = invoke(resolved.getVehicleState, manager, resolved.drivingModeSet);
        if (!(value instanceof Integer)) throw new IllegalStateException("drive-mode-mismatch");
        return ((Integer) value).intValue();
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

    private void reportReady() {
        AgentReadinessCallback callback;
        synchronized (lifecycleLock) {
            if (stopped || failureReported || ready || !running) return;
            ready = true;
            callback = readiness;
        }
        JSONObject details = new JSONObject();
        put(details, "profile", VehicleDriveOutingPolicyProfile.PROFILE_ID);
        put(details, "adapter", VehicleDriveOutingPolicyProfile.ADAPTER_ID);
        put(details, "hookCount", HOOK_COUNT);
        put(details, "effectiveFrom", "next-exact-delayed-fallback");
        callback.ready(details);
    }

    private void reportFailure(String reason, Throwable failure) {
        AgentReadinessCallback callback;
        synchronized (lifecycleLock) {
            if (stopped || failureReported) return;
            failureReported = true;
            running = false;
            callbackFence.close();
            ready = false;
            confirmedService = null;
            callback = readiness;
        }
        state.stop();
        AgentDiagnostics.error(
                AGENT_ID,
                "agent.failure",
                "terminal",
                "reason",
                reason,
                "exception",
                AgentDiagnostics.failureClass(failure));
        JSONObject details = new JSONObject();
        put(details, "profile", VehicleDriveOutingPolicyProfile.PROFILE_ID);
        put(details, "adapter", VehicleDriveOutingPolicyProfile.ADAPTER_ID);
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
            super(reason, cause);
            this.reason = reason;
        }
    }
}
