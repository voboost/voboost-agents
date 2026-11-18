package ru.voboost.agents;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONObject;

/** Serial whole-document reconciler for all product agents requested in one process. */
public final class AgentRuntimeController {
    interface RestartHandler {
        void restart(AgentContext context, String process, long generation);
    }

    private static final RestartHandler PROCESS_RESTART =
            new RestartHandler() {
                @Override
                public void restart(AgentContext context, String process, long generation) {
                    AgentProcessRestart.request(context, process, generation);
                }
            };

    /** Creates the lifecycle context; production uses {@link AgentContext#create}. */
    interface ContextFactory {
        AgentContext create(String agentId, JSONObject configJson, AgentRuntimeFacts runtimeFacts);
    }

    private static final ContextFactory DEFAULT_CONTEXT_FACTORY =
            new ContextFactory() {
                @Override
                public AgentContext create(
                        String agentId, JSONObject configJson, AgentRuntimeFacts runtimeFacts) {
                    return AgentContext.create(agentId, configJson, runtimeFacts);
                }
            };

    public interface AgentResolver {
        Agent create(String id);
    }

    /** Receives immutable process status snapshots. */
    public interface StatusPublisher {
        void publish(AgentStatusDocument document);
    }

    /** Receives the terminal result of an asynchronous close cleanup. */
    public interface CloseListener {
        void cleanupComplete();

        void cleanupFailed();
    }

    private static final String STATE_WAITING = "waiting";
    private static final String STATE_ACTIVE = "active";
    private static final String STATE_FAILED = "failed";
    private static final String REASON_READY = "ready";
    private static final int MAX_FAULT_KEY_CHARS = 64;
    private static final int CLEANUP_RETRY_ATTEMPTS = 3;
    private static final long CLEANUP_RETRY_DELAY_MS = 250;

    private final String process;
    private final AgentResolver resolver;
    private final StatusPublisher statusPublisher;
    private final String generationId;
    private final String catalogSha256;
    private final Map<String, Slot> slots = new LinkedHashMap<>();
    private final Map<Long, CleanupSlot> cleanups = new LinkedHashMap<>();
    private final Map<String, AgentConfig> desiredConfigs = new LinkedHashMap<>();
    private final ContextFactory contextFactory;
    private final RestartHandler restartHandler;
    private boolean restartPending;
    private long failedRestartGeneration = -1;
    private AgentPlanUpdate.ValidDesiredAgents currentDesiredUpdate;
    private AgentRuntimeFacts desiredRuntimeFacts;

    private long lifecycleCounter;
    private volatile long documentGeneration = -1;
    private String acceptedHash;
    private boolean closed;
    private CloseListener closeListener;
    private boolean closeTerminalDelivered;

    public AgentRuntimeController(
            String process,
            AgentResolver resolver,
            StatusPublisher statusPublisher,
            String generationId,
            String catalogSha256) {
        this(process, resolver, statusPublisher, generationId, catalogSha256, null);
    }

    /**
     * Host tests may inject a context factory to run real agent lifecycles.
     * Fault reporter binding and generation bookkeeping remain controller-owned.
     */
    AgentRuntimeController(
            String process,
            AgentResolver resolver,
            StatusPublisher statusPublisher,
            String generationId,
            String catalogSha256,
            ContextFactory contextFactory) {
        this(process, resolver, statusPublisher, generationId, catalogSha256, contextFactory, null);
    }

    AgentRuntimeController(
            String process,
            AgentResolver resolver,
            StatusPublisher statusPublisher,
            String generationId,
            String catalogSha256,
            ContextFactory contextFactory,
            RestartHandler restartHandler) {
        if (process == null || process.isEmpty())
            throw new IllegalArgumentException("empty-process");
        this.process = process;
        this.resolver = resolver;
        this.statusPublisher = statusPublisher;
        this.generationId = generationId;
        this.catalogSha256 = catalogSha256;
        this.contextFactory = contextFactory == null ? DEFAULT_CONTEXT_FACTORY : contextFactory;
        this.restartHandler = restartHandler == null ? PROCESS_RESTART : restartHandler;
    }

    boolean quiesceLauncherIconCache(AgentCacheQuiesceRequest request) {
        List<AgentCacheQuiescence> owners = new ArrayList<>();
        java.util.Set<Agent> seen =
                java.util.Collections.newSetFromMap(
                        new java.util.IdentityHashMap<Agent, Boolean>());
        synchronized (this) {
            if (!matchesCacheCommand(request)) return false;
            List<Slot> retained = new ArrayList<>(slots.values());
            for (CleanupSlot cleanup : cleanups.values()) retained.add(cleanup.slot);
            for (Slot slot : retained) {
                if (!"launcher".equals(slot.id) || slot.agent == null || !seen.add(slot.agent))
                    continue;
                if (!(slot.agent instanceof AgentCacheQuiescence)) return false;
                owners.add((AgentCacheQuiescence) slot.agent);
            }
        }
        // The global lease fence also covers an unpublished bootstrap runtime and future replays.
        if (!AgentCacheFence.closeAndDrainLauncherIcons()) return false;
        try {
            for (AgentCacheQuiescence owner : owners) owner.quiesceCache();
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.debug(
                    "runtime",
                    "cache.quiesce",
                    "drain-failed",
                    "error_type",
                    failure.getClass().getSimpleName());
            return false;
        }
        synchronized (this) {
            return matchesCacheCommand(request);
        }
    }

    synchronized boolean matchesPageObservation(AgentLauncherPageRequest request) {
        return !closed
                && "com.qinggan.app.launcher".equals(process)
                && request.matches(generationId, catalogSha256, documentGeneration);
    }

    boolean matchesCacheCommand(AgentCacheQuiesceRequest request) {
        return request != null
                && "com.qinggan.app.launcher".equals(process)
                && documentGeneration >= 0
                && request.documentGeneration == documentGeneration
                && request.matchesCode(generationId, catalogSha256);
    }

