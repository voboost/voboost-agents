package ru.voboost.agents.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.json.JSONObject;

import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentLog;
import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfileState;

/**
 * Settings mutations complete from correlated durable owner receipts (U), independently of runtime
 * application (A/D). One bounded polling worker handles each row's monotonic deadline. Per-row
 * tokens prevent old receipts or owner reads from replacing a newer local selection. Owner reads
 * recover lost receipts and initialize reopened panels without mutating intent.
 */
final class SettingsMutations {

    private static final String TAG = "voboost-settings-mutations";
    private static final long ACK_TIMEOUT_MS = 10_000L;
    private static final long ACK_POLL_INTERVAL_MS = 250L;
    private static final int MAX_OUTSTANDING = 64;

    /**
     * One live pending row: the submitted request's id, the row fence token and the monotonic
     * submit-time deadline. Keyed by rowKey in PENDING.
     */
    private static final class Mutation {
        final String rowKey;
        final String key;
        final long requestId;
        final long fenceToken;
        final long deadlineAt;
        volatile boolean ready;
        boolean read;

        Mutation(String rowKey, String key, long requestId, long fenceToken, long deadlineAt) {
            this.rowKey = rowKey;
            this.key = key;
            this.requestId = requestId;
            this.fenceToken = fenceToken;
            this.deadlineAt = deadlineAt;
        }
    }

    /** Live outstanding requests by request id (each carries its rowKey). */
    private static final Map<Long, Mutation> PENDING =
            Collections.synchronizedMap(new HashMap<Long, Mutation>());

    private static final Object SUBMIT_LOCK = new Object();
    private static final Map<String, Long> LAST_READ = new HashMap<>();

    /** The per-row fence store the worker completes tokens against. */
    static final SettingsPendingCheckbox PENDING_ROW = new SettingsPendingCheckbox();

    /** Test-only monotonic clock and transport seams (review-tail A2). */
    interface Clock {
        long now();
    }

    /** Test-only ack transport: null means "not yet delivered". */
    interface AckTransport {
        String poll(long requestId);
    }

    private static volatile Clock clock =
            new Clock() {
                @Override
                public long now() {
                    return System.nanoTime() / 1_000_000L;
                }
            };
    private static volatile AckTransport ackTransport =
            new AckTransport() {
                @Override
                public String poll(long requestId) {
                    return AgentEvents.takeSaved(requestId);
                }
            };
    private static final AtomicBoolean WORKER_SCHEDULED = new AtomicBoolean();

    private SettingsMutations() {}

    /** Test-only: install a virtual clock / ack transport. */
    static void installSeams(Clock clockOverride, AckTransport transportOverride) {
        clock = clockOverride;
        ackTransport = transportOverride;
    }

    /** Test-only: drop every live row without terminals (no repaint). */
    static void clearForTest() {
        synchronized (PENDING) {
            for (Mutation mutation : PENDING.values()) {
                PENDING_ROW.complete(mutation.fenceToken);
            }
            PENDING.clear();
            LAST_READ.clear();
            PENDING_ROW.clearFailures();
            PENDING_ROW.clearChoicesForTest();
        }
    }

