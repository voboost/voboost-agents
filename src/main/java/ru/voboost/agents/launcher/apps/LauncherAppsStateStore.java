package ru.voboost.agents.launcher.apps;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import ru.voboost.agents.*;

/** Process-private durable ownership for tokens added to native Launcher order storage. */
public final class LauncherAppsStateStore {
    private static final String SCHEMA_KEY = "schemaVersion";
    private static final String SCHEMA_VERSION = "1";

    /**
     * Durable pending screen mutation recorded before any OEM order write so
     * a process death between the two commits can be recovered on the next
     * start instead of silently losing/claiming token ownership.
     */
    public static final class PendingMutation {
        private final String previousOrder;
        private final Set<String> previousOwned;
        private final String nextOrder;
        private final boolean ownershipCommitted;
        private final LauncherAppsFullOrder previousFullOrder;
        private final LauncherAppsFullOrder nextFullOrder;

        PendingMutation(
                String previousOrder,
                Set<String> previousOwned,
                String nextOrder,
                boolean ownershipCommitted,
                LauncherAppsFullOrder previousFullOrder,
                LauncherAppsFullOrder nextFullOrder) {
            this.previousOrder = previousOrder;
            this.previousOwned = previousOwned;
            this.nextOrder = nextOrder;
            this.ownershipCommitted = ownershipCommitted;
            this.previousFullOrder = previousFullOrder;
            this.nextFullOrder = nextFullOrder;
        }

        public LauncherAppsFullOrder previousFullOrder() {
            return previousFullOrder;
        }

        public LauncherAppsFullOrder nextFullOrder() {
            return nextFullOrder;
        }

        public String previousOrder() {
            return previousOrder;
        }

        public Set<String> previousOwned() {
            return previousOwned;
        }

        public String nextOrder() {
            return nextOrder;
        }

        public boolean ownershipCommitted() {
            return ownershipCommitted;
        }

        public boolean orderChanged() {
            return !(previousOrder == null ? nextOrder == null : previousOrder.equals(nextOrder));
        }
    }

    private final LauncherAppsStateBackend backend;

    public LauncherAppsStateStore(LauncherAppsStateBackend backend) {
        if (backend == null) throw new IllegalArgumentException("state-backend-required");
        this.backend = backend;
        String schema = backend.get(SCHEMA_KEY);
        if (schema != null && !SCHEMA_VERSION.equals(schema)) {
            throw new IllegalStateException("unsupported-launcher-state-schema");
        }
    }

    public void recordPendingMutation(
            LauncherAppsBucketKey bucket,
            String previousOrder,
            Set<String> previousOwned,
            String nextOrder) {
        recordPendingMutation(bucket, previousOrder, previousOwned, nextOrder, null, null);
    }

    public void recordPendingMutation(
            LauncherAppsBucketKey bucket,
            String previousOrder,
            Set<String> previousOwned,
            String nextOrder,
            LauncherAppsFullOrder previousFullOrder,
            LauncherAppsFullOrder nextFullOrder) {
        if ((previousFullOrder == null) != (nextFullOrder == null)) {
            throw new IllegalArgumentException("full-order-pair-required");
        }
        if (bucket == null || previousOwned == null) {
            throw new IllegalArgumentException("pending-mutation-input-required");
        }
        JSONObject record = new JSONObject();
        try {
            record.put("previousOrder", previousOrder);
            record.put("previousOwned", new JSONArray(previousOwned));
            record.put("nextOrder", nextOrder);
            record.put("phase", "order");
            putFullOrders(record, previousFullOrder, nextFullOrder);
        } catch (JSONException failure) {
            throw new IllegalStateException("pending-mutation-encode-failed", failure);
        }
        Map<String, String> values = new HashMap<>();
        values.put(SCHEMA_KEY, SCHEMA_VERSION);
        values.put(pendingKey(bucket), record.toString());
        commit(values, Collections.<String>emptySet());
    }

    /** Marks the ownership leg of the pending mutation as durably complete. */
    public void markPendingOwnershipCommitted(LauncherAppsBucketKey bucket) {
        PendingMutation pending = pendingMutation(bucket);
        if (pending == null) {
            throw new IllegalStateException("pending-mutation-not-recorded");
        }
        JSONObject record = new JSONObject();
        try {
            record.put("previousOrder", pending.previousOrder());
            record.put("previousOwned", new JSONArray(pending.previousOwned()));
            record.put("nextOrder", pending.nextOrder());
            record.put("phase", "ownership");
            putFullOrders(record, pending.previousFullOrder(), pending.nextFullOrder());
        } catch (JSONException failure) {
            throw new IllegalStateException("pending-mutation-encode-failed", failure);
        }
        Map<String, String> values = new HashMap<>();
        values.put(pendingKey(bucket), record.toString());
        if (pending.nextFullOrder() != null) {
            values.put(
                    key("fullOrder", bucket),
                    new JSONArray(pending.nextFullOrder().tokens()).toString());
        }
        commit(values, Collections.<String>emptySet());
    }