    /** Apply one typed whole-document result. True means a valid document was accepted. */
    public synchronized boolean reconcile(AgentPlanUpdate update) {
        if (closed) {
            AgentDiagnostics.debug("runtime", "reconcile", "ignored-closed", "process", process);
            return false;
        }
        boolean cleanupAcknowledged = probeTerminalCleanups();
        if (update instanceof AgentPlanUpdate.ValidDesiredAgents) {
            return reconcileValid((AgentPlanUpdate.ValidDesiredAgents) update, cleanupAcknowledged);
        }
        if (update instanceof AgentPlanUpdate.DesiredAgentsDocumentRemoved) {
            failAndStop("desired-document-removed");
        } else if (update instanceof AgentPlanUpdate.InvalidDesiredAgents) {
            String reason = ((AgentPlanUpdate.InvalidDesiredAgents) update).reason();
            failAndStop(reason == null || reason.isEmpty() ? "invalid-desired-document" : reason);
        } else {
            failAndStop("invalid-desired-document");
        }
        acceptedHash = null;
        return false;
    }

    /** A valid correlated ACK may already have been superseded by a newer downlink. */
    public synchronized boolean confirmMutation(AgentPlanUpdate update) {
        if (reconcile(update)) return true;
        return !closed
                && acceptedHash != null
                && update instanceof AgentPlanUpdate.ValidDesiredAgents
                && ((AgentPlanUpdate.ValidDesiredAgents) update).documentGeneration()
                        < documentGeneration;
    }

    public synchronized String acceptedHash() {
        return acceptedHash;
    }

    /** Non-blocking accepted-desired snapshot for target-originated observations. */
    public long documentGenerationSnapshot() {
        return documentGeneration;
    }

    public synchronized long documentGeneration() {
        return documentGeneration;
    }

    /** Stop all live agents and reject future callbacks. */
    public synchronized void close() {
        close(null);
    }

    /**
     * Stop all agents and retain ownership until cleanup is acknowledged. True means cleanup was
     * complete before this call returned; otherwise the listener receives one terminal outcome.
     */
    public synchronized boolean close(CloseListener listener) {
        if (listener != null) closeListener = listener;
        if (closed) return cleanups.isEmpty();
        if (restartPending) {
            closed = true;
            if (listener != null) listener.cleanupFailed();
            return false;
        }
        AgentDiagnostics.debug(
                "runtime",
                "runtime.close",
                "requested",
                "process",
                process,
                "documentGeneration",
                documentGeneration,
                "agents",
                slots.size());
        closed = true;
        desiredConfigs.clear();
        desiredRuntimeFacts = null;
        stopSlots(false, null);
        AgentProfileState.clear();
        AgentContextRegistry.clear();
        publishStatus();
        if (cleanups.isEmpty()) {
            closeTerminalDelivered = true;
            AgentDiagnostics.info("runtime", "runtime.close", "complete", "process", process);
            return true;
        }
        AgentDiagnostics.debug("runtime", "runtime.close", "cleanup-pending", "process", process);
        return false;
    }

    private boolean reconcileValid(
            AgentPlanUpdate.ValidDesiredAgents update, boolean cleanupAcknowledged) {
        long candidateGeneration = update.documentGeneration();
        AgentDiagnostics.debug(
                "runtime",
                "reconcile",
                "candidate",
                "process",
                process,
                "candidateGeneration",
                candidateGeneration,
                "currentGeneration",
                documentGeneration,
                "desiredAgents",
                update.agents().size(),
                "hashPrefix",
                hashPrefix(update.documentHash()));
        boolean ownsSettings = update.agents().containsKey("settings");
        if (ownsSettings != (update.profile() != null)) {
            failAndStop("invalid-settings-projection-owner");
            acceptedHash = null;
            return false;
        }
        String ownershipConflict = AgentOwnershipPolicy.conflictReason(update.agents());
        if (ownershipConflict != null) {
            AgentDiagnostics.error(
                    "runtime",
                    "reconcile",
                    "rejected-owner-conflict",
                    "process",
                    process,
                    "reason",
                    ownershipConflict,
                    "documentGeneration",
                    candidateGeneration);
            failAndStop(ownershipConflict);
            acceptedHash = null;
            return false;
        }
        if (candidateGeneration < documentGeneration) {
            // Correlated acknowledgement replay: an older confirmed snapshot
            // (e.g. a held A10 ACK applied after a newer D11 became active)
            // must not invalidate or stop the current desired runtime. The
            // current document stays authoritative; the stale snapshot is
            // ignored without touching any live slot, accepted hash, or the
            // published profile. This is deliberately an ignore, not a stop:
            // fail-closed applies to authority violations (foreign identity,
            // same-generation equivocation, invalid documents), which are
            // still rejected below and at the parse boundary.
            AgentDiagnostics.debug(
                    "runtime",
                    "reconcile",
                    "ignored-stale-replay",
                    "process",
                    process,
                    "candidateGeneration",
                    candidateGeneration,
                    "currentGeneration",
                    documentGeneration);
            return false;
        }
        if (candidateGeneration == documentGeneration
                && acceptedHash != null
                && !acceptedHash.equals(update.documentHash())) {
            failAndStop("stale-document-generation");
            acceptedHash = null;
            AgentDiagnostics.error(
                    "runtime",
                    "reconcile",
                    "rejected-stale",
                    "process",
                    process,
                    "candidateGeneration",
                    candidateGeneration,
                    "currentGeneration",
                    documentGeneration);
            return false;
        }
        if (candidateGeneration == documentGeneration
                && acceptedHash != null
                && acceptedHash.equals(update.documentHash())) {
            if (cleanupAcknowledged) restartMissingDesiredAgents();
            AgentDiagnostics.debug(
                    "runtime",
                    "reconcile",
                    "unchanged",
                    "process",
                    process,
                    "documentGeneration",
                    documentGeneration,
                    "hashPrefix",
                    hashPrefix(acceptedHash));
            return true;
        }

        boolean runtimeFactsChanged = !update.runtimeFacts().equals(desiredRuntimeFacts);
        if (restartPending) {
            acceptRestartSnapshot(update);
            return true;
        }
        for (Slot slot : slots.values()) {
            if (slot.agent != null
                    && !slot.stopped
                    && !update.agents().containsKey(slot.id)
                    && slot.agent.stopMode() != AgentStopMode.IN_PLACE) {
                return requestRestart(update, slot.context);
            }
        }
        boolean retainingSettings = ownsSettings && !"interface".equals(update.profile().startup());
        if (retainingSettings
                && (update.uninstallCleanup()
                        || runtimeFactsChanged
                        || !canUpdateInPlace(slots.get("settings")))) {
            failAndStop("invalid-retained-settings-host");
            acceptedHash = null;
            return false;
        }
        desiredConfigs.clear();
        desiredConfigs.putAll(update.agents());
        desiredRuntimeFacts = update.runtimeFacts();
        Map<String, Slot> previous = new LinkedHashMap<>(slots);
        slots.clear();
        documentGeneration = candidateGeneration;
        acceptedHash = update.documentHash();
        currentDesiredUpdate = update;
        if (ownsSettings) {
            AgentProfileState.publish(update.profile());
        } else {
            AgentProfileState.clear();
        }

        for (Map.Entry<String, Slot> active :
                new ArrayList<Map.Entry<String, Slot>>(previous.entrySet())) {
            if (update.agents().containsKey(active.getKey())) continue;
            previous.remove(active.getKey());
            stopSlot(active.getValue(), false, null);
            if (restartPending) return true;
        }

        for (Map.Entry<String, AgentConfig> desired : update.agents().entrySet()) {
            String id = desired.getKey();
            Slot existing = previous.remove(id);
            if (retainingSettings && "settings".equals(id)) {
                existing.documentGeneration = candidateGeneration;
                slots.put(id, existing);
                AgentDiagnostics.debug(
                        id,
                        "lifecycle.keep",
                        "startup-applies-at-boot",
                        "process",
                        process,
                        "documentGeneration",
                        candidateGeneration);
                continue;
            }
            if (!runtimeFactsChanged && canUpdateInPlace(existing)) {
                try {
                    existing.documentGeneration = candidateGeneration;
                    AgentConfig replacement = existing.context.replaceConfig(desired.getValue());
                    existing.agent.onConfigChanged(replacement);
                    slots.put(id, existing);
                    AgentDiagnostics.info(
                            id,
                            "lifecycle.config",
                            "updated-in-place",
                            "process",
                            process,
                            "documentGeneration",
                            candidateGeneration,
                            "lifecycleGeneration",
                            existing.lifecycleGeneration);
                    continue;
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                    AgentDiagnostics.error(
                            id,
                            "lifecycle.config",
                            "restart-after-failure",
                            "process",
                            process,
                            "exception",
                            AgentDiagnostics.failureClass(failure),
                            "documentGeneration",
                            candidateGeneration,
                            "lifecycleGeneration",
                            existing.lifecycleGeneration);
                    stopSlot(existing, false, null);
                }
            } else if (existing != null) {
                stopSlot(existing, false, null);
            }
            if (slots.containsKey(id)) {
                continue;
            }
            if (!hasBlockingCleanup(id)) {
                start(id, desired.getValue(), update.runtimeFacts(), candidateGeneration);
            } else {
                AgentDiagnostics.error(
                        id,
                        "lifecycle.start",
                        "blocked-cleanup-pending",
                        "process",
                        process,
                        "documentGeneration",
                        candidateGeneration);
            }
        }
        refreshContextRegistry();
        publishStatus();
        AgentDiagnostics.debug(
                "runtime",
                "reconcile",
                "accepted",
                "process",
                process,
                "documentGeneration",
                documentGeneration,
                "agents",
                slots.size(),
                "hashPrefix",
                hashPrefix(acceptedHash));
        return true;
    }