    /**
     * Emits one mutation event and registers its bounded per-row ack poll. Never blocks the caller
     * and never throws. Checkbox presentation keeps the user's latest choice even when transmission
     * or confirmation fails.
     *
     * @param type event type ("checkbox"|"radio"), diagnostics only
     * @param payload daemon payload ({@code <rowKey>:<value>})
     * @return false when this exact mutation is already in flight on its row (the row is still
     *     pending), the outstanding map is full or emission fails; the checkbox intent remains
     *     independent of the delivery result
     */
    static boolean submit(String type, String payload) {
        boolean submitted = false;
        Mutation submittedMutation = null;
        boolean hadFailure;
        SettingsMutationFailure.Reason failureReason =
                SettingsMutationFailure.Reason.TRANSPORT_UNAVAILABLE;
        synchronized (SUBMIT_LOCK) {
            String rowKey = rowKeyOf(payload);
            String key = type + "/" + payload;
            String existing = PENDING_ROW.currentKey(rowKey);
            if (existing != null && existing.equals(key)) {
                // Idempotent re-tap is not a failed attempt.
                return false;
            }
            hadFailure = PENDING_ROW.hasFailure();
            PENDING_ROW.rememberChoice(rowKey, key);
            if (PENDING.size() >= MAX_OUTSTANDING) {
                failureReason = SettingsMutationFailure.Reason.BUSY;
                AgentDiagnostics.error(TAG, "mutation.submit", "outstanding-full", "key", key);
            } else {
                AgentDiagnostics.info(
                        TAG, "mutation.submit", "requested", "type", type, "key", key);
                final long requestId = AgentEvents.emit("settings", type, payload);
                if (requestId < 0L) {
                    AgentDiagnostics.error(TAG, "mutation.submit", "emit-failed", "type", type);
                } else {
                    AgentLog.debug(
                            TAG,
                            "submit: type="
                                    + type
                                    + " payload="
                                    + payload
                                    + " requestId="
                                    + requestId);
                    synchronized (PENDING) {
                        final long fenceToken = PENDING_ROW.begin(rowKey, key);
                        selectConflicts(type, payload, rowKey, fenceToken);
                        submittedMutation =
                                new Mutation(
                                        rowKey,
                                        key,
                                        requestId,
                                        fenceToken,
                                        clock.now() + ACK_TIMEOUT_MS);
                        PENDING.put(requestId, submittedMutation);
                        submitted = true;
                    }
                }
            }
            if (!submitted) {
                // The newest failed attempt owns a fresh token too: a late
                // ACK for an older submission cannot erase its error.
                long failedToken = PENDING_ROW.begin(rowKey, key);
                selectConflicts(type, payload, rowKey, failedToken);
                PENDING_ROW.complete(failedToken, true);
                notifyFailure(key, failureReason);
            }
        }
        if (hadFailure || !submitted) notifyTerminal();
        if (submitted) notifyPending();
        if (submittedMutation != null) {
            submittedMutation.ready = true;
            scheduleWorker();
        }
        return submitted;
    }

    /** True while this exact mutation identity is awaiting its result. */
    static boolean inFlight(String type, String payload) {
        String rowKey = rowKeyOf(payload);
        String key = type + "/" + payload;
        return key.equals(PENDING_ROW.currentKey(rowKey));
    }

    /** Latest radio input is presentation-only until its own acknowledgement completes. */
    static String pendingRadioValue(String field, String confirmed) {
        return PENDING_ROW.selectedValue(field, confirmed);
    }

    /** Reopen and timeout recovery query owner state without replaying a mutation. */
    static void readDesired(String type, String row) {
        synchronized (SUBMIT_LOCK) {
            if (PENDING_ROW.currentKey(row) != null || PENDING.size() >= MAX_OUTSTANDING) return;
            Long previous = LAST_READ.get(row);
            if (previous != null && clock.now() - previous < ACK_TIMEOUT_MS) return;
            LAST_READ.put(row, clock.now());
            try {
                JSONObject field = new JSONObject();
                if ("checkbox".equals(type)) {
                    field.put("kind", "enabled").put("agent", row);
                } else if ("group".equals(type)) {
                    if (!row.startsWith("groups/")) return;
                    field.put("kind", "group").put("group", row.substring("groups/".length()));
                } else if ("radio".equals(type)) {
                    field.put("kind", "startup");
                } else {
                    int separator = row.indexOf('/');
                    if (separator <= 0) return;
                    field.put("kind", "option")
                            .put("agent", row.substring(0, separator))
                            .put("key", row.substring(separator + 1));
                }
                long request = AgentEvents.requestDesired(field.toString());
                if (request <= 0) return;
                String key = type + "/" + row + ":";
                long token = PENDING_ROW.beginRead(row, key);
                Mutation mutation =
                        new Mutation(row, key, request, token, clock.now() + ACK_TIMEOUT_MS);
                mutation.ready = true;
                mutation.read = true;
                PENDING.put(request, mutation);
                scheduleWorker();
            } catch (Exception failure) {
                AgentDiagnostics.error(TAG, "desired.read", "failed");
            }
        }
    }

