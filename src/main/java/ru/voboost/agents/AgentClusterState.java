package ru.voboost.agents;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.json.JSONArray;
import org.json.JSONObject;

/** Authenticated target observations derived from the canonical root desired intent. */
public final class AgentClusterState {
    public interface Listener {
        void onSnapshot(Snapshot snapshot);
    }

    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Snapshot latest;
    private static Snapshot accepted;
    private static long publication;

    private AgentClusterState() {}

    public static final class Row {
        public final String id, state, reason;
        public final boolean enabled;
        public final Map<String, String> options;

        private Row(
                String id,
                boolean enabled,
                Map<String, String> options,
                String state,
                String reason) {
            this.id = id;
            this.enabled = enabled;
            this.options = Collections.unmodifiableMap(options);
            this.state = state;
            this.reason = reason;
        }
    }

    public static final class Snapshot {
        public final String catalogSha256,
                generationId,
                desiredSha256,
                bootId,
                daemonEpoch,
                deliveryState;
        public final long snapshotRevision, desiredRevision, observationRevision, publication;
        private final String identity;
        public final Map<String, Row> rows;

        private Snapshot(JSONObject root, Map<String, Row> rows, long publication, String identity)
                throws org.json.JSONException {
            snapshotRevision = number(root, "snapshotRevision");
            this.identity = identity;
            catalogSha256 = root.getString("catalogSha256");
            generationId = nullable(root, "generationId");
            desiredSha256 = root.getString("desiredSha256");
            bootId = nullable(root, "bootId");
            daemonEpoch = nullable(root, "daemonEpoch");
            deliveryState = text(root, "deliveryState");
            desiredRevision = number(root, "desiredRevision");
            observationRevision = number(root, "observationRevision");
            this.rows = Collections.unmodifiableMap(rows);
            this.publication = publication;
        }

        public Row row(String id) {
            return rows.get(id);
        }
    }

    public static Snapshot latest() {
        return latest;
    }

    /** Current catalog binding is mandatory before Settings can display target success. */
    public static boolean currentCatalog(Snapshot snapshot) {
        String catalog = AgentEntry.codeCatalogSha256();
        return snapshot != null && catalog != null && catalog.equals(snapshot.catalogSha256);
    }

    public static void subscribe(Listener listener) {
        if (listener != null) LISTENERS.addIfAbsent(listener);
    }

    public static void unsubscribe(Listener listener) {
        LISTENERS.remove(listener);
    }

    static synchronized void resetForTest() {
        latest = null;
        accepted = null;
        publication = 0;
    }

    /** Invalidates visible observations while retaining the anti-replay watermark. */
    public static void clear() {
        synchronized (AgentClusterState.class) {
            latest = null;
            ++publication;
        }
        AgentLog.info("settings", "snapshot-cleared");
        notifyListeners(null);
    }

    /** Fixed JNI entry for validated K frames. Invalid or stale input leaves the last snapshot intact. */
    public static boolean publishSnapshot(String document) {
        final Snapshot snapshot;
        synchronized (AgentClusterState.class) {
            snapshot = parse(document, publication + 1);
            if (snapshot == null) return false;
            Snapshot old = accepted;
            if (old != null && snapshot.snapshotRevision <= old.snapshotRevision) {
                if (snapshot.snapshotRevision != old.snapshotRevision
                        || !snapshot.identity.equals(old.identity)) return false;
                if (latest != null) return true;
            }
            if (old != null && old.catalogSha256.equals(snapshot.catalogSha256)) {
                if (snapshot.desiredRevision < old.desiredRevision
                        || (snapshot.desiredRevision == old.desiredRevision
                                && !snapshot.desiredSha256.equals(old.desiredSha256))) return false;
                if (snapshot.desiredRevision == old.desiredRevision
                        && same(old.generationId, snapshot.generationId)
                        && same(old.bootId, snapshot.bootId)
                        && same(old.daemonEpoch, snapshot.daemonEpoch)
                        && snapshot.observationRevision < old.observationRevision) return false;
            }
            latest = snapshot;
            accepted = snapshot;
            publication = snapshot.publication;
        }
        logAccepted(snapshot);
        notifyListeners(snapshot);
        return true;
    }

