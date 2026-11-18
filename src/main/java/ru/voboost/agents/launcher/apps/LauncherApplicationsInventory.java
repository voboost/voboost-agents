package ru.voboost.agents.launcher.apps;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

import ru.voboost.agents.AgentState;

/** Bounded, generation-owned launcher inventory pages transported by the daemon. */
public final class LauncherApplicationsInventory {
    public static final int MAX_ITEMS = 256;
    public static final int MAX_PAGES = 32;
    private static final int PAGE_BYTES = 3500;

    public interface Store {
        String read(String key);

        void write(String key, String value);
    }

    public static final Store NATIVE =
            new Store() {
                @Override
                public String read(String key) {
                    return AgentState.get("launcher", key);
                }

                @Override
                public void write(String key, String value) {
                    AgentState.set("launcher", key, value);
                }
            };

    public static final class Item {
        public final String identity, label, kind;
        public final String packageName;
        public final int userId;

        public Item(String identity, String label, String kind) {
            this(identity, label, kind, null, -1);
        }

        public Item(String identity, String label, String kind, String packageName, int userId) {
            if (identity == null
                    || !identity.matches("[A-Za-z0-9._~-]{1,192}")
                    || label == null
                    || label.trim().isEmpty()
                    || label.getBytes(StandardCharsets.UTF_8).length > 256
                    || !("installed".equals(kind)
                            || "original".equals(kind)
                            || "folder".equals(kind))) {
                throw new IllegalArgumentException("invalid-launcher-inventory-item");
            }
            this.identity = identity;
            this.label = label;
            this.kind = kind;
            if (packageName != null
                    && (!"original".equals(kind)
                            || userId < 0
                            || !packageName.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")))
                throw new IllegalArgumentException("invalid-original-binding");
            this.packageName = packageName;
            this.userId = userId;
        }

        JSONObject json() throws org.json.JSONException {
            JSONObject row =
                    new JSONObject()
                            .put("identity", identity)
                            .put("label", label)
                            .put("kind", kind);
            if (packageName != null) row.put("packageName", packageName).put("userId", userId);
            return row;
        }
    }

    public static final class Snapshot {
        public final String identity;
        public final long revision;
        public final List<Item> items;

        Snapshot(String identity, long revision, List<Item> items) {
            this.identity = identity;
            this.revision = revision;
            this.items = Collections.unmodifiableList(new ArrayList<Item>(items));
        }
    }

    private LauncherApplicationsInventory() {}

    /** Publisher revision is assigned by the authenticated daemon endpoint, never Java. */
    public static void publish(Store store, List<Item> items) {
        try {
            List<String> pages = pages(items);
            for (int index = 0; index < pages.size(); index++) {
                store.write("inventory-" + index, pages.get(index));
            }
        } catch (org.json.JSONException failure) {
            throw new IllegalArgumentException("invalid-launcher-inventory", failure);
        }
    }

    static List<String> pages(List<Item> items) throws org.json.JSONException {
        if (items == null || items.size() > MAX_ITEMS) {
            throw new IllegalArgumentException("launcher-inventory-too-large");
        }
        Set<String> seen = new HashSet<>();
        JSONArray all = new JSONArray();
        List<JSONArray> chunks = new ArrayList<>();
        JSONArray chunk = new JSONArray();
        for (Item item : items) {
            if (item == null || !seen.add(item.identity)) {
                throw new IllegalArgumentException("duplicate-launcher-inventory-identity");
            }
            JSONObject row = item.json();
            if (chunk.length() > 0
                    && (chunk.toString().getBytes(StandardCharsets.UTF_8).length
                                    + row.toString().getBytes(StandardCharsets.UTF_8).length)
                            > PAGE_BYTES) {
                chunks.add(chunk);
                chunk = new JSONArray();
            }
            chunk.put(row);
            all.put(row);
        }
        chunks.add(chunk);
        if (chunks.size() > MAX_PAGES)
            throw new IllegalArgumentException("launcher-inventory-too-large");
        String snapshot = digest(all.toString());
        List<String> result = new ArrayList<>();
        int totalBytes = 0;
        for (int index = 0; index < chunks.size(); index++) {
            result.add(
                    new JSONObject()
                            .put("schemaVersion", 1)
                            .put("snapshot", snapshot)
                            .put("page", index)
                            .put("pages", chunks.size())
                            .put("items", chunks.get(index))
                            .toString());
            totalBytes += result.get(index).getBytes(StandardCharsets.UTF_8).length;
            if (totalBytes > 64 * 1024)
                throw new IllegalArgumentException("launcher-inventory-too-large");
        }
        return result;
    }

    /** Must run on a worker: each state read is a bounded native request. */
    public static Snapshot read(Store store) {
        try {
            String before = store.read("inventory-index");
            if (before == null) return null;
            JSONObject index = new JSONObject(before);
            String snapshot = index.getString("snapshot");
            long revision = exactLong(index.opt("revision"));
            int pages = index.getInt("pages");
            if (index.getInt("schemaVersion") != 1
                    || !snapshot.matches("[a-f0-9]{64}")
                    || revision < 0
                    || pages < 1
                    || pages > MAX_PAGES) return null;
            List<Item> items = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (int page = 0; page < pages; page++) {
                String raw = store.read("inventory-" + page);
                if (raw == null || raw.getBytes(StandardCharsets.UTF_8).length > 4096) return null;
                JSONObject value = new JSONObject(raw);
                if (value.getInt("schemaVersion") != 1
                        || !snapshot.equals(value.getString("snapshot"))
                        || exactLong(value.opt("revision")) != revision
                        || value.getInt("page") != page
                        || value.getInt("pages") != pages) return null;
                JSONArray rows = value.getJSONArray("items");
                for (int position = 0; position < rows.length(); position++) {
                    JSONObject row = rows.getJSONObject(position);
                    Item item =
                            new Item(
                                    row.getString("identity"),
                                    row.getString("label"),
                                    row.getString("kind"),
                                    row.has("packageName") ? row.getString("packageName") : null,
                                    row.has("userId") ? row.getInt("userId") : -1);
                    if (!seen.add(item.identity) || items.size() >= MAX_ITEMS) return null;
                    items.add(item);
                }
            }
            if (!before.equals(store.read("inventory-index"))) return null;
            return new Snapshot(snapshot, revision, items);
        } catch (Exception malformed) {
            return null;
        }
    }

    private static long exactLong(Object value) {
        if (value instanceof Integer) return ((Integer) value).longValue();
        return value instanceof Long ? ((Long) value).longValue() : -1L;
    }

    static String digest(String value) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte part : digest)
                result.append(String.format(java.util.Locale.ROOT, "%02x", part & 255));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