    public PendingMutation pendingMutation(LauncherAppsBucketKey bucket) {
        String raw = backend.get(pendingKey(bucket));
        if (raw == null) return null;
        try {
            JSONObject record = new JSONObject(raw);
            if (!record.has("phase")) throw new IllegalStateException("invalid-pending-mutation");
            String phase = record.getString("phase");
            if (!"order".equals(phase) && !"ownership".equals(phase)) {
                throw new IllegalStateException("invalid-pending-mutation");
            }
            Set<String> previousOwned = new LinkedHashSet<>();
            JSONArray owned = record.getJSONArray("previousOwned");
            for (int index = 0; index < owned.length(); index++) {
                String token = owned.getString(index);
                if (token == null || token.isEmpty()) {
                    throw new IllegalStateException("invalid-pending-mutation");
                }
                if (!previousOwned.add(token)) {
                    throw new IllegalStateException("invalid-pending-mutation");
                }
            }
            if (record.has("previousFullOrder") != record.has("nextFullOrder")) {
                throw new IllegalStateException("invalid-pending-mutation");
            }
            return new PendingMutation(
                    record.has("previousOrder") && !record.isNull("previousOrder")
                            ? record.getString("previousOrder")
                            : null,
                    Collections.unmodifiableSet(previousOwned),
                    record.has("nextOrder") && !record.isNull("nextOrder")
                            ? record.getString("nextOrder")
                            : null,
                    "ownership".equals(phase),
                    readFullOrder(record, "previousFullOrder"),
                    readFullOrder(record, "nextFullOrder"));
        } catch (IllegalStateException failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("invalid-pending-mutation", failure);
        }
    }

    private static void putFullOrders(
            JSONObject record, LauncherAppsFullOrder previous, LauncherAppsFullOrder next)
            throws JSONException {
        if (previous != null) record.put("previousFullOrder", new JSONArray(previous.tokens()));
        if (next != null) record.put("nextFullOrder", new JSONArray(next.tokens()));
    }

    private static LauncherAppsFullOrder readFullOrder(JSONObject record, String name)
            throws JSONException {
        if (!record.has(name)) return null;
        JSONArray values = record.getJSONArray(name);
        java.util.List<String> tokens = new java.util.ArrayList<>();
        for (int index = 0; index < values.length(); index++) {
            Object token = values.get(index);
            if (!(token instanceof String))
                throw new IllegalStateException("invalid-full-order-state");
            tokens.add((String) token);
        }
        return new LauncherAppsFullOrder(tokens);
    }

    public void clearPendingMutation(LauncherAppsBucketKey bucket) {
        Set<String> removals = new LinkedHashSet<>();
        removals.add(pendingKey(bucket));
        commit(Collections.<String, String>emptyMap(), removals);
    }

    public Set<String> pendingBuckets() {
        Set<String> result = new LinkedHashSet<>();
        for (String stateKey : backend.keys()) {
            if (stateKey.equals(SCHEMA_KEY) || !stateKey.startsWith("pending.")) continue;
            if (parsePendingKey(stateKey) != null) result.add(stateKey);
        }
        return result;
    }

    public LauncherAppsBucketKey pendingBucket(String pendingKey) {
        return parsePendingKey(pendingKey);
    }

    private static LauncherAppsBucketKey parsePendingKey(String stateKey) {
        // pending.<account-b64>.<preference-b64>.<screenId>: Base64url segments
        // cannot contain '.' so the screen id is everything after the last dot.
        int firstDot = stateKey.indexOf('.');
        int lastDot = stateKey.lastIndexOf('.');
        if (firstDot < 0 || lastDot <= firstDot) return null;
        int secondDot = stateKey.indexOf('.', firstDot + 1);
        if (secondDot < 0 || secondDot >= lastDot) return null;
        try {
            String accountId = decode(stateKey.substring(firstDot + 1, secondDot));
            String preferenceKey = decode(stateKey.substring(secondDot + 1, lastDot));
            int screenId = Integer.parseInt(stateKey.substring(lastDot + 1));
            return new LauncherAppsBucketKey(accountId, preferenceKey, screenId);
        } catch (Throwable invalid) {
            return null;
        }
    }

    private static String decode(String encoded) {
        String padded = encoded;
        int pad = (4 - padded.length() % 4) % 4;
        for (int i = 0; i < pad; i++) padded += "=";
        return new String(java.util.Base64.getUrlDecoder().decode(padded), StandardCharsets.UTF_8);
    }