    private boolean requestRestart(
            AgentPlanUpdate.ValidDesiredAgents update, AgentContext context) {
        return requestRestart(update, context, true);
    }

    private boolean requestRestart(
            AgentPlanUpdate.ValidDesiredAgents update,
            AgentContext context,
            boolean reportFailure) {
        if (update.documentGeneration() == failedRestartGeneration) return false;
        try {
            restartHandler.restart(context, process, update.documentGeneration());
            restartPending = true;
            acceptRestartSnapshot(update);
            AgentDiagnostics.info(
                    "runtime",
                    "process.restart",
                    "requested",
                    "process",
                    process,
                    "documentGeneration",
                    update.documentGeneration());
            return true;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            failedRestartGeneration = update.documentGeneration();
            AgentDiagnostics.error(
                    "runtime",
                    "process.restart",
                    "failed",
                    "process",
                    process,
                    "documentGeneration",
                    update.documentGeneration(),
                    "exception",
                    AgentDiagnostics.failureClass(failure),
                    "message",
                    AgentDiagnostics.failureMessage(failure));
            if (reportFailure) {
                List<AgentStatusDocument.Entry> failures = new ArrayList<>();
                for (Slot slot : slots.values()) {
                    failures.add(
                            new AgentStatusDocument.Entry(
                                    slot.id,
                                    slot.lifecycleGeneration,
                                    STATE_FAILED,
                                    "process-restart-failed",
                                    throwableDetails(failure)));
                }
                publish(documentGeneration, failures);
            }
            return false;
        }
    }

    private void acceptRestartSnapshot(AgentPlanUpdate.ValidDesiredAgents update) {
        documentGeneration = update.documentGeneration();
        acceptedHash = update.documentHash();
        desiredConfigs.clear();
        desiredConfigs.putAll(update.agents());
        desiredRuntimeFacts = update.runtimeFacts();
        currentDesiredUpdate = update;
        List<AgentStatusDocument.Entry> entries = new ArrayList<>();
        for (String id : update.agents().keySet()) {
            Slot slot = slots.get(id);
            entries.add(
                    new AgentStatusDocument.Entry(
                            id,
                            slot == null ? 0 : slot.lifecycleGeneration,
                            STATE_WAITING,
                            "process-restart-pending",
                            new JSONObject()));
        }
        publish(documentGeneration, entries);
    }

