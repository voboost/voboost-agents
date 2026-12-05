package ru.voboost.agents.settings;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pending-mutation fences keyed by row (card 04 pending model, review-tail A2): each row (agent id
 * or option id — the config key of the mutation payload) fences independently, so a slow ack on one
 * row never blocks a different row's edit.
 *
 * <p>Every {@link #begin} mints a fresh per-row fence token; a terminal ({@link #complete})
 * completes a row's fence only by matching its own token, so the A→B→A rule holds per row: a late
 * terminal of a superseded submission on the same row never clears the fence of the row's newer
 * submission, and a terminal of another row never touches this row at all.
 */
final class SettingsPendingCheckbox {
    private static final class RowFence {
        String key;
        long token;
        boolean read;
    }

    private final Map<String, RowFence> rows = new HashMap<>();
    private final Map<String, Boolean> choices = new HashMap<>();
    private final Map<String, Long> choiceTokens = new HashMap<>();
    private final Map<String, String> savedValues = new HashMap<>();
    private final Map<String, Long> savedRevisions = new HashMap<>();
    private final java.util.Set<String> dirtyRows = new java.util.HashSet<>();
    private final Map<String, Long> observedRevisions = new HashMap<>();
    private final java.util.Set<String> successfulRows = new java.util.HashSet<>();
    private final Map<Long, String> tokenToRow = new HashMap<>();
    private long nextToken;
    private long revision;
    private final java.util.Set<String> failedRows = new java.util.HashSet<>();

    /**
     * Fences the row for this submission; returns the minted fence token the terminal poller passes
     * back to {@link #complete}.
     */
    synchronized long begin(String rowKey, String key) {
        revision++;
        rememberChoice(rowKey, key);
        successfulRows.remove(rowKey);
        observedRevisions.remove(rowKey);
        failedRows.remove(rowKey);
        RowFence fence = rows.get(rowKey);
        if (fence == null) {
            fence = new RowFence();
            rows.put(rowKey, fence);
        }
        fence.key = key;
        fence.read = false;
        fence.token = ++nextToken;
        choiceTokens.put(rowKey, fence.token);
        tokenToRow.put(fence.token, rowKey);
        return fence.token;
    }

    /**
     * Single-identity convenience (reflection fixtures and JVM tests): the mutation identity
     * doubles as the row key, which is the same-key A→B→A surface the night review pinned.
     */
    synchronized long begin(String key) {
        return begin(key, key);
    }

    synchronized long beginRead(String rowKey, String key) {
        RowFence fence = new RowFence();
        fence.key = key;
        fence.read = true;
        fence.token = ++nextToken;
        rows.put(rowKey, fence);
        tokenToRow.put(fence.token, rowKey);
        return fence.token;
    }

    /**
     * Terminal of one submission's own fence token. Returns true when this call cleared the row's
     * fence (the token was live); false when the terminal belonged to an already-superseded
     * generation or another row — the row stays fenced.
     */
    synchronized boolean complete(long token) {
        return complete(token, false);
    }

    synchronized boolean complete(long token, boolean failed) {
        return complete(token, failed, null);
    }

    synchronized boolean complete(
            long token, boolean failed, ru.voboost.agents.AgentProfile projection) {
        String rowKey = tokenToRow.remove(token);
        if (rowKey == null) {
            return false;
        }
        RowFence fence = rows.get(rowKey);
        if (fence == null || fence.token != token) {
            return false;
        }
        rows.remove(rowKey);
        revision++;
        if (fence.read && failed) return true;
        if (failed) {
            failedRows.add(rowKey);
            if (fence.key.startsWith("radio/")) {
                savedValues.remove(rowKey);
                dirtyRows.remove(rowKey);
            }
        } else {
            failedRows.remove(rowKey);
            if (choices.containsKey(rowKey)) successfulRows.add(rowKey);
            if (projection != null && projection.entry(rowKey) != null) {
                observeSuccess(rowKey, projection.enabled(rowKey), projection.desiredRevision());
            }
        }
        return true;
    }

    synchronized boolean failed(String rowKey) {
        return failedRows.contains(rowKey);
    }

    synchronized boolean hasFailure() {
        return !failedRows.isEmpty();
    }

    /** User intent survives transport and runtime failures independently of the busy fence. */
    synchronized boolean choice(String rowKey, boolean confirmed) {
        Boolean choice = choices.get(rowKey);
        return choice == null ? confirmed : choice;
    }

    /** A successful selection yields to newer confirmed revisions after it is observed. */
    synchronized boolean choice(String rowKey, boolean confirmed, long desiredRevision) {
        Boolean choice = choices.get(rowKey);
        if (choice == null) return confirmed;
        if (savedRevisions.containsKey(rowKey)) return choice;
        Long observed = observedRevisions.get(rowKey);
        if (observed != null) return desiredRevision > observed ? confirmed : choice;
        if (successfulRows.contains(rowKey) && choice == confirmed) {
            observedRevisions.put(rowKey, desiredRevision);
            revision++;
        }
        return choice;
    }

    synchronized void observeSuccess(String rowKey, boolean confirmed, long desiredRevision) {
        Boolean choice = choices.get(rowKey);
        if (successfulRows.contains(rowKey) && choice != null && choice == confirmed) {
            Long observed = observedRevisions.get(rowKey);
            if (observed == null || desiredRevision < observed) {
                observedRevisions.put(rowKey, desiredRevision);
                revision++;
            }
        }
    }

    synchronized void rememberChoice(String rowKey, String key) {
        int separator = key.indexOf('/');
        String prefix = separator < 0 ? "" : key.substring(0, separator + 1) + rowKey + ":";
        if (!prefix.isEmpty() && key.startsWith(prefix)) {
            dirtyRows.add(rowKey);
            String value = key.substring(prefix.length());
            String type = key.substring(0, separator);
            if (("checkbox".equals(type) || "group".equals(type))
                    && ("true".equals(value) || "false".equals(value))) {
                Boolean choice = Boolean.valueOf(value);
                if (!choice.equals(choices.put(rowKey, choice))) revision++;
            }
            if (!value.equals(savedValues.put(rowKey, value))) revision++;
        }
    }

    /** Saved owner state is independent of the applied snapshot revision domain. */
    synchronized boolean saved(long token, String rowKey, long userRevision, Object value) {
        RowFence fence = rows.get(rowKey);
        if (fence == null || fence.token != token) return false;
        // Owner reads recover delivery, but a different owner value cannot cancel unsaved input.
        if (fence.read
                && dirtyRows.contains(rowKey)
                && !String.valueOf(value).equals(savedValues.get(rowKey))) {
            return complete(token, true);
        }
        Long previous = savedRevisions.get(rowKey);
        if (previous != null && userRevision < previous) return false;
        savedRevisions.put(rowKey, userRevision);
        dirtyRows.remove(rowKey);
        savedValues.put(rowKey, String.valueOf(value));
        if (value instanceof Boolean) choices.put(rowKey, (Boolean) value);
        revision++;
        return complete(token, false);
    }

    /** A new exclusive selection immediately replaces older local conflicting choices. */
    synchronized void selectConflictingChoices(long token, List<String> conflicts) {
        for (String rowKey : conflicts) {
            Long previous = choiceTokens.get(rowKey);
            if (previous != null && previous > token) continue;
            RowFence fence = rows.remove(rowKey);
            if (fence != null) tokenToRow.remove(fence.token);
            choices.put(rowKey, false);
            choiceTokens.put(rowKey, token);
            savedValues.put(rowKey, "false");
            dirtyRows.add(rowKey);
            successfulRows.remove(rowKey);
            observedRevisions.remove(rowKey);
            failedRows.remove(rowKey);
            revision++;
        }
    }

    /** A saved catalog alternative replaces only conflicting choices older than its submission. */
    synchronized void supersedeConflictingChoices(
            long savedToken, long userRevision, List<String> conflicts) {
        for (String rowKey : conflicts) {
            Long choiceToken = choiceTokens.get(rowKey);
            Long savedRevision = savedRevisions.get(rowKey);
            if ((choiceToken != null && choiceToken > savedToken)
                    || (savedRevision != null && savedRevision > userRevision)) continue;
            RowFence fence = rows.remove(rowKey);
            if (fence != null) tokenToRow.remove(fence.token);
            choices.put(rowKey, false);
            choiceTokens.put(rowKey, savedToken);
            savedValues.put(rowKey, "false");
            dirtyRows.remove(rowKey);
            successfulRows.remove(rowKey);
            observedRevisions.remove(rowKey);
            failedRows.remove(rowKey);
            // An older read/receipt cannot resurrect state from before this atomic owner save.
            savedRevisions.put(rowKey, userRevision);
            revision++;
        }
    }

    synchronized String selectedValue(String rowKey, String confirmed) {
        String value = savedValues.get(rowKey);
        return value == null ? confirmed : value;
    }

    synchronized void clearChoicesForTest() {
        if (!choices.isEmpty()) revision++;
        choices.clear();
        choiceTokens.clear();
        savedValues.clear();
        savedRevisions.clear();
        dirtyRows.clear();
        successfulRows.clear();
        observedRevisions.clear();
    }

    synchronized void clearFailures() {
        if (!failedRows.isEmpty()) revision++;
        failedRows.clear();
    }

    synchronized long revision() {
        return revision;
    }

    /** The identity string this row is currently fenced with, or null. */
    synchronized String currentKey(String rowKey) {
        RowFence fence = rows.get(rowKey);
        return fence == null || fence.read ? null : fence.key;
    }

    /** The identity of the row keyed by identity itself (convenience). */
    synchronized String currentKey() {
        return currentKeyForIdentityScan();
    }

    private String currentKeyForIdentityScan() {
        // The single-identity surface: the newest live fence overall. Used
        // only by the reflection fixtures that fence through begin(String).
        String newest = null;
        long newestToken = -1;
        for (RowFence fence : rows.values()) {
            if (fence.token > newestToken) {
                newestToken = fence.token;
                newest = fence.key;
            }
        }
        return newest;
    }
}
