package ru.voboost.agents;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;

import android.content.Intent;
import android.os.Bundle;
import android.os.Process;

/** Fixed native-to-Java entry point for one injected process runtime. */
public final class AgentEntry {
    interface ProcessNameResolver {
        String resolve();
    }

    interface HandoffObserver {
        void terminal(boolean cleanupComplete);
    }

    interface StatusSink {
        void publish(AgentStatusDocument document);
    }

    interface StatusQueueObserver {
        void enqueued(AgentStatusDocument document);
    }

    private static final String TAG = "voboost-agent";
    private static final int MAX_STATUS_QUEUE = 64;
    private static volatile long runtimeGeneration;
    private static final AgentMainThreadSnapshot PRE_INIT_SNAPSHOT =
            new AgentMainThreadSnapshot().preInit(2000);
    private static final AgentMainThreadSnapshot MAIN_THREAD_SNAPSHOT =
            new AgentMainThreadSnapshot();

    /** Optional native diagnostic trigger, called only after init returned successfully. */
    public static void scheduleMainThreadSnapshot(String process) {
        try {
            MAIN_THREAD_SNAPSHOT.schedule(process);
        } catch (Throwable ignored) {
        }
    }

    private static boolean initialized;
    private static volatile AgentRuntimeController controller;
    private static PipeStatusPublisher controllerPublisher;
    private static AgentRuntimeController retiringController;
    private static PipeStatusPublisher retiringPublisher;
    private static String pendingDesiredJson;
    private static boolean pendingInitRequested;
    private static volatile String generationId;
    private static volatile String catalogSha256;
    private static final java.util.List<ExecutorSlot> executors = new java.util.ArrayList<>();
    private static final AgentFaultBudget executorBudget = new AgentFaultBudget();

    private static final class ExecutorSlot {
        final String id;
        final AgentExecutor executor;

        ExecutorSlot(String id, AgentExecutor executor) {
            this.id = id;
            this.executor = executor;
        }
    }

    private static ProcessNameResolver processNameResolver =
            new ProcessNameResolver() {
                @Override
                public String resolve() {
                    return platformProcessName();
                }
            };
    private static HandoffObserver handoffObserver;
    private static StatusSink statusSink =
            new StatusSink() {
                @Override
                public void publish(AgentStatusDocument document) {
                    AgentStatusTransport.publish(document);
                }
            };
    private static StatusQueueObserver statusQueueObserver;
    private static final StandaloneStatusPublisher standaloneStatusPublisher =
            new StandaloneStatusPublisher();

    private AgentEntry() {}

    /** Register one verified process-matching module before the first initialization. */
    public static synchronized void registerModule(
            String id, String entryClass, String[] processes, ClassLoader moduleLoader) {
        if (initialized) {
            throw new IllegalStateException("module registration after init");
        }
        AgentRegistry.registerModule(id, entryClass, processes, moduleLoader);
    }

    /**
     * Register one verified process-matching executor module (catalog kind
     * "executor") before the first initialization. Executors are started by
     * this entry BEFORE the first desired-snapshot reconcile, outside the
     * reconcile cycle, and stopped at runtime replacement/shutdown.
     */
    public static synchronized void registerExecutor(
            String id, String entryClass, String[] processes, ClassLoader moduleLoader) {
        if (initialized) {
            throw new IllegalStateException("executor registration after init");
        }
        AgentRegistry.registerExecutor(id, entryClass, processes, moduleLoader);
    }

    /** Register one verified immutable ancillary artifact before initialization.
     * The native bootstrap passes the sealed-fd content directly: SELinux
     * forbids Java from reopening the /proc/self/fd path. */
    public static synchronized void registerArtifact(String id, byte[] content) {
        if (initialized) {
            throw new IllegalStateException("artifact registration after init");
        }
        AgentArtifacts.register(id, content);
    }

    /** Bind this resident runtime to the immutable generation loaded by native bootstrap. */
    public static synchronized void registerGeneration(String generation, String catalogSha) {
        if (initialized) {
            throw new IllegalStateException("generation registration after init");
        }
        if (generation == null
                || generation.isEmpty()
                || catalogSha == null
                || catalogSha.isEmpty()) {
            throw new IllegalArgumentException("empty generation identity");
        }
        generationId = generation;
        catalogSha256 = catalogSha;
    }