    private void start(
            String id, AgentConfig config, AgentRuntimeFacts runtimeFacts, long desiredGeneration) {
        long lifecycleGeneration = ++lifecycleCounter;
        AgentContext context = null;
        Agent agent;
        String constructionReason = "agent-context-failed";
        try {
            // No agent exists yet if context creation fails. A fresh context has no owned
            // hook or task handles until it is passed to the agent's start boundary.
            context =
                    java.util.Objects.requireNonNull(
                            contextFactory.create(id, config.jsonCopy(), runtimeFacts),
                            "agent-context");
            constructionReason = "agent-construction-failed";
            agent = resolver == null ? null : resolver.create(id);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            if (context != null) context.closeFaultChannel();
            Slot failed = new Slot(id, null, null, lifecycleGeneration, desiredGeneration);
            failed.fail(constructionReason, throwableDetails(failure));
            slots.put(id, failed);
            AgentDiagnostics.error(
                    id,
                    "lifecycle.create",
                    "failed",
                    "process",
                    process,
                    "reason",
                    constructionReason,
                    "exception",
                    AgentDiagnostics.failureClass(failure),
                    "message",
                    AgentDiagnostics.failureMessage(failure),
                    "documentGeneration",
                    desiredGeneration,
                    "lifecycleGeneration",
                    lifecycleGeneration);
            return;
        }
        Slot slot = new Slot(id, agent, context, lifecycleGeneration, desiredGeneration);
        context.bindFaultReporter(new FencedFaultReporter(slot));
        slots.put(id, slot);
        AgentDiagnostics.debug(
                id,
                "lifecycle.start",
                "requested",
                "process",
                process,
                "documentGeneration",
                desiredGeneration,
                "lifecycleGeneration",
                lifecycleGeneration,
                "mode",
                agent instanceof AgentAsync ? "async" : "sync");
        if (agent == null) {
            slot.fail("unknown-agent-id", new JSONObject());
            AgentDiagnostics.error(
                    id,
                    "lifecycle.start",
                    "failed",
                    "process",
                    process,
                    "reason",
                    "unknown-agent-id",
                    "documentGeneration",
                    desiredGeneration,
                    "lifecycleGeneration",
                    lifecycleGeneration);
            return;
        }

        if (agent instanceof AgentAsync) {
            slot.state = STATE_WAITING;
            slot.reason = "initial-sync";
            try {
                AgentStartHandle handle =
                        ((AgentAsync) agent)
                                .startAsync(
                                        context,
                                        lifecycleGeneration,
                                        new FencedReadinessCallback(slot));
                slot.startHandle = handle == null ? AgentStartHandle.NONE : handle;
                if (slot.stopped) slot.startHandle.cancel();
                AgentDiagnostics.debug(
                        id,
                        "lifecycle.start",
                        slot.stopped ? "cancelled-before-handle" : "waiting",
                        "process",
                        process,
                        "documentGeneration",
                        desiredGeneration,
                        "lifecycleGeneration",
                        lifecycleGeneration);
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                slot.fail("agent-start-failed", throwableDetails(failure));
                AgentDiagnostics.error(
                        id,
                        "lifecycle.start",
                        "failed",
                        "process",
                        process,
                        "reason",
                        "agent-start-failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure),
                        "message",
                        AgentDiagnostics.failureMessage(failure),
                        "documentGeneration",
                        desiredGeneration,
                        "lifecycleGeneration",
                        lifecycleGeneration);
                stopAgent(slot);
            }
            return;
        }

        try {
            agent.start(context);
            slot.state = STATE_ACTIVE;
            slot.reason = REASON_READY;
            AgentDiagnostics.info(
                    id,
                    "lifecycle.start",
                    "active",
                    "process",
                    process,
                    "documentGeneration",
                    desiredGeneration,
                    "lifecycleGeneration",
                    lifecycleGeneration);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            slot.fail("agent-start-failed", throwableDetails(failure));
            AgentDiagnostics.error(
                    id,
                    "lifecycle.start",
                    "failed",
                    "process",
                    process,
                    "reason",
                    "agent-start-failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure),
                    "message",
                    AgentDiagnostics.failureMessage(failure),
                    "documentGeneration",
                    desiredGeneration,
                    "lifecycleGeneration",
                    lifecycleGeneration);
            stopAgent(slot);
        }
    }

    private void failAndStop(String reason) {
        desiredConfigs.clear();
        desiredRuntimeFacts = null;
        AgentProfileState.clear();
        AgentDiagnostics.error(
                "runtime",
                "reconcile",
                "failed",
                "process",
                process,
                "reason",
                reason,
                "documentGeneration",
                documentGeneration,
                "agents",
                slots.size());
        Map<String, AgentStatusDocument.Entry> failures = new LinkedHashMap<>();
        for (Slot slot : slots.values()) {
            failures.put(
                    slot.id,
                    new AgentStatusDocument.Entry(
                            slot.id,
                            slot.lifecycleGeneration,
                            STATE_FAILED,
                            reason,
                            new JSONObject()));
        }
        stopSlots(false, null);
        for (CleanupSlot cleanup : cleanups.values()) {
            failures.put(cleanup.slot.id, cleanup.slot.statusEntry());
        }
        AgentContextRegistry.clear();
        publish(
                documentGeneration < 0 ? 0 : documentGeneration,
                new ArrayList<AgentStatusDocument.Entry>(failures.values()));
    }

    private void stopSlots(boolean reportFailure, String reason) {
        List<Slot> previous = new ArrayList<>(slots.values());
        slots.clear();
        for (Slot slot : previous) {
            stopSlot(slot, reportFailure, reason);
        }
    }

    private boolean canUpdateInPlace(Slot slot) {
        return slot != null
                && slot.agent != null
                && !slot.stopped
                && (STATE_ACTIVE.equals(slot.state)
                        || (STATE_WAITING.equals(slot.state)
                                && slot.agent instanceof AgentAsync
                                && ((AgentAsync) slot.agent).acceptsConfigDuringStartup()));
    }

