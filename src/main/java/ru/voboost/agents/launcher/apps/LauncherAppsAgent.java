package ru.voboost.agents.launcher.apps;

import java.util.Locale;
import java.util.Set;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;

/** Declarative launcher placement agent with fenced asynchronous readiness. */
public final class LauncherAppsAgent implements AgentAsync, AgentCacheQuiescence {
    interface MainCleanupExecutor {
        void run(AgentContext context, Runnable action);
    }

    interface StopWaitPolicy {
        boolean mayWait();
    }

    private static final String AGENT_ID = "launcher";
    private final Object lock = new Object();
    private final LauncherAppsBootstrapHandshake<LauncherAppsRuntime> bootstrapHandshake =
            new LauncherAppsBootstrapHandshake<>();
    private final LauncherAppsReadinessGate readinessGate = new LauncherAppsReadinessGate();

    private AgentContext agentContext;
    private Context androidContext;
    private Handler mainHandler;
    private LauncherAppsConfig config;
    private LauncherAppsCapabilities capabilities;
    private String contractId;
    private AgentReadinessCallback readiness;
    private long lifecycleGeneration;
    private LauncherAppsRuntime runtime;
    private LauncherAppsReconciler reconciler;
    private boolean ready;
    private boolean failureReported;
    private boolean stopped;
    private MainCleanupExecutor mainCleanupExecutor =
            new MainCleanupExecutor() {
                @Override
                public void run(AgentContext context, Runnable action) {
                    context.scheduler().runOnMainThreadAndWait(action);
                }
            };
    private StopWaitPolicy stopWaitPolicy =
            new StopWaitPolicy() {
                @Override
                public boolean mayWait() {
                    return Looper.myLooper() != Looper.getMainLooper();
                }
            };

    @Override
    public AgentStartHandle startAsync(
            AgentContext context, long generation, AgentReadinessCallback callback) {
        if (context == null || callback == null || generation < 0) {
            throw new IllegalArgumentException("launcher-start-input-required");
        }
        synchronized (lock) {
            if (agentContext != null) throw new IllegalStateException("launcher-already-started");
            agentContext = context;
            readiness = callback;
            lifecycleGeneration = generation;
        }
        AgentDiagnostics.info(
                AGENT_ID, "agent.start", "requested", "lifecycle_generation", generation);

        try {
            config = LauncherAppsConfigParser.parse(context.config());
        } catch (LauncherAppsConfigException failure) {
            reportFailure(failure.reason(), failure);
            return cancellationHandle();
        }
        mainHandler = new Handler(Looper.getMainLooper());
        bootstrapHandshake.schedule();
        if (!mainHandler.post(new Bootstrap())) {
            bootstrapHandshake.dispatchFailed();
            if (capabilities != null) capabilities.close();
            reportFailure("launcher-main-dispatch-failed", null);
        } else {
            AgentDiagnostics.debug(AGENT_ID, "bootstrap.dispatch", "accepted");
        }
        return cancellationHandle();
    }