    private static String pendingKey(LauncherAppsBucketKey bucket) {
        if (bucket == null) throw new IllegalArgumentException("bucket-required");
        return "pending."
                + encode(bucket.accountId())
                + "."
                + encode(bucket.preferenceKey())
                + "."
                + bucket.screenId();
    }

    public Set<String> ownedTokens(LauncherAppsBucketKey bucket) {
        String raw = backend.get(key("owned", bucket));
        if (raw == null) return Collections.emptySet();
        try {
            JSONArray values = new JSONArray(raw);
            Set<String> result = new LinkedHashSet<>();
            for (int index = 0; index < values.length(); index++) {
                Object value = values.get(index);
                if (!(value instanceof String) || ((String) value).isEmpty()) {
                    throw new IllegalStateException("invalid-owned-token-state");
                }
                if (!result.add((String) value)) {
                    throw new IllegalStateException("duplicate-owned-token-state");
                }
            }
            return Collections.unmodifiableSet(result);
        } catch (IllegalStateException failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("invalid-owned-token-state", failure);
        }
    }

    public void replaceOwnedTokens(LauncherAppsBucketKey bucket, Set<String> ownedTokens) {
        if (ownedTokens == null) throw new IllegalArgumentException("owned-tokens-required");
        String ownershipKey = key("owned", bucket);
        if (ownedTokens.isEmpty()) {
            Set<String> removals = new LinkedHashSet<>();
            removals.add(ownershipKey);
            Set<String> remaining = new LinkedHashSet<>(backend.keys());
            remaining.remove(ownershipKey);
            remaining.remove(SCHEMA_KEY);
            if (remaining.isEmpty()) removals.add(SCHEMA_KEY);
            commit(Collections.<String, String>emptyMap(), removals);
            return;
        }
        JSONArray encoded = new JSONArray();
        for (String token : ownedTokens) {
            LauncherAppsOrder.of(Collections.singletonList(token));
            encoded.put(token);
        }
        Map<String, String> values = new HashMap<>();
        values.put(SCHEMA_KEY, SCHEMA_VERSION);
        values.put(ownershipKey, encoded.toString());
        commit(values, Collections.<String>emptySet());
    }

    /** Stores recovery order separately from the canonical visibility intent. */
    public void replaceFullOrder(LauncherAppsBucketKey bucket, LauncherAppsFullOrder order) {
        if (order == null) throw new IllegalArgumentException("full-order-required");
        Map<String, String> values = new HashMap<>();
        values.put(SCHEMA_KEY, SCHEMA_VERSION);
        values.put(key("fullOrder", bucket), new JSONArray(order.tokens()).toString());
        commit(values, Collections.<String>emptySet());
    }

    public LauncherAppsFullOrder fullOrder(LauncherAppsBucketKey bucket) {
        String raw = backend.get(key("fullOrder", bucket));
        if (raw == null) return null;
        try {
            JSONArray encoded = new JSONArray(raw);
            java.util.List<String> tokens = new java.util.ArrayList<>();
            for (int index = 0; index < encoded.length(); index++) {
                Object token = encoded.get(index);
                if (!(token instanceof String)) {
                    throw new IllegalStateException("invalid-full-order-state");
                }
                tokens.add((String) token);
            }
            return new LauncherAppsFullOrder(tokens);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            throw new IllegalStateException("invalid-full-order-state", failure);
        }
    }

    /** Called only after original visibility/order restoration has been verified. */
    public void clearFullOrder(LauncherAppsBucketKey bucket) {
        Set<String> removals = new LinkedHashSet<>();
        removals.add(key("fullOrder", bucket));
        Set<String> remaining = new LinkedHashSet<>(backend.keys());
        remaining.removeAll(removals);
        remaining.remove(SCHEMA_KEY);
        if (remaining.isEmpty()) removals.add(SCHEMA_KEY);
        commit(Collections.<String, String>emptyMap(), removals);
    }

    public boolean empty() {
        return backend.keys().isEmpty();
    }

    public void deleteBackingStoreIfEmpty() {
        if (!empty()) return;
        if (!backend.deleteStore()) {
            throw new IllegalStateException("launcher-state-delete-failed");
        }
    }

    private void commit(Map<String, String> values, Set<String> removals) {
        if (!backend.update(values, removals)) {
            throw new IllegalStateException("launcher-state-commit-failed");
        }
    }

    private static String key(String prefix, LauncherAppsBucketKey bucket) {
        if (bucket == null) throw new IllegalArgumentException("bucket-required");
        return prefix
                + "."
                + encode(bucket.accountId())
                + "."
                + encode(bucket.preferenceKey())
                + "."
                + bucket.screenId();
    }

    private static String encode(String value) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