    private static String rowKeyOf(String payload) {
        int separator = payload.indexOf(':');
        return separator > 0 ? payload.substring(0, separator) : payload;
    }

    private static void scheduleWorker() {
        if (WORKER_SCHEDULED.compareAndSet(false, true)) {
            POLLER.execute(
                    new Runnable() {
                        @Override
                        public void run() {
                            sweep();
                        }
                    });
        }
    }

    /**
     * One polling tick over all live rows: ready acks are applied immediately, rows past their
     * monotonic deadline expire. Reschedules itself while any row stays live.
     */
    private static void sweep() {
        try {
            List<Mutation> snapshot;
            synchronized (PENDING) {
                snapshot = new ArrayList<>(PENDING.values());
            }
            for (Mutation mutation : snapshot) {
                if (!mutation.ready) continue;
                String ack = null;
                if (clock.now() < mutation.deadlineAt) {
                    try {
                        ack = ackTransport.poll(mutation.requestId);
                    } catch (Throwable failure) {
                        AgentDiagnostics.error(
                                TAG,
                                "mutation.ack",
                                "poll-failed",
                                "exception",
                                AgentDiagnostics.failureClass(failure));
                    }
                }
                if (ack == null && clock.now() < mutation.deadlineAt) {
                    continue;
                }
                // Remove exactly this request before handling its terminal receipt.
                synchronized (PENDING) {
                    if (PENDING.get(mutation.requestId) != mutation) continue;
                    PENDING.remove(mutation.requestId);
                }
                boolean applied = false;
                if (ack != null) {
                    AgentLog.debug(TAG, "saved receipt: key=" + mutation.key);
                    try {
                        applied = acceptSaved(mutation, ack);
                    } catch (Throwable failure) {
                        AgentDiagnostics.error(
                                TAG,
                                "mutation.ack",
                                "receipt-rejected",
                                "exception",
                                AgentDiagnostics.failureClass(failure));
                    } finally {
                        if (applied || PENDING_ROW.complete(mutation.fenceToken, true)) {
                            if (!applied && !mutation.read)
                                notifyFailure(
                                        mutation.key,
                                        SettingsMutationFailure.Reason.SNAPSHOT_REJECTED);
                            notifyTerminal();
                        }
                    }
                } else {
                    AgentDiagnostics.error(TAG, "mutation.ack", "timeout", "key", mutation.key);
                    if (PENDING_ROW.complete(mutation.fenceToken, true)) {
                        if (!mutation.read)
                            notifyFailure(
                                    mutation.key,
                                    SettingsMutationFailure.Reason.CONFIRMATION_TIMEOUT);
                        notifyTerminal();
                    }
                }
                AgentDiagnostics.info(
                        TAG,
                        "mutation.ack",
                        applied ? "saved" : ack != null ? "receipt-rejected" : "timeout",
                        "key",
                        mutation.key);
            }
        } finally {
            synchronized (PENDING) {
                if (!PENDING.isEmpty()) {
                    POLLER.schedule(
                            new Runnable() {
                                @Override
                                public void run() {
                                    sweep();
                                }
                            },
                            ACK_POLL_INTERVAL_MS,
                            TimeUnit.MILLISECONDS);
                } else {
                    WORKER_SCHEDULED.set(false);
                }
            }
        }
    }

    /** A durable receipt updates presentation only; A/D remain the runtime authority. */
    private static void selectConflicts(String type, String payload, String rowKey, long token) {
        if (!"checkbox".equals(type) || !payload.equals(rowKey + ":true")) return;
        AgentProfile profile = AgentProfileState.latest();
        AgentProfile.Entry entry = profile == null ? null : profile.entry(rowKey);
        if (entry != null) PENDING_ROW.selectConflictingChoices(token, entry.disables());
    }