    private static void logAccepted(Snapshot snapshot) {
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-256")
                            .digest(snapshot.identity.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte value : hash) {
                hex.append(Character.forDigit((value >>> 4) & 15, 16));
                hex.append(Character.forDigit(value & 15, 16));
            }
            AgentLog.info(
                    "settings",
                    "snapshot-accepted snapshotRevision="
                            + snapshot.snapshotRevision
                            + " sha256="
                            + hex);
        } catch (Exception failure) {
            AgentLog.error("cluster-state", "snapshot diagnostic digest unavailable");
        }
    }

    private static void notifyListeners(Snapshot snapshot) {
        for (Listener listener : LISTENERS) {
            try {
                listener.onSnapshot(snapshot);
            } catch (Throwable failure) {
                AgentLog.error(
                        "cluster-state",
                        "projection listener failed: " + failure.getClass().getName());
            }
        }
    }

    private static Snapshot parse(String document, long serial) {
        if (document == null || document.length() > 1024 * 1024) return null;
        try {
            AgentJsonValidator.validate(document);
            JSONObject root = new JSONObject(document);
            if (!keys(root)
                            .equals(
                                    set(
                                            "schemaVersion",
                                            "domain",
                                            "snapshotRevision",
                                            "catalogSha256",
                                            "generationId",
                                            "desiredRevision",
                                            "desiredSha256",
                                            "observationRevision",
                                            "bootId",
                                            "daemonEpoch",
                                            "deliveryState",
                                            "agents"))
                    || number(root, "schemaVersion") != 1
                    || !"cluster".equals(text(root, "domain"))) return null;
            if (!digest(root.getString("catalogSha256"))
                    || !digest(root.getString("desiredSha256"))) return null;
            String generation = nullable(root, "generationId"),
                    boot = nullable(root, "bootId"),
                    epoch = nullable(root, "daemonEpoch");
            if ((generation != null && !digest(generation))
                    || (boot != null && !printable(boot, 128))
                    || (epoch != null && !digest(epoch))) return null;
            number(root, "snapshotRevision");
            number(root, "desiredRevision");
            long observation = number(root, "observationRevision");
            if (!set("idle", "pending", "setup-required", "unavailable", "failed")
                    .contains(text(root, "deliveryState"))) return null;
            JSONArray agents = root.getJSONArray("agents");
            if (agents.length() > 64) return null;
            Map<String, Row> rows = new LinkedHashMap<>();
            String prior = "";
            StringBuilder desired = new StringBuilder("[");
            for (int i = 0; i < agents.length(); ++i) {
                JSONObject a = agents.getJSONObject(i);
                if (!keys(a).equals(
                                set(
                                        "id", "targets", "enabled", "options", "state", "reason",
                                        "process"))) return null;
                String id = text(a, "id"), state = text(a, "state"), reason = text(a, "reason");
                if (!identifier(id, 96)
                        || id.compareTo(prior) <= 0
                        || !(a.get("enabled") instanceof Boolean)
                        || !printable(reason, 128)
                        || !set(
                                        "waiting-process",
                                        "injecting",
                                        "loaded",
                                        "waiting-ui",
                                        "applied",
                                        "restoring",
                                        "disabled",
                                        "failed",
                                        "quarantined",
                                        "reload-required")
                                .contains(state)) return null;
                prior = id;
                boolean enabled = a.getBoolean("enabled");
                JSONObject raw = a.getJSONObject("options");
                if (raw.length() > 16) return null;
                Map<String, String> options = new TreeMap<>();
                for (String key : keys(raw)) {
                    Object v = raw.get(key);
                    if (!identifier(key, 64)
                            || !(v instanceof String)
                            || !printable((String) v, 256)) return null;
                    options.put(key, (String) v);
                }
                Object process = a.get("process");
                if (process != JSONObject.NULL
                        && (!(process instanceof JSONObject)
                                || !validProcess((JSONObject) process))) return null;
                JSONArray targets = a.getJSONArray("targets");
                if (targets.length() == 0 || targets.length() > 64) return null;
                String priorTarget = "";
                boolean allApplied = true;
                for (int j = 0; j < targets.length(); ++j) {
                    JSONObject target = targets.getJSONObject(j);
                    if (!keys(target)
                                    .equals(
                                            set(
                                                    "id",
                                                    "targetProcess",
                                                    "state",
                                                    "reason",
                                                    "process"))
                            || !id.equals(text(target, "id"))) return null;
                    String name = text(target, "targetProcess");
                    String targetState = text(target, "state");
                    if (!set("gauge", "light", "point").contains(name)
                            || name.compareTo(priorTarget) <= 0
                            || !printable(text(target, "reason"), 128)
                            || !set(
                                            "waiting-process",
                                            "injecting",
                                            "loaded",
                                            "waiting-ui",
                                            "applied",
                                            "restoring",
                                            "disabled",
                                            "failed",
                                            "quarantined",
                                            "reload-required")
                                    .contains(targetState)) return null;
                    priorTarget = name;
                    Object targetProcess = target.get("process");
                    if (targetProcess != JSONObject.NULL
                            && (!(targetProcess instanceof JSONObject)
                                    || !validProcess((JSONObject) targetProcess))) return null;
                    if (targetProcess == JSONObject.NULL
                            && set(
                                            "injecting",
                                            "loaded",
                                            "waiting-ui",
                                            "applied",
                                            "restoring",
                                            "reload-required")
                                    .contains(targetState)) return null;
                    if (!"applied".equals(targetState) || targetProcess == JSONObject.NULL)
                        allApplied = false;
                    if (targets.length() == 1 && !sameJson(process, targetProcess)) return null;
                }
                if (targets.length() > 1 && process != JSONObject.NULL) return null;
                if ("applied".equals(state)
                        && (!"idle".equals(text(root, "deliveryState"))
                                || !enabled
                                || generation == null
                                || boot == null
                                || epoch == null
                                || observation == 0
                                || !allApplied)) return null;
                rows.put(id, new Row(id, enabled, options, state, reason));
                if (i > 0) desired.append(',');
                desired.append("{\"id\":")
                        .append(quote(id))
                        .append(",\"enabled\":")
                        .append(enabled)
                        .append(",\"options\":{");
                boolean first = true;
                for (Map.Entry<String, String> item : options.entrySet()) {
                    if (!first) desired.append(',');
                    first = false;
                    desired.append(quote(item.getKey())).append(':').append(quote(item.getValue()));
                }
                desired.append("}}");
            }
            desired.append("]\n");
            byte[] hash =
                    MessageDigest.getInstance("SHA-256")
                            .digest(desired.toString().getBytes(StandardCharsets.US_ASCII));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            if (!hex.toString().equals(root.getString("desiredSha256"))) return null;
            return new Snapshot(root, rows, serial, document);
        } catch (Throwable malformed) {
            return null;
        }
    }

    private static boolean sameJson(Object a, Object b) throws org.json.JSONException {
        if (a == JSONObject.NULL || b == JSONObject.NULL) return a == b;
        JSONObject left = (JSONObject) a, right = (JSONObject) b;
        if (!keys(left).equals(keys(right))) return false;
        for (String key : keys(left)) {
            Object l = left.get(key), r = right.get(key);
            if (l instanceof JSONObject && r instanceof JSONObject) {
                if (!sameJson(l, r)) return false;
            } else if (!l.equals(r)) return false;
        }
        return true;
    }

    private static boolean validProcess(JSONObject p) throws org.json.JSONException {
        Set<String> fields =
                set(
                        "pid",
                        "birthIdentity",
                        "executableSha256",
                        "endpointEpoch",
                        "lifecycleGeneration");
        Set<String> actual = keys(p);
        if (actual.contains("supervisor")) {
            fields.add("supervisor");
            JSONObject supervisor = p.getJSONObject("supervisor");
            if (!keys(supervisor).equals(set("nonce", "parentPid"))
                    || !digest(text(supervisor, "nonce"))
                    || number(supervisor, "parentPid") <= 1) return false;
        }
        if (!actual.equals(fields)) return false;
        return number(p, "pid") > 0
                && digest(text(p, "birthIdentity"))
                && digest(p.getString("executableSha256"))
                && digest(text(p, "endpointEpoch"))
                && number(p, "lifecycleGeneration") > 0;
    }

    private static long number(JSONObject object, String key) throws org.json.JSONException {
        Object value = object.get(key);
        if (!(value instanceof Integer) && !(value instanceof Long))
            throw new IllegalArgumentException("integer-required");
        long n = ((Number) value).longValue();
        if (n < 0 || n > 9007199254740991L)
            throw new IllegalArgumentException("integer-outside-bound");
        return n;
    }

    private static String text(JSONObject object, String key) throws org.json.JSONException {
        Object value = object.get(key);
        if (!(value instanceof String)) throw new IllegalArgumentException("string-required");
        return (String) value;
    }

    private static String nullable(JSONObject object, String key) throws org.json.JSONException {
        Object value = object.get(key);
        if (value == JSONObject.NULL) return null;
        if (!(value instanceof String)) throw new IllegalArgumentException("string-required");
        return (String) value;
    }

    private static boolean same(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static boolean digest(String s) {
        return s != null && s.matches("[0-9a-f]{64}");
    }

    private static boolean identifier(String s, int max) {
        return s != null && !s.isEmpty() && s.length() <= max && s.matches("[A-Za-z0-9_-]+");
    }

    private static boolean printable(String s, int max) {
        if (s == null || s.isEmpty() || s.length() > max) return false;
        for (int i = 0; i < s.length(); ++i)
            if (s.charAt(i) < 32 || s.charAt(i) > 126) return false;
        return true;
    }

    private static Set<String> keys(JSONObject value) {
        Set<String> keys = new HashSet<>();
        Iterator<String> it = value.keys();
        while (it.hasNext()) keys.add(it.next());
        return keys;
    }

    private static Set<String> set(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    private static String quote(String value) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < value.length(); ++i) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32 || c > 126)
                b.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