    /** Read-only code identity; does not acquire the runtime monitor from a UI callback. */
    public static String codeGenerationId() {
        return generationId;
    }

    /** Non-blocking accepted desired identity; unavailable before controller creation. */
    public static long codeDocumentGeneration() {
        AgentRuntimeController current = controller;
        return current == null ? -1 : current.documentGenerationSnapshot();
    }

    /** Read-only catalog identity for authenticated target-observation binding. */
    public static String codeCatalogSha256() {
        return catalogSha256;
    }

    static synchronized void prepareRestartIntent(Intent intent) {
        for (ExecutorSlot slot : executors) {
            String key = AgentExecutor.restartStateKey(slot.id);
            intent.removeExtra(key);
            try {
                Bundle state = slot.executor.captureRestartState(intent.getComponent());
                if (state != null) intent.putExtra(key, state);
                AgentDiagnostics.debug(
                        slot.id,
                        "executor.restart-state",
                        state == null ? "omitted" : "captured",
                        "component",
                        intent.getComponent().flattenToShortString());
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                AgentDiagnostics.error(
                        slot.id,
                        "executor.restart-state",
                        "discarded",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        }
    }

    static synchronized String generationId() {
        return generationId;
    }

    static synchronized String catalogSha256() {
        return catalogSha256;
    }

    /** Closed read-only UI query, available independently of enabled feature agents. */
    public static String observeLauncherPage(String commandJson) {
        try {
            final AgentLauncherPageRequest request = AgentLauncherPageRequest.parse(commandJson);
            final AgentRuntimeController owner = controller;
            return AgentLauncherPageObservation.capture(
                    request,
                    new AgentLauncherPageObservation.Binding() {
                        public boolean current() {
                            return owner != null
                                    && controller == owner
                                    && owner.matchesPageObservation(request);
                        }
                    });
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return null;
        }
    }

    /** Native maintenance upcall. Never hold the entry monitor while a file-cache writer drains. */
    public static boolean quiesceLauncherIconCache(String commandJson) {
        try {
            AgentCacheQuiesceRequest request = AgentCacheQuiesceRequest.parse(commandJson);
            AgentRuntimeController current;
            String generation, catalog;
            synchronized (AgentEntry.class) {
                current = controller;
                generation = generationId;
                catalog = catalogSha256;
            }
            if (current == null || !request.matchesCode(generation, catalog)) return false;
            if (!current.quiesceLauncherIconCache(request)) return false;
            synchronized (AgentEntry.class) {
                return controller == current
                        && request.matchesCode(generationId, catalogSha256)
                        && current.matchesCacheCommand(request);
            }
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.debug(
                    "runtime",
                    "cache.quiesce",
                    "rejected",
                    "error_type",
                    failure.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Apply one live desired-state document pushed by the daemon (the
     * confirmed Settings mutation carried by the downlink {@code D}/{@code A}
     * frames). Unlike {@link #init(String)} this reconciles the CURRENT
     * runtime incrementally: agents whose enabled state or config changed are
     * stopped, updated in place, or started; the confirmed settings profile
     * is republished to the settings panel. Never throws.
     *
     * @return true when a valid document was accepted (including an unchanged
     *         replay); false when the runtime is absent/closed or the
     *         document is invalid for the registered generation
     */
    public static synchronized boolean applyDesiredSnapshot(String desiredJson) {
        return applyDesiredSnapshot(desiredJson, false);
    }

    /** Confirms a correlated persisted mutation even when a newer downlink superseded its ACK. */
    public static synchronized boolean confirmMutationSnapshot(String desiredJson) {
        return applyDesiredSnapshot(desiredJson, true);
    }

    private static boolean applyDesiredSnapshot(String desiredJson, boolean acknowledgement) {
        AgentRuntimeController current = controller;
        if (desiredJson == null || desiredJson.isEmpty() || current == null) {
            AgentLog.debug(
                    TAG,
                    "AgentEntry.applyDesiredSnapshot: ignored (controller="
                            + (current == null ? "absent" : "present")
                            + ", bytes="
                            + (desiredJson == null ? 0 : desiredJson.length())
                            + ")");
            return false;
        }
        try {
            AgentPlanUpdate update =
                    AgentPlan.parse(
                            desiredJson.getBytes("UTF-8"),
                            AgentRegistry.ids(),
                            generationId(),
                            catalogSha256());
            return acknowledgement ? current.confirmMutation(update) : current.reconcile(update);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentLog.error(TAG, "live desired snapshot apply failed: " + failure);
            return false;
        }
    }

    /** Initialize or replace the resident desired-state runtime. */
    public static synchronized void init(String desiredJson) {
        initialized = true;
        pendingDesiredJson = desiredJson;
        pendingInitRequested = true;
        AgentDiagnostics.debug(
                "runtime",
                "entry.init",
                "requested",
                "runtimeGeneration",
                runtimeGeneration,
                "hasDesiredSnapshot",
                desiredJson != null && !desiredJson.isEmpty());
        if (retiringController != null) {
            AgentDiagnostics.debug(
                    "runtime",
                    "entry.init",
                    "coalesced-cleanup-pending",
                    "runtimeGeneration",
                    runtimeGeneration);
            return;
        }
        if (controller != null) {
            beginReplacementCleanup();
            return;
        }
        startPendingInit();
    }

    private static void startPendingInit() {
        String desiredJson = pendingDesiredJson;
        if (!pendingInitRequested) {
            return;
        }
        final String process;
        try {
            process = resolveProcessName();
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            publishStandaloneFailure(
                    "unknown", runtimeGeneration, "process-name-resolution-failed");
            AgentLog.error(TAG, "could not resolve process name: " + failure);
            return;
        }
        if (process == null || process.isEmpty()) {
            publishStandaloneFailure("unknown", runtimeGeneration, "process-name-unavailable");
            AgentLog.error(TAG, "could not resolve process name");
            return;
        }
        pendingInitRequested = false;
        pendingDesiredJson = null;
        final long generation = ++runtimeGeneration;
        if (desiredJson == null || desiredJson.isEmpty()) {
            publishStandaloneFailure(process, generation, "desired-document-missing");
            return;
        }
        if (generationId == null || catalogSha256 == null) {
            publishStandaloneFailure(process, generation, "generation-identity-missing");
            return;
        }
        AgentDiagnostics.debug(
                "runtime",
                "entry.init",
                "process-resolved",
                "process",
                process,
                "runtimeGeneration",
                generation);
        final PipeStatusPublisher publisher = new PipeStatusPublisher(generation);
        AgentRuntimeController created =
                new AgentRuntimeController(
                        process,
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                return AgentRegistry.create(id, process);
                            }
                        },
                        publisher,
                        generationId,
                        catalogSha256);
        controller = created;
        controllerPublisher = publisher;
        try {
            AgentPlanUpdate update =
                    AgentPlan.parse(
                            desiredJson.getBytes("UTF-8"),
                            AgentRegistry.ids(),
                            generationId,
                            catalogSha256);
            if (update instanceof AgentPlanUpdate.ValidDesiredAgents) {
                if (AgentMainThreadSnapshot.observes(process)) {
                    PRE_INIT_SNAPSHOT.activate(generation);
                    PRE_INIT_SNAPSHOT.schedule(process);
                }
                startExecutors(process);
            }
            boolean accepted = created.reconcile(update);
            PRE_INIT_SNAPSHOT.finished();
            if (accepted) MAIN_THREAD_SNAPSHOT.activate(generation);
            publisher.open();
            AgentDiagnostics.debug(
                    "runtime",
                    "entry.init",
                    "snapshot-applied",
                    "process",
                    process,
                    "runtimeGeneration",
                    generation);
        } catch (Throwable failure) {
            PRE_INIT_SNAPSHOT.finished();
            AgentContractFailures.rethrowIfFatal(failure);
            created.reconcile(AgentPlanUpdate.invalid(null, "desired-snapshot-apply-failed"));
            publisher.open();
            beginReplacementCleanup();
            AgentLog.error(TAG, "desired snapshot apply failed: " + failure);
            AgentDiagnostics.error(
                    "runtime",
                    "entry.init",
                    "failed",
                    "process",
                    process,
                    "runtimeGeneration",
                    generation,
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    /**
     * Starts every registered process executor once for the active runtime,
     * BEFORE the desired snapshot is applied: executors are not agent-plan
     * gated and their host seams must be live before customer agents reconcile.
     * Runtime replacement stops the owned instances before a replacement starts.
     * A failed start strikes the shared {@link AgentFaultBudget}; a tripped
     * executor is never retried within this process lifetime.
     */
    private static void startExecutors(String process) {
        for (String id : AgentRegistry.executorIdsFor(process)) {
            if (executorBudget.tripped(id)) {
                AgentDiagnostics.error(id, "executor.start", "fault-budget-exhausted");
                continue;
            }
            AgentExecutor executor = AgentRegistry.createExecutor(id, process);
            if (executor == null) {
                AgentDiagnostics.error(id, "executor.start", "registry-miss");
                continue;
            }
            try {
                executor.start(AgentContext.create(id, new org.json.JSONObject()));
                executors.add(new ExecutorSlot(id, executor));
                executorBudget.clear(id);
                AgentDiagnostics.info(id, "executor.start", "active", "process", process);
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                boolean retryAllowed = executorBudget.strike(id);
                AgentDiagnostics.error(
                        id,
                        "executor.start",
                        "failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure),
                        "retryAllowed",
                        retryAllowed);
            }
        }
    }

    /** Stops every live executor; called at runtime replacement/shutdown. */
    private static void stopExecutors() {
        for (ExecutorSlot slot : executors) {
            try {
                slot.executor.stop();
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                AgentDiagnostics.error(
                        slot.id,
                        "executor.stop",
                        "failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        }
        executors.clear();
    }

    private static void beginReplacementCleanup() {
        MAIN_THREAD_SNAPSHOT.cancel();
        PRE_INIT_SNAPSHOT.cancel();
        final AgentRuntimeController previousController = controller;
        final PipeStatusPublisher previousPublisher = controllerPublisher;
        controller = null;
        controllerPublisher = null;
        stopExecutors();
        retiringController = previousController;
        retiringPublisher = previousPublisher;
        closeRetiring(previousController, previousPublisher);
    }

    private static void closeRetiring(
            final AgentRuntimeController previousController,
            final PipeStatusPublisher previousPublisher) {
        boolean clean =
                previousController.close(
                        new AgentRuntimeController.CloseListener() {
                            @Override
                            public void cleanupComplete() {
                                afterRetiringStatusDrained(
                                        previousController, previousPublisher, true);
                            }

                            @Override
                            public void cleanupFailed() {
                                afterRetiringStatusDrained(
                                        previousController, previousPublisher, false);
                            }
                        });
        if (clean) {
            afterRetiringStatusDrained(previousController, previousPublisher, true);
        }
    }

    private static void afterRetiringStatusDrained(
            final AgentRuntimeController previousController,
            PipeStatusPublisher previousPublisher,
            final boolean cleanupComplete) {
        Runnable continuation =
                new Runnable() {
                    @Override
                    public void run() {
                        finishRetiring(previousController, cleanupComplete);
                    }
                };
        if (previousPublisher == null) {
            continuation.run();
        } else {
            previousPublisher.afterDrained(continuation);
        }
    }

    private static synchronized void finishRetiring(
            AgentRuntimeController previousController, boolean cleanupComplete) {
        if (retiringController != previousController) {
            return;
        }
        if (handoffObserver != null) {
            handoffObserver.terminal(cleanupComplete);
        }
        if (!cleanupComplete) {
            AgentDiagnostics.error(
                    "runtime",
                    "entry.handoff",
                    "blocked-cleanup-failed",
                    "runtimeGeneration",
                    runtimeGeneration);
            return;
        }
        retiringController = null;
        retiringPublisher = null;
        AgentDiagnostics.debug(
                "runtime",
                "entry.handoff",
                "cleanup-acknowledged",
                "runtimeGeneration",
                runtimeGeneration);
        startPendingInit();
    }

    static synchronized void stopRuntime() {
        MAIN_THREAD_SNAPSHOT.cancel();
        PRE_INIT_SNAPSHOT.cancel();
        long generation = runtimeGeneration;
        AgentDiagnostics.debug(
                "runtime",
                "entry.stop",
                "requested",
                "runtimeGeneration",
                generation,
                "controller",
                controller != null);
        pendingDesiredJson = null;
        pendingInitRequested = false;
        stopExecutors();
        AgentRuntimeController previousController = controller;
        controller = null;
        PipeStatusPublisher previousPublisher = controllerPublisher;
        controllerPublisher = null;
        if (previousController != null && retiringController == null) {
            retiringController = previousController;
            retiringPublisher = previousPublisher;
            closeRetiring(previousController, previousPublisher);
        }
        AgentContextRegistry.clear();
        AgentDiagnostics.debug(
                "runtime",
                "entry.stop",
                retiringController == null ? "complete" : "cleanup-authority-retained",
                "runtimeGeneration",
                generation);
    }

    private static void publishStandaloneFailure(String process, long generation, String reason) {
        AgentStatusDocument.Entry failure =
                new AgentStatusDocument.Entry(
                        "runtime", 0, "failed", reason, new org.json.JSONObject());
        AgentStatusDocument document =
                new AgentStatusDocument(
                        process,
                        generationId == null ? "unknown" : generationId,
                        catalogSha256 == null ? "unknown" : catalogSha256,
                        0,
                        Collections.singletonList(failure));
        publishAsync(document, generation, null);
        AgentLog.error(TAG, reason);
    }

    private static void publishAsync(
            final AgentStatusDocument document, final long generation, final Runnable completion) {
        standaloneStatusPublisher.publish(document, generation, completion);
    }

    private static String resolveProcessName() {
        return processNameResolver.resolve();
    }

    private static String platformProcessName() {
        try {
            String process = Process.myProcessName();
            if (process != null && !process.isEmpty()) {
                return process;
            }
        } catch (Throwable unavailable) {
            AgentContractFailures.rethrowIfFatal(unavailable);
            AgentDiagnostics.debug(
                    TAG,
                    "process.lookup",
                    "platform-unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(unavailable));
        }
        // Fallback: Application.getProcessName() (public API since API 28).
        try {
            android.app.Application app =
                    (android.app.Application)
                            Class.forName("android.app.ActivityThread")
                                    .getMethod("currentApplication")
                                    .invoke(null);
            if (app != null) {
                String process = app.getProcessName();
                if (process != null && !process.isEmpty()) {
                    return process;
                }
            }
        } catch (Throwable fallback) {
            AgentContractFailures.rethrowIfFatal(fallback);
            AgentDiagnostics.debug(
                    TAG,
                    "process.lookup",
                    "application-fallback-unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(fallback));
        }
        // Last resort: read /proc/self/cmdline.
        try {
            java.io.BufferedReader reader =
                    new java.io.BufferedReader(
                            new java.io.InputStreamReader(
                                    new java.io.FileInputStream("/proc/self/cmdline")));
            String process = reader.readLine();
            reader.close();
            if (process != null) {
                process = process.trim();
                if (!process.isEmpty()) {
                    return process;
                }
            }
        } catch (Throwable lastResort) {
            AgentContractFailures.rethrowIfFatal(lastResort);
            AgentDiagnostics.debug(
                    TAG,
                    "process.lookup",
                    "cmdline-fallback-unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(lastResort));
        }
        return null;
    }

    private static final class PipeStatusPublisher
            implements AgentRuntimeController.StatusPublisher {
        private final long generation;
        private AgentStatusDocument pending;
        private final Deque<AgentStatusDocument> queue = new ArrayDeque<>();
        private boolean open;
        private boolean workerRunning;
        private boolean fatalPublication;
        private Runnable afterDrained;

        PipeStatusPublisher(long generation) {
            this.generation = generation;
        }

        @Override
        public void publish(AgentStatusDocument document) {
            boolean startWorker;
            synchronized (this) {
                if (!open) {
                    pending = document;
                    return;
                }
                enqueue(document);
                startWorker = markWorkerRunning();
            }
            if (startWorker) {
                startWorker();
            }
        }

        void open() {
            boolean startWorker;
            synchronized (this) {
                if (open) {
                    return;
                }
                open = true;
                AgentStatusDocument document = pending;
                pending = null;
                if (document != null) {
                    enqueue(document);
                }
                startWorker = markWorkerRunning();
            }
            if (startWorker) {
                startWorker();
            }
        }

        void afterDrained(Runnable continuation) {
            boolean runNow;
            synchronized (this) {
                runNow = !fatalPublication && !workerRunning && queue.isEmpty();
                if (!runNow) {
                    afterDrained = continuation;
                }
            }
            if (runNow) {
                continuation.run();
            }
        }

        private void enqueue(AgentStatusDocument document) {
            if (queue.size() >= MAX_STATUS_QUEUE) {
                queue.removeFirst();
                AgentDiagnostics.error(
                        "runtime", "status.queue", "oldest-dropped", "generation", generation);
            }
            queue.addLast(document);
            if (statusQueueObserver != null) {
                statusQueueObserver.enqueued(document);
            }
        }

        private boolean markWorkerRunning() {
            if (fatalPublication || workerRunning || queue.isEmpty()) {
                return false;
            }
            workerRunning = true;
            return true;
        }

        private void startWorker() {
            Thread worker =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    drain();
                                }
                            },
                            "voboost-agent-status");
            worker.setDaemon(true);
            worker.start();
        }

        private void drain() {
            while (true) {
                AgentStatusDocument document;
                Runnable continuation = null;
                synchronized (this) {
                    document = queue.pollFirst();
                    if (document == null) {
                        workerRunning = false;
                        continuation = afterDrained;
                        afterDrained = null;
                    }
                }
                if (document == null) {
                    if (continuation != null) {
                        continuation.run();
                    }
                    return;
                }
                try {
                    if (generation == runtimeGeneration) {
                        statusSink.publish(document);
                    }
                } catch (Throwable failure) {
                    if (AgentContractFailures.isFatal(failure)) {
                        synchronized (this) {
                            fatalPublication = true;
                            workerRunning = false;
                            queue.clear();
                        }
                        AgentContractFailures.rethrowIfFatal(failure);
                    }
                    AgentLog.error(TAG, "status publication failed: " + failure);
                }
            }
        }
    }

    /** One process-wide bounded publisher for failures emitted before a controller exists. */
    private static final class StandaloneStatusPublisher {
        private final Deque<StandaloneStatus> queue = new ArrayDeque<>();
        private boolean workerRunning;

        void publish(AgentStatusDocument document, long generation, Runnable completion) {
            boolean startWorker;
            synchronized (this) {
                if (queue.size() >= MAX_STATUS_QUEUE) {
                    queue.removeFirst();
                }
                queue.addLast(new StandaloneStatus(document, generation, completion));
                startWorker = !workerRunning;
                if (startWorker) workerRunning = true;
            }
            if (startWorker) {
                startWorker();
            }
        }

        private void startWorker() {
            Thread worker =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    drain();
                                }
                            },
                            "voboost-agent-status-standalone");
            worker.setDaemon(true);
            worker.start();
        }

        private void drain() {
            while (true) {
                StandaloneStatus status;
                synchronized (this) {
                    status = queue.pollFirst();
                    if (status == null) {
                        workerRunning = false;
                        return;
                    }
                }
                try {
                    if (status.generation == runtimeGeneration) {
                        statusSink.publish(status.document);
                    }
                } catch (Throwable failure) {
                    if (AgentContractFailures.isFatal(failure)) {
                        synchronized (this) {
                            workerRunning = false;
                            queue.clear();
                        }
                    }
                    AgentContractFailures.rethrowIfFatal(failure);
                    AgentLog.error(TAG, "standalone status publication failed: " + failure);
                } finally {
                    if (status.completion != null) {
                        status.completion.run();
                    }
                }
            }
        }
    }

    private static final class StandaloneStatus {
        final AgentStatusDocument document;
        final long generation;
        final Runnable completion;

        StandaloneStatus(AgentStatusDocument document, long generation, Runnable completion) {
            this.document = document;
            this.generation = generation;
            this.completion = completion;
        }
    }
}