    private void stopSlot(Slot slot, boolean reportFailure, String reason) {
        AgentDiagnostics.debug(
                slot.id,
                "lifecycle.stop",
                "requested",
                "process",
                process,
                "documentGeneration",
                slot.documentGeneration,
                "lifecycleGeneration",
                slot.lifecycleGeneration,
                "previousState",
                slot.state);
        try {
            slot.startHandle.cancel();
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.error(
                    slot.id,
                    "lifecycle.cancel",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure),
                    "message",
                    AgentDiagnostics.failureMessage(failure),
                    "stack",
                    AgentDiagnostics.failureStack(failure),
                    "lifecycleGeneration",
                    slot.lifecycleGeneration);
        }
        stopAgent(slot);
        if (reportFailure) slot.fail(reason, new JSONObject());
    }

    private void stopAgent(Slot slot) {
        if (slot.agent == null || slot.stopped) return;
        slot.context.closeFaultChannel();
        slot.stopped = true;
        try {
            slot.agent.stop();
            AgentDiagnostics.info(
                    slot.id,
                    "lifecycle.stop",
                    "complete",
                    "process",
                    process,
                    "documentGeneration",
                    slot.documentGeneration,
                    "lifecycleGeneration",
                    slot.lifecycleGeneration);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            if (currentDesiredUpdate != null
                    && !currentDesiredUpdate.agents().containsKey(slot.id)
                    && requestRestart(currentDesiredUpdate, slot.context, false)) return;
            scheduleCleanup(slot, failure);
            AgentDiagnostics.error(
                    slot.id,
                    "lifecycle.stop",
                    "failed",
                    "process",
                    process,
                    "exception",
                    AgentDiagnostics.failureClass(failure),
                    "documentGeneration",
                    slot.documentGeneration,
                    "lifecycleGeneration",
                    slot.lifecycleGeneration);
        }
    }

    private boolean hasPendingCleanup(String id) {
        for (CleanupSlot cleanup : cleanups.values()) {
            if (cleanup.slot.id.equals(id)) return true;
        }
        return false;
    }

    private boolean hasBlockingCleanup(String id) {
        if (hasPendingCleanup(id)) return true;
        for (CleanupSlot cleanup : cleanups.values()) {
            if (AgentOwnershipPolicy.conflicts(cleanup.slot.id, id)) return true;
        }
        return false;
    }

    private void scheduleCleanup(final Slot slot, Throwable initialFailure) {
        if (cleanups.containsKey(slot.lifecycleGeneration)) return;
        final CleanupSlot cleanup = new CleanupSlot(slot, slot.state, slot.reason, slot.details);
        cleanups.put(slot.lifecycleGeneration, cleanup);
        slot.fail("agent-cleanup-pending", cleanupDetails(0, initialFailure));
        slot.context
                .scheduler()
                .retry(
                        new AgentScheduler.RetryPolicy(
                                CLEANUP_RETRY_ATTEMPTS, CLEANUP_RETRY_DELAY_MS),
                        new AgentScheduler.RetryStep() {
                            @Override
                            public AgentScheduler.Decision step() {
                                return retryCleanup(cleanup);
                            }
                        });
    }

    private AgentScheduler.Decision retryCleanup(CleanupSlot cleanup) {
        Throwable failure = null;
        try {
            cleanup.slot.agent.stop();
        } catch (Throwable value) {
            AgentContractFailures.rethrowIfFatal(value);
            failure = value;
        }
        CloseListener terminalListener = null;
        boolean terminalSuccess = false;
        AgentScheduler.Decision decision;
        synchronized (this) {
            if (cleanups.get(cleanup.slot.lifecycleGeneration) != cleanup) {
                return AgentScheduler.Decision.STOP;
            }
            cleanup.attempts++;
            if (failure == null) {
                completeCleanup(cleanup, true);
                refreshContextRegistry();
                publishStatus();
                AgentDiagnostics.info(
                        cleanup.slot.id,
                        "lifecycle.cleanup",
                        "complete",
                        "attempt",
                        cleanup.attempts,
                        "lifecycleGeneration",
                        cleanup.slot.lifecycleGeneration);
                if (closed && cleanups.isEmpty() && !closeTerminalDelivered) {
                    closeTerminalDelivered = true;
                    terminalListener = closeListener;
                    terminalSuccess = true;
                }
                decision = AgentScheduler.Decision.STOP;
            } else {
                boolean terminal = cleanup.attempts >= CLEANUP_RETRY_ATTEMPTS;
                cleanup.slot.fail(
                        terminal ? "agent-cleanup-failed" : "agent-cleanup-pending",
                        cleanupDetails(cleanup.attempts, failure));
                publishStatus();
                AgentDiagnostics.error(
                        cleanup.slot.id,
                        "lifecycle.cleanup",
                        terminal ? "failed" : "retry",
                        "attempt",
                        cleanup.attempts,
                        "exception",
                        AgentDiagnostics.failureClass(failure),
                        "lifecycleGeneration",
                        cleanup.slot.lifecycleGeneration);
                if (terminal && closed && !closeTerminalDelivered) {
                    closeTerminalDelivered = true;
                    terminalListener = closeListener;
                }
                decision = terminal ? AgentScheduler.Decision.STOP : AgentScheduler.Decision.RETRY;
            }
        }
        if (terminalListener != null) {
            if (terminalSuccess) terminalListener.cleanupComplete();
            else terminalListener.cleanupFailed();
        }
        return decision;
    }

    /** One later desired-state request may acknowledge a queued main callback after exhaustion. */
    private boolean probeTerminalCleanups() {
        boolean acknowledged = false;
        for (CleanupSlot cleanup : new ArrayList<CleanupSlot>(cleanups.values())) {
            if (!"agent-cleanup-failed".equals(cleanup.slot.reason)) continue;
            try {
                cleanup.slot.agent.stop();
                completeCleanup(cleanup, false);
                acknowledged = true;
                AgentDiagnostics.info(
                        cleanup.slot.id,
                        "lifecycle.cleanup",
                        "acknowledged-late",
                        "lifecycleGeneration",
                        cleanup.slot.lifecycleGeneration);
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                cleanup.slot.fail(
                        "agent-cleanup-failed", cleanupDetails(cleanup.attempts, failure));
                AgentDiagnostics.error(
                        cleanup.slot.id,
                        "lifecycle.cleanup",
                        "probe-failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure),
                        "lifecycleGeneration",
                        cleanup.slot.lifecycleGeneration);
            }
        }
        if (acknowledged) {
            refreshContextRegistry();
            publishStatus();
        }
        return acknowledged;
    }

    private void completeCleanup(CleanupSlot cleanup, boolean restartDesired) {
        cleanups.remove(cleanup.slot.lifecycleGeneration);
        if (slots.get(cleanup.slot.id) == cleanup.slot) {
            cleanup.slot.state = cleanup.previousState;
            cleanup.slot.reason = cleanup.previousReason;
            cleanup.slot.details = cleanup.previousDetails;
        } else if (restartDesired && !closed && !desiredConfigs.isEmpty()) {
            startMissingDesiredAgents();
        }
    }

    private void restartMissingDesiredAgents() {
        startMissingDesiredAgents();
        refreshContextRegistry();
        publishStatus();
    }

    private void startMissingDesiredAgents() {
        for (Map.Entry<String, AgentConfig> desired : desiredConfigs.entrySet()) {
            String id = desired.getKey();
            if (!slots.containsKey(id) && !hasBlockingCleanup(id)) {
                start(id, desired.getValue(), desiredRuntimeFacts, documentGeneration);
            }
        }
    }

    private static JSONObject cleanupDetails(int attempt, Throwable failure) {
        JSONObject details = throwableDetails(failure);
        try {
            details.put("cleanupAttempt", attempt);
            details.put("cleanupMaxAttempts", CLEANUP_RETRY_ATTEMPTS);
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
            // The exception class remains available when optional counters cannot serialize.
        }
        return details;
    }

    private void refreshContextRegistry() {
        Map<String, Agent> agents = new LinkedHashMap<>();
        Map<String, AgentContext> contexts = new LinkedHashMap<>();
        for (Slot slot : slots.values()) {
            if (slot.agent == null || slot.stopped) continue;
            agents.put(slot.id, slot.agent);
            contexts.put(slot.id, slot.context);
        }
        AgentContextRegistry.set(agents, contexts);
    }

    private void publishStatus() {
        List<AgentStatusDocument.Entry> entries = new ArrayList<>();
        for (Slot slot : slots.values()) {
            entries.add(slot.statusEntry());
            logStatusChange(slot, slot.documentGeneration);
        }
        for (CleanupSlot cleanup : cleanups.values()) {
            Slot slot = cleanup.slot;
            if (slots.get(slot.id) == slot) continue;
            entries.add(slot.statusEntry());
            logStatusChange(slot, documentGeneration);
        }
        long publishedGeneration = documentGeneration < 0 ? 0 : documentGeneration;
        AgentStatusDocument prepared = null;
        try {
            prepared =
                    new AgentStatusDocument(
                            process, generationId, catalogSha256, publishedGeneration, entries);
        } catch (IllegalArgumentException failure) {
            if (!"status-document-too-large".equals(failure.getMessage())) throw failure;
            entries.clear();
            for (Slot slot : slots.values()) entries.add(slot.statusEntry(false));
            for (CleanupSlot cleanup : cleanups.values()) {
                if (slots.get(cleanup.slot.id) != cleanup.slot)
                    entries.add(cleanup.slot.statusEntry(false));
            }
        }
        publish(publishedGeneration, entries, prepared);
    }

    private void logStatusChange(Slot slot, long generation) {
        if (!slot.statusLog.changed(slot.state, slot.reason, generation)) return;
        AgentDiagnostics.debug(
                slot.id,
                "status.change",
                slot.state,
                "process",
                process,
                "reason",
                slot.reason,
                "documentGeneration",
                generation,
                "lifecycleGeneration",
                slot.lifecycleGeneration);
    }

    private void publish(long generation, List<AgentStatusDocument.Entry> entries) {
        publish(generation, entries, null);
    }

    private void publish(
            long generation,
            List<AgentStatusDocument.Entry> entries,
            AgentStatusDocument prepared) {
        if (statusPublisher == null) {
            return;
        }
        try {
            statusPublisher.publish(
                    prepared == null
                            ? new AgentStatusDocument(
                                    process, generationId, catalogSha256, generation, entries)
                            : prepared);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.error(
                    "runtime",
                    "status.publish",
                    "failed",
                    "process",
                    process,
                    "documentGeneration",
                    generation,
                    "entries",
                    entries.size(),
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private static JSONObject throwableDetails(Throwable failure) {
        JSONObject details = new JSONObject();
        try {
            details.put("exception", failure == null ? "unknown" : failure.getClass().getName());
            details.put("message", AgentDiagnostics.failureMessage(failure));
            details.put("stack", AgentDiagnostics.failureStack(failure));
        } catch (Throwable serializationFailure) {
            AgentContractFailures.rethrowIfFatal(serializationFailure);
            AgentLog.error(
                    "voboost-runtime", "failure details unavailable: " + serializationFailure);
        }
        return details;
    }

    private final class FencedReadinessCallback implements AgentReadinessCallback {
        private final Slot slot;
        private final long admissionDocumentGeneration;

        FencedReadinessCallback(Slot slot) {
            this.slot = slot;
            this.admissionDocumentGeneration = slot.documentGeneration;
        }

        @Override
        public void ready(JSONObject details) {
            complete(STATE_ACTIVE, "ready", details);
        }

        @Override
        public void application(AgentStartupApplication application) {
            synchronized (AgentRuntimeController.this) {
                if (application == null
                        || closed
                        || slots.get(slot.id) != slot
                        || slot.documentGeneration != admissionDocumentGeneration
                        || slot.documentGeneration != documentGeneration
                        || hasBlockingCleanup(slot.id)
                        || slot.stopped
                        || slot.startupApplication != null
                        || STATE_FAILED.equals(slot.state)) return;
                slot.startupApplication = application;
                slot.startupApplicationDocumentGeneration = admissionDocumentGeneration;
                publishStatus();
            }
        }

        @Override
        public void vehicleObservation(AgentVehicleObservation observation) {
            synchronized (AgentRuntimeController.this) {
                if (observation == null
                        || !"vehicle-drive-pedestrian-warning".equals(slot.id)
                        || closed
                        || slots.get(slot.id) != slot
                        || slot.documentGeneration != documentGeneration
                        || hasBlockingCleanup(slot.id)
                        || slot.stopped
                        || STATE_FAILED.equals(slot.state)) return;
                AgentVehicleObservation previous = slot.vehicleObservation;
                if (previous != null
                        && (observation.sequence <= previous.sequence
                                || observation.observedAtBootMs < previous.observedAtBootMs))
                    return;
                slot.vehicleObservation = observation;
                slot.vehicleObservationDocumentGeneration = slot.documentGeneration;
                publishStatus();
            }
        }

        @Override
        public void failed(String reason, JSONObject details) {
            complete(STATE_FAILED, reason, details);
        }

        private void complete(String state, String reason, JSONObject details) {
            synchronized (AgentRuntimeController.this) {
                if (closed
                        || slots.get(slot.id) != slot
                        || slot.documentGeneration != documentGeneration
                        || hasBlockingCleanup(slot.id)
                        || slot.stopped) {
                    AgentDiagnostics.debug(
                            slot.id,
                            "readiness.callback",
                            "rejected-stale",
                            "process",
                            process,
                            "callbackState",
                            state,
                            "documentGeneration",
                            slot.documentGeneration,
                            "currentGeneration",
                            documentGeneration,
                            "lifecycleGeneration",
                            slot.lifecycleGeneration);
                    return;
                }
                try {
                    slot.state = state;
                    slot.reason =
                            reason == null || reason.isEmpty() ? "agent-start-failed" : reason;
                    slot.details =
                            details == null ? new JSONObject() : new JSONObject(details.toString());
                    slot.statusEntry();
                } catch (Throwable invalidDetails) {
                    AgentContractFailures.rethrowIfFatal(invalidDetails);
                    slot.fail("invalid-readiness-details", new JSONObject());
                }
                if (STATE_FAILED.equals(slot.state)) stopAgent(slot);
                if (STATE_FAILED.equals(slot.state)) {
                    AgentDiagnostics.error(
                            slot.id,
                            "readiness.callback",
                            "failed",
                            "process",
                            process,
                            "reason",
                            slot.reason,
                            "documentGeneration",
                            slot.documentGeneration,
                            "lifecycleGeneration",
                            slot.lifecycleGeneration,
                            "details",
                            slot.details.toString());
                } else {
                    AgentDiagnostics.info(
                            slot.id,
                            "readiness.callback",
                            "active",
                            "process",
                            process,
                            "reason",
                            slot.reason,
                            "documentGeneration",
                            slot.documentGeneration,
                            "lifecycleGeneration",
                            slot.lifecycleGeneration,
                            "details",
                            slot.details.toString());
                }
                refreshContextRegistry();
                publishStatus();
            }
        }
    }

    /**
     * Callback faults are always delivered off the OEM callback thread. This avoids a lock inversion
     * with stop(), which owns the controller monitor while synchronously publishing main-thread
     * keyboard cleanup. Sequence fencing makes publication deterministic even when worker delivery
     * is reordered.
     */
    private final class FencedFaultReporter implements AgentContext.FaultReporter {
        private final Slot slot;

        FencedFaultReporter(Slot slot) {
            this.slot = slot;
        }

        @Override
        public void report(
                final long sequence,
                final String key,
                final String reason,
                final JSONObject details,
                final boolean terminal) {
            slot.context
                    .scheduler()
                    .submit(
                            new Runnable() {
                                @Override
                                public void run() {
                                    applyFault(slot, sequence, key, reason, details, terminal);
                                }
                            });
        }

        @Override
        public void clear(final long sequence, final String key) {
            slot.context
                    .scheduler()
                    .submit(
                            new Runnable() {
                                @Override
                                public void run() {
                                    clearFault(slot, sequence, key);
                                }
                            });
        }
    }

    private void applyFault(
            Slot slot,
            long sequence,
            String key,
            String reason,
            JSONObject details,
            boolean terminal) {
        synchronized (this) {
            if (!acceptFault(slot, sequence)) return;
            String safeKey = boundedToken(key, "callback", MAX_FAULT_KEY_CHARS);
            String safeReason =
                    boundedToken(
                            reason,
                            terminal ? "agent-callback-failed" : "agent-callback-retryable",
                            AgentStatusDocument.MAX_REASON_BYTES);
            slot.lastFaultSequence = sequence;
            slot.faultKey = safeKey;
            slot.reason = safeReason;
            slot.details = boundedFaultDetails(details);
            if (terminal) {
                slot.state = STATE_FAILED;
                // A terminal agent is already logical pass-through. Revoke its reporting
                // capability so late callbacks cannot overwrite this terminal record.
                slot.context.closeFaultChannel();
            }
            publishStatus();
            AgentDiagnostics.error(
                    slot.id,
                    "callback.fault",
                    terminal ? "failed" : "retryable",
                    "reason",
                    safeReason,
                    "fault_key",
                    safeKey,
                    "documentGeneration",
                    slot.documentGeneration,
                    "lifecycleGeneration",
                    slot.lifecycleGeneration);
        }
    }

    private void clearFault(Slot slot, long sequence, String key) {
        synchronized (this) {
            if (!acceptFault(slot, sequence) || !STATE_ACTIVE.equals(slot.state)) return;
            String safeKey = boundedToken(key, "callback", MAX_FAULT_KEY_CHARS);
            // A later clear fences an earlier report even if worker delivery is reordered and the
            // earlier report has not populated faultKey yet.
            slot.lastFaultSequence = sequence;
            if (!safeKey.equals(slot.faultKey)) return;
            slot.faultKey = null;
            slot.reason = REASON_READY;
            slot.details = new JSONObject();
            publishStatus();
            AgentDiagnostics.info(
                    slot.id,
                    "callback.fault",
                    "cleared",
                    "fault_key",
                    safeKey,
                    "documentGeneration",
                    slot.documentGeneration,
                    "lifecycleGeneration",
                    slot.lifecycleGeneration);
        }
    }

    private boolean acceptFault(Slot slot, long sequence) {
        boolean accepted =
                !closed
                        && slots.get(slot.id) == slot
                        && slot.documentGeneration == documentGeneration
                        && !slot.stopped
                        && sequence > slot.lastFaultSequence
                        && !STATE_FAILED.equals(slot.state);
        if (!accepted) {
            AgentDiagnostics.debug(
                    slot.id,
                    "callback.fault",
                    "rejected-stale",
                    "sequence",
                    sequence,
                    "last_sequence",
                    slot.lastFaultSequence,
                    "documentGeneration",
                    slot.documentGeneration,
                    "currentGeneration",
                    documentGeneration,
                    "lifecycleGeneration",
                    slot.lifecycleGeneration);
        }
        return accepted;
    }

    private static String boundedToken(String value, String fallback, int maxBytes) {
        String source = value == null || value.isEmpty() ? fallback : value;
        StringBuilder safe = new StringBuilder();
        for (int index = 0; index < source.length(); index++) {
            char ch = source.charAt(index);
            boolean accepted =
                    ch >= 'a' && ch <= 'z'
                            || ch >= 'A' && ch <= 'Z'
                            || ch >= '0' && ch <= '9'
                            || ch == '-'
                            || ch == '_'
                            || ch == '.';
            safe.append(accepted ? ch : '_');
            if (safe.toString().getBytes(StandardCharsets.UTF_8).length >= maxBytes) break;
        }
        return safe.length() == 0 ? fallback : safe.toString();
    }

    private static JSONObject boundedFaultDetails(JSONObject details) {
        JSONObject copy;
        try {
            copy = details == null ? new JSONObject() : new JSONObject(details.toString());
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            copy = new JSONObject();
        }
        if (copy.toString().getBytes(StandardCharsets.UTF_8).length
                <= AgentStatusDocument.MAX_DETAILS_BYTES) {
            return copy;
        }
        JSONObject bounded = new JSONObject();
        try {
            bounded.put("detailsDropped", true);
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
            // Empty details remain schema-valid if even the marker cannot serialize.
        }
        return bounded;
    }

    private static String hashPrefix(String hash) {
        if (hash == null) return "none";
        return hash.length() <= 12 ? hash : hash.substring(0, 12);
    }

    private static final class CleanupSlot {
        final Slot slot;
        final String previousState;
        final String previousReason;
        final JSONObject previousDetails;
        int attempts;

        CleanupSlot(
                Slot slot,
                String previousState,
                String previousReason,
                JSONObject previousDetails) {
            this.slot = slot;
            this.previousState = previousState;
            this.previousReason = previousReason;
            this.previousDetails = previousDetails;
        }
    }

    private static final class Slot {
        final AgentDiagnosticTransition statusLog = new AgentDiagnosticTransition();
        final String id;
        final Agent agent;
        final AgentContext context;
        final long lifecycleGeneration;
        long documentGeneration;
        AgentStartHandle startHandle = AgentStartHandle.NONE;
        String state = STATE_WAITING;
        String reason = "initial-sync";
        JSONObject details = new JSONObject();
        AgentStartupApplication startupApplication;
        long startupApplicationDocumentGeneration = -1;
        AgentVehicleObservation vehicleObservation;
        long vehicleObservationDocumentGeneration = -1;
        boolean stopped;
        long lastFaultSequence;
        String faultKey;

        Slot(
                String id,
                Agent agent,
                AgentContext context,
                long lifecycleGeneration,
                long documentGeneration) {
            this.id = id;
            this.agent = agent;
            this.context = context;
            this.lifecycleGeneration = lifecycleGeneration;
            this.documentGeneration = documentGeneration;
        }

        void fail(String failureReason, JSONObject failureDetails) {
            state = STATE_FAILED;
            reason = failureReason;
            details = failureDetails == null ? new JSONObject() : failureDetails;
        }

        AgentStatusDocument.Entry statusEntry() {
            return statusEntry(true);
        }

        AgentStatusDocument.Entry statusEntry(boolean includeApplication) {
            JSONObject currentDetails = details;
            // This reserved field is generated only from the fenced typed callback;
            // ordinary readiness details cannot manufacture a live observation.
            if (details.has("vehicleObservation")) {
                try {
                    currentDetails = new JSONObject(details.toString());
                    currentDetails.remove("vehicleObservation");
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                    throw new IllegalArgumentException("invalid-live-observation-details", failure);
                }
            }
            final JSONObject baseDetails = currentDetails;
            if (includeApplication
                    && startupApplication != null
                    && startupApplicationDocumentGeneration == documentGeneration) {
                try {
                    if (currentDetails == baseDetails)
                        currentDetails = new JSONObject(baseDetails.toString());
                    JSONObject receipt = new JSONObject();
                    receipt.put("authority", "backend");
                    receipt.put(
                            "documentGeneration",
                            Long.toString(startupApplicationDocumentGeneration));
                    receipt.put("lifecycleGeneration", Long.toString(lifecycleGeneration));
                    receipt.put("clockDomain", "android.elapsedRealtime");
                    receipt.put("observedAtBootMs", startupApplication.observedAtBootMs);
                    receipt.put(
                            "outcome",
                            startupApplication.outcome
                                            == AgentStartupApplication.Outcome.MATCHED_NOOP
                                    ? "matchedNoop"
                                    : "writeVerified");
                    receipt.put("contract", startupApplication.contract);
                    receipt.put("intent", startupApplication.intent);
                    org.json.JSONArray semantics = new org.json.JSONArray();
                    for (AgentStartupApplication.Semantic semantic : startupApplication.semantics) {
                        JSONObject value = new JSONObject();
                        value.put("name", semantic.name);
                        value.put("desired", semantic.desired);
                        value.put("actual", semantic.actual);
                        semantics.put(value);
                    }
                    receipt.put("semantics", semantics);
                    currentDetails.put("startupApplication", receipt);
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                    throw new IllegalArgumentException("invalid-startup-application", failure);
                }
            }
            if (includeApplication
                    && vehicleObservation != null
                    && vehicleObservationDocumentGeneration == documentGeneration) {
                try {
                    if (currentDetails == baseDetails)
                        currentDetails = new JSONObject(baseDetails.toString());
                    JSONObject observation = new JSONObject();
                    observation.put("authority", "backend");
                    observation.put("documentGeneration", Long.toString(documentGeneration));
                    observation.put("lifecycleGeneration", Long.toString(lifecycleGeneration));
                    observation.put("clockDomain", "android.elapsedRealtime");
                    observation.put("contract", vehicleObservation.contract);
                    observation.put("semantic", vehicleObservation.semantic);
                    observation.put("desiredDisabled", vehicleObservation.desiredDisabled);
                    observation.put(
                            "actual",
                            vehicleObservation.actual.name().toLowerCase(java.util.Locale.ROOT));
                    observation.put("sequence", vehicleObservation.sequence);
                    observation.put("observedAtBootMs", vehicleObservation.observedAtBootMs);
                    currentDetails.put("vehicleObservation", observation);
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                    throw new IllegalArgumentException("invalid-live-vehicle-observation", failure);
                }
            }
            if (currentDetails != baseDetails
                    && currentDetails
                                    .toString()
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)
                                    .length
                            > AgentStatusDocument.MAX_DETAILS_BYTES) currentDetails = baseDetails;
            return new AgentStatusDocument.Entry(
                    id, lifecycleGeneration, state, reason, currentDetails);
        }
    }
}