    @Override
    public void onConfigChanged(AgentConfig replacement) {
        final LauncherAppsConfig parsed;
        try {
            parsed = LauncherAppsConfigParser.parse(replacement);
        } catch (LauncherAppsConfigException failure) {
            AgentDiagnostics.debug(
                    AGENT_ID, "agent.config", "rejected", "reason", failure.reason());
            postFailure(failure.reason(), failure);
            return;
        }
        final LauncherAppsReconciler current;
        synchronized (lock) {
            if (stopped || failureReported) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "agent.config",
                        "ignored-inactive",
                        "stopped",
                        stopped,
                        "failure_reported",
                        failureReported);
                return;
            }
            config = parsed;
            current = reconciler;
        }
        if (current != null) {
            long generation = current.requestImmediateReconcile();
            AgentDiagnostics.info(
                    AGENT_ID, "agent.config", "reconcile-requested", "generation", generation);
        } else {
            AgentDiagnostics.debug(AGENT_ID, "agent.config", "stored-before-readiness");
        }
    }

    @Override
    public void stop() {
        final LauncherAppsBootstrapHandshake.StopTicket stopTicket;
        synchronized (lock) {
            AgentDiagnostics.debug(AGENT_ID, "agent.stop", "requested");
            stopped = true;
        }
        stopTicket = bootstrapHandshake.requestStop();
        final boolean mayWait = stopWaitPolicy.mayWait();
        final LauncherAppsBootstrapHandshake.StopState<LauncherAppsRuntime> bootstrapState;
        try {
            bootstrapState = bootstrapHandshake.awaitStop(stopTicket, mayWait);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("launcher-bootstrap-stop-interrupted", interrupted);
        }
        if (bootstrapState.inFlight) {
            throw new IllegalStateException("launcher-bootstrap-cleanup-pending");
        }
        final LauncherAppsReconciler queue;
        final LauncherAppsRuntime activeRuntime;
        final AgentContext activeContext;
        synchronized (lock) {
            queue = reconciler;
            activeRuntime = bootstrapState.authority == null ? runtime : bootstrapState.authority;
            activeContext = agentContext;
        }
        if (queue != null) {
            queue.close();
            synchronized (lock) {
                if (reconciler == queue) reconciler = null;
            }
        }
        if (bootstrapState.cleanupFailedWhileWaiting) {
            clearNonRetryReferences();
            throw cleanupPending(bootstrapState.cleanupFailure);
        }
        if (activeRuntime == null) {
            if (capabilities != null) {
                try {
                    capabilities.close();
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                    throw cleanupPending(failure);
                }
            }
            clearRetainedReferences();
            AgentDiagnostics.info(AGENT_ID, "agent.stop", "stopped-before-runtime");
            return;
        }
        if (activeContext == null) {
            throw new IllegalStateException("launcher-stop-context-unavailable");
        }
        try {
            mainCleanupExecutor.run(
                    activeContext,
                    new Runnable() {
                        @Override
                        public void run() {
                            activeRuntime.stop();
                        }
                    });
        } catch (Throwable failure) {
            bootstrapHandshake.cleanupFailed(activeRuntime, failure);
            AgentContractFailures.rethrowIfFatal(failure);
            synchronized (lock) {
                androidContext = null;
                mainHandler = null;
                config = null;
                capabilities = null;
                contractId = null;
                readiness = null;
            }
            throw cleanupPending(failure);
        }
        bootstrapHandshake.cleanupSucceeded(activeRuntime);
        synchronized (lock) {
            if (runtime == activeRuntime) runtime = null;
            clearRetainedReferencesLocked();
        }
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "stopped");
    }

    private void clearNonRetryReferences() {
        synchronized (lock) {
            androidContext = null;
            mainHandler = null;
            config = null;
            capabilities = null;
            contractId = null;
            readiness = null;
        }
    }

    private static RuntimeException cleanupPending(Throwable failure) {
        if (failure instanceof RuntimeException) return (RuntimeException) failure;
        return new IllegalStateException("launcher-cleanup-pending", failure);
    }

    private void clearRetainedReferences() {
        synchronized (lock) {
            clearRetainedReferencesLocked();
        }
    }

    private void clearRetainedReferencesLocked() {
        agentContext = null;
        androidContext = null;
        mainHandler = null;
        config = null;
        capabilities = null;
        contractId = null;
        readiness = null;
    }

    private AgentStartHandle cancellationHandle() {
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                LauncherAppsAgent.this.stop();
            }
        };
    }

    @Override
    public void quiesceCache() {
        LauncherAppsRuntime current;
        synchronized (lock) {
            current = runtime;
        }
        if (current != null) current.quiesceIconCache();
    }

    private void requestReconcile() {
        LauncherAppsReconciler current;
        synchronized (lock) {
            if (stopped || failureReported) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "reconcile.request",
                        "ignored-inactive",
                        "stopped",
                        stopped,
                        "failure_reported",
                        failureReported);
                return;
            }
            current = reconciler;
        }
        if (current != null) {
            long generation = current.requestPackageReconcile();
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "reconcile.request",
                    "package-change-queued",
                    "generation",
                    generation);
        } else {
            AgentDiagnostics.debug(AGENT_ID, "reconcile.request", "ignored-before-readiness");
        }
    }

    private void postFailure(final String reason, final Throwable failure) {
        Handler handler;
        LauncherAppsRuntime activeRuntime;
        synchronized (lock) {
            if (stopped || failureReported) {
                AgentDiagnostics.debug(
                        AGENT_ID, "agent.failure", "ignored-inactive", "reason", reason);
                return;
            }
            failureReported = true;
            handler = mainHandler;
            activeRuntime = runtime;
            AgentDiagnostics.info(
                    AGENT_ID,
                    "agent.failure",
                    "claimed",
                    "reason",
                    reason == null
                            ? "unknown"
                            : reason.substring(0, Math.min(reason.length(), 160)),
                    "error_type",
                    failure == null ? "none" : AgentDiagnostics.failureClass(failure));
            if (activeRuntime != null) activeRuntime.fenceMutations(reason);
        }
        if (handler == null
                || !handler.post(
                        new Runnable() {
                            @Override
                            public void run() {
                                reportClaimedFailure(reason, failure);
                            }
                        })) {
            reportClaimedFailure(reason, failure);
        }
    }

    private void reportReady(JSONObject details) {
        final AgentReadinessCallback callback;
        synchronized (lock) {
            if (stopped || failureReported || ready) return;
            ready = true;
            callback = readiness;
        }
        AgentDiagnostics.info(
                AGENT_ID, "agent.readiness", "ready", "lifecycle_generation", lifecycleGeneration);
        callback.ready(details);
    }

    private void reportFailure(String reason, Throwable failure) {
        final LauncherAppsRuntime activeRuntime;
        synchronized (lock) {
            if (stopped || failureReported) return;
            failureReported = true;
            activeRuntime = runtime;
            AgentDiagnostics.info(
                    AGENT_ID,
                    "agent.failure",
                    "claimed",
                    "reason",
                    reason == null
                            ? "unknown"
                            : reason.substring(0, Math.min(reason.length(), 160)),
                    "error_type",
                    failure == null ? "none" : AgentDiagnostics.failureClass(failure));
            if (activeRuntime != null) activeRuntime.fenceMutations(reason);
        }
        reportClaimedFailure(reason, failure);
    }

    private void reportClaimedFailure(String reason, Throwable failure) {
        final AgentReadinessCallback callback;
        final AgentContext faultOwner;
        final boolean postReady;
        synchronized (lock) {
            postReady = ready;
            if (postReady) {
                callback = null;
                faultOwner = agentContext;
            } else {
                callback = readiness;
                faultOwner = null;
            }
        }
        JSONObject details = new JSONObject();
        Throwable detailsFailure = null;
        try {
            if (capabilities != null) {
                details.put("capabilityFamily", capabilities.family());
                details.put("contractId", contractId);
            }
            if (failure != null) {
                details.put("exception", failure.getClass().getName());
                details.put("message", AgentDiagnostics.failureMessage(failure));
                details.put("stack", AgentDiagnostics.failureStack(failure));
            }
        } catch (Throwable ignored) {
            detailsFailure = ignored;
            details = new JSONObject();
        }
        Throwable cleanupFailure = null;
        try {
            cleanupFailure = quiesceTerminalRuntime();
        } catch (ThreadDeath fatalCleanup) {
            rethrowDetailsFatalAfterCleanup(detailsFailure, fatalCleanup);
            throw fatalCleanup;
        } catch (VirtualMachineError fatalCleanup) {
            rethrowDetailsFatalAfterCleanup(detailsFailure, fatalCleanup);
            throw fatalCleanup;
        }
        rethrowDetailsFatalAfterCleanup(detailsFailure, cleanupFailure);
        if (cleanupFailure != null) {
            try {
                details.put("cleanupException", cleanupFailure.getClass().getName());
                details.put("cleanupMessage", AgentDiagnostics.failureMessage(cleanupFailure));
            } catch (Throwable ignored) {
                AgentContractFailures.rethrowIfFatal(ignored);
                // The terminal failure still has to be published with bounded details.
            }
        }
        reportOperationalFailure("agent.failure", reason == null ? "terminal" : reason, failure);
        if (postReady) {
            if (faultOwner != null) {
                faultOwner.reportTerminalFault(
                        "launcher-runtime",
                        reason == null || reason.isEmpty() ? "launcher-agent-failed" : reason,
                        details);
            }
            if (cleanupFailure == null) clearRetainedReferences();
            else clearNonRetryReferences();
            return;
        }
        callback.failed(
                reason == null || reason.isEmpty() ? "launcher-agent-failed" : reason, details);
        if (cleanupFailure == null) clearRetainedReferences();
        else clearNonRetryReferences();
    }

    static void rethrowDetailsFatalAfterCleanup(
            Throwable detailsFailure, Throwable cleanupFailure) {
        if (detailsFailure instanceof ThreadDeath
                || detailsFailure instanceof VirtualMachineError) {
            if (cleanupFailure != null && cleanupFailure != detailsFailure) {
                detailsFailure.addSuppressed(cleanupFailure);
            }
            AgentContractFailures.rethrowIfFatal(detailsFailure);
        }
    }

    /**
     * Atomically fences new work before synchronously revoking all callback and mutation authority.
     * A failed cleanup remains owned by {@link #runtime} for the normal stop retry path.
     */
    private Throwable quiesceTerminalRuntime() {
        final LauncherAppsReconciler queue;
        final LauncherAppsRuntime activeRuntime;
        final AgentContext owner;
        synchronized (lock) {
            queue = reconciler;
            reconciler = null;
            activeRuntime = runtime;
            owner = agentContext;
        }
        if (queue != null) queue.close();
        if (activeRuntime == null || owner == null) return null;
        try {
            owner.scheduler()
                    .runOnMainThreadAndWait(
                            new Runnable() {
                                @Override
                                public void run() {
                                    activeRuntime.stop();
                                }
                            });
            bootstrapHandshake.cleanupSucceeded(activeRuntime);
            synchronized (lock) {
                if (runtime == activeRuntime) runtime = null;
            }
            return null;
        } catch (Throwable cleanupFailure) {
            bootstrapHandshake.cleanupFailed(activeRuntime, cleanupFailure);
            AgentContractFailures.rethrowIfFatal(cleanupFailure);
            return cleanupFailure;
        }
    }

    private static final class ContextUnavailable extends IllegalStateException {
        ContextUnavailable() {
            super("android-context-unavailable");
        }
    }

    private final class Bootstrap implements Runnable {
        @Override
        public void run() {
            new LauncherAppsBootstrapTransaction<>(
                            bootstrapHandshake,
                            new LauncherAppsBootstrapTransaction.Factory<LauncherAppsRuntime>() {
                                @Override
                                public LauncherAppsRuntime create() {
                                    AgentDiagnostics.debug(AGENT_ID, "bootstrap", "started");
                                    AgentDiagnostics.debug(AGENT_ID, "runtime.create", "started");
                                    // Injection may precede Application attachment. Resolve it only
                                    // after the main-thread bootstrap owns its lifecycle handshake.
                                    androidContext = agentContext.androidContext();
                                    if (androidContext == null) throw new ContextUnavailable();
                                    // Resource admission needs the attached Application. Keep the
                                    // complete contract check inside the owned bootstrap boundary.
                                    try {
                                        AgentContractBinding binding =
                                                new LauncherAppsContractSelector()
                                                        .select(agentContext);
                                        contractId = binding.id();
                                        capabilities = new LauncherAppsCapabilities(binding);
                                    } catch (Throwable failure) {
                                        AgentContractFailures.rethrowIfFatal(failure);
                                        throw new ContractSelectionFailed(failure);
                                    }
                                    AgentDiagnostics.info(
                                            AGENT_ID,
                                            "capability.detect",
                                            "supported",
                                            "contract",
                                            contractId,
                                            "family",
                                            capabilities.family());
                                    LauncherAppsRuntime.ReconcileRequester requester =
                                            new LauncherAppsRuntime.ReconcileRequester() {
                                                @Override
                                                public void request() {
                                                    requestReconcile();
                                                }

                                                @Override
                                                public void fail(String reason) {
                                                    postFailure(reason, null);
                                                }
                                            };
                                    return new LauncherAppsRuntime(
                                            agentContext, androidContext, capabilities, requester);
                                }
                            },
                            new LauncherAppsBootstrapTransaction.Starter<LauncherAppsRuntime>() {
                                @Override
                                public void start(LauncherAppsRuntime created) {
                                    created.start(new LauncherAppsPackageLifecycleGeneration(0));
                                    AgentDiagnostics.debug(AGENT_ID, "runtime.create", "complete");
                                    Set<String> builtInPackages =
                                            created.prepareCatalogExclusions();
                                    AgentDiagnostics.debug(
                                            AGENT_ID,
                                            "catalog.exclusions",
                                            "exclusions-ready",
                                            "built_in_packages",
                                            builtInPackages.size());
                                    AgentDiagnostics.info(
                                            AGENT_ID,
                                            "runtime.start",
                                            "started",
                                            "built_in_packages",
                                            builtInPackages.size());
                                    startReconciler(builtInPackages, created);
                                }
                            },
                            new LauncherAppsBootstrapTransaction.Cleanup<LauncherAppsRuntime>() {
                                @Override
                                public void cleanup(LauncherAppsRuntime created) {
                                    created.stop();
                                }

                                @Override
                                public void cleanupWithoutRuntime() {
                                    LauncherAppsCapabilities active = capabilities;
                                    if (active != null) active.close();
                                }
                            },
                            new LauncherAppsBootstrapTransaction.Listener<LauncherAppsRuntime>() {
                                @Override
                                public void published(LauncherAppsRuntime created) {
                                    synchronized (lock) {
                                        runtime = created;
                                    }
                                }

                                @Override
                                public void detached(LauncherAppsRuntime created) {
                                    synchronized (lock) {
                                        if (runtime == created) runtime = null;
                                    }
                                }

                                @Override
                                public void cleanupFailed(
                                        LauncherAppsRuntime created, Throwable failure) {
                                    reportOperationalFailure(
                                            "bootstrap.cleanup", "cleanup-pending", failure);
                                    synchronized (lock) {
                                        if (created != null) runtime = created;
                                    }
                                    if (stopped) clearNonRetryReferences();
                                }

                                @Override
                                public void startupFailed(Throwable failure) {
                                    reportFailure(
                                            failure instanceof ContextUnavailable
                                                    ? "android-context-unavailable"
                                                    : failure instanceof ContractSelectionFailed
                                                            ? "launcher-contract-selection-failed"
                                                            : "launcher-runtime-start-failed",
                                            failure);
                                    if (failureReported) clearNonRetryReferences();
                                }
                            })
                    .run();
        }
    }

    private void startReconciler(
            final Set<String> builtInPackages, final LauncherAppsRuntime active) {
        final LauncherAppsReconciler created =
                new LauncherAppsReconciler(
                        new LauncherAppsReconciler.Scanner() {
                            @Override
                            public LauncherAppsInstalledAppCatalog scan(long generation) {
                                final LauncherAppsIconRenderPlan[][] plans =
                                        new LauncherAppsIconRenderPlan[1][];
                                agentContext
                                        .scheduler()
                                        .runOnMainThreadAndWait(
                                                new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        plans[0] = active.captureIconPlans();
                                                    }
                                                });
                                LauncherAppsInstalledAppCatalog catalog =
                                        new LauncherAppsAndroidInstalledAppScanner(
                                                        androidContext.getPackageManager(),
                                                        androidContext.getPackageName())
                                                .scan(
                                                        generation,
                                                        builtInPackages,
                                                        Locale.getDefault());
                                final long wanted = generation;
                                active.prepareCatalogIcons(
                                        catalog,
                                        plans[0],
                                        new LauncherAppsIconCache.Publication() {
                                            @Override
                                            public boolean current() {
                                                LauncherAppsReconciler queue = reconciler;
                                                return !stopped
                                                        && queue != null
                                                        && queue.isCurrent(wanted);
                                            }
                                        });
                                return catalog;
                            }
                        },
                        new LauncherAppsReconciler.MainDispatcher() {
                            @Override
                            public boolean post(Runnable runnable) {
                                Handler handler = mainHandler;
                                return handler != null && handler.post(runnable);
                            }
                        },
                        new LauncherAppsReconciler.Applier() {
                            @Override
                            public void apply(
                                    long generation,
                                    LauncherAppsInstalledAppCatalog catalog,
                                    boolean initial) {
                                final LauncherAppsRuntime activeRuntime;
                                final LauncherAppsConfig activeConfig;
                                synchronized (lock) {
                                    if (stopped || failureReported) return;
                                    activeRuntime = runtime;
                                    activeConfig = config;
                                }
                                if (activeRuntime == null) {
                                    throw new IllegalStateException("launcher-runtime-unavailable");
                                }
                                LauncherAppsReconcileResult result =
                                        activeRuntime.reconcile(activeConfig, catalog, generation);
                                JSONObject details = result.details();
                                AgentDiagnostics.info(
                                        AGENT_ID,
                                        "reconcile.apply",
                                        "applied",
                                        "generation",
                                        generation,
                                        "catalog_size",
                                        catalog.ordered().size(),
                                        "initial",
                                        initial);
                                try {
                                    details.put("reconcileGeneration", generation);
                                    details.put("lifecycleGeneration", lifecycleGeneration);
                                    details.put("catalogSize", catalog.ordered().size());
                                } catch (Throwable failure) {
                                    AgentContractFailures.rethrowIfFatal(failure);
                                    throw new IllegalStateException(
                                            "readiness-details-failed", failure);
                                }
                                LauncherAppsReconciler currentQueue;
                                synchronized (lock) {
                                    currentQueue = reconciler;
                                }
                                if (currentQueue != null && result.projectionReady()) {
                                    currentQueue.claimCurrent(
                                            generation,
                                            new Runnable() {
                                                @Override
                                                public void run() {
                                                    if (readinessGate.accept(result, true)) {
                                                        reportReady(details);
                                                    }
                                                }
                                            });
                                }
                            }

                            @Override
                            public void failed(
                                    long generation, Throwable failure, boolean initial) {
                                reportFailure(
                                        initial
                                                ? "initial-sync-failed"
                                                : "launcher-reconcile-failed",
                                        failure);
                            }
                        });
        synchronized (lock) {
            if (stopped || failureReported) {
                created.close();
                return;
            }
            reconciler = created;
        }
        created.requestInitial();
        AgentDiagnostics.debug(AGENT_ID, "reconcile.request", "initial-queued");
    }

    private static void reportOperationalFailure(String event, String outcome, Throwable failure) {
        Throwable reported =
                failure == null ? new IllegalStateException(String.valueOf(outcome)) : failure;
        AgentDiagnostics.error(
                AGENT_ID,
                event,
                outcome,
                "error_type",
                AgentDiagnostics.failureClass(reported),
                "error_message",
                AgentDiagnostics.failureMessage(reported),
                "stack",
                AgentDiagnostics.failureStack(reported));
    }

    private static final class ContractSelectionFailed extends RuntimeException {
        ContractSelectionFailed(Throwable cause) {
            super("launcher-contract-selection-failed", cause);
        }
    }
}