    private static boolean acceptSaved(Mutation mutation, String document) throws Exception {
        JSONObject receipt = new JSONObject(document);
        if (receipt.getLong("requestId") != mutation.requestId) return false;
        long revision = receipt.getLong("userRevision");
        if (revision < 0) return false;
        String disposition = receipt.getString("disposition");
        if (!"saved".equals(disposition)
                && !"replayed".equals(disposition)
                && !"superseded".equals(disposition)) return false;
        JSONObject field = receipt.getJSONObject("field");
        String kind = field.getString("kind");
        String row;
        Object value = receipt.get("value");
        if ("enabled".equals(kind)) {
            row = field.getString("agent");
            if (!(value instanceof Boolean) || !mutation.key.startsWith("checkbox/")) return false;
        } else if ("group".equals(kind)) {
            row = "groups/" + field.getString("group");
            if (!(value instanceof Boolean) || !mutation.key.startsWith("group/")) return false;
            if (!mutation.read && !mutation.key.equals("group/" + row + ":" + value)) return false;
        } else if ("startup".equals(kind)) {
            row = "voboost-startup";
            if (!(value instanceof String) || !mutation.key.startsWith("radio/")) return false;
        } else if ("option".equals(kind)) {
            row = field.getString("agent") + "/" + field.getString("key");
            if (!(value instanceof String) || !mutation.key.startsWith("option/")) return false;
        } else return false;
        if (!mutation.rowKey.equals(row)) return false;
        synchronized (SUBMIT_LOCK) {
            boolean accepted = PENDING_ROW.saved(mutation.fenceToken, row, revision, value);
            if (accepted && !mutation.read) {
                if ("enabled".equals(kind) && Boolean.TRUE.equals(value)) {
                    AgentProfile profile = AgentProfileState.latest();
                    AgentProfile.Entry entry = profile == null ? null : profile.entry(row);
                    if (entry != null) {
                        PENDING_ROW.supersedeConflictingChoices(
                                mutation.fenceToken, revision, entry.disables());
                    }
                }
                LAST_READ.clear();
            }
            return accepted;
        }
    }

    /** Terminal-result repaint hook (the settings agent repaints the panel). */
    interface Listener {
        void onMutationTerminal();

        default void onMutationPending() {}
    }

    private static final java.util.concurrent.CopyOnWriteArrayList<Listener> LISTENERS =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    static void addTerminalListener(Listener listener) {
        if (listener != null) {
            LISTENERS.addIfAbsent(listener);
        }
    }

    static void removeTerminalListener(Listener listener) {
        LISTENERS.remove(listener);
    }

    private static void notifyFailure(String key, SettingsMutationFailure.Reason reason) {
        String language = ru.voboost.ui.SystemLanguage.current();
        ru.voboost.ui.Events.get()
                .emit(
                        "ui-qinggan",
                        "toast",
                        SettingsMutationFailure.message(language, key, reason));
    }

    private static void notifyTerminal() {
        for (Listener listener : LISTENERS) {
            try {
                listener.onMutationTerminal();
            } catch (Throwable failure) {
                AgentDiagnostics.error(
                        TAG,
                        "mutation.terminal",
                        "listener-failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        }
    }

    private static void notifyPending() {
        for (Listener listener : LISTENERS) {
            try {
                listener.onMutationPending();
            } catch (Throwable failure) {
                AgentDiagnostics.error(
                        TAG,
                        "mutation.pending",
                        "listener-failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        }
    }

    private static final java.util.concurrent.ScheduledExecutorService POLLER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(
                    new java.util.concurrent.ThreadFactory() {
                        @Override
                        public Thread newThread(Runnable runnable) {
                            Thread thread = new Thread(runnable, "voboost-settings-mutations");
                            thread.setDaemon(true);
                            return thread;
                        }
                    });
}
