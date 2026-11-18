package ru.voboost.agents.keyboard.ru;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable, JSON-free runtime projection of the authored Russian layout. */
public final class KeyboardRuLayoutDefinition {
    public static final class ObjectNode {
        private final Map<String, Object> values;

        public ObjectNode(Object... pairs) {
            if (pairs == null || (pairs.length & 1) != 0) {
                throw new IllegalArgumentException("keyboard-layout-pairs-invalid");
            }
            Map<String, Object> copy = new LinkedHashMap<>();
            for (int i = 0; i < pairs.length; i += 2) {
                if (!(pairs[i] instanceof String)
                        || copy.put((String) pairs[i], pairs[i + 1]) != null) {
                    throw new IllegalArgumentException("keyboard-layout-key-invalid");
                }
            }
            values = Collections.unmodifiableMap(copy);
        }

        public ObjectNode optJSONObject(String key) {
            Object value = values.get(key);
            return value instanceof ObjectNode ? (ObjectNode) value : null;
        }

        public ObjectNode getJSONObject(String key) {
            return optJSONObject(key);
        }

        public ArrayNode optJSONArray(String key) {
            Object value = values.get(key);
            return value instanceof ArrayNode ? (ArrayNode) value : null;
        }

        public ArrayNode getJSONArray(String key) {
            return optJSONArray(key);
        }

        public boolean has(String key) {
            return values.containsKey(key);
        }

        public boolean isNull(String key) {
            return !values.containsKey(key) || values.get(key) == null;
        }

        public Object opt(String key) {
            return values.get(key);
        }

        public Object get(String key) {
            if (!values.containsKey(key))
                throw new IllegalArgumentException("keyboard-layout-key-missing:" + key);
            return values.get(key);
        }

        public String optString(String key) {
            return optString(key, "");
        }

        public String getString(String key) {
            return optString(key, null);
        }

        public String optString(String key, String fallback) {
            Object value = values.get(key);
            return value instanceof String ? (String) value : fallback;
        }

        public int optInt(String key, int fallback) {
            Object value = values.get(key);
            return value instanceof Number ? ((Number) value).intValue() : fallback;
        }

        public int optInt(String key) {
            return optInt(key, 0);
        }

        public double optDouble(String key, double fallback) {
            Object value = values.get(key);
            return value instanceof Number ? ((Number) value).doubleValue() : fallback;
        }

        public double getDouble(String key) {
            return optDouble(key, Double.NaN);
        }

        public boolean optBoolean(String key, boolean fallback) {
            Object value = values.get(key);
            return value instanceof Boolean ? ((Boolean) value).booleanValue() : fallback;
        }
    }

    public static final class ArrayNode {
        private final List<ObjectNode> values;

        public ArrayNode(ObjectNode... values) {
            this.values = Collections.unmodifiableList(java.util.Arrays.asList(values.clone()));
        }

        public int length() {
            return values.size();
        }

        public ObjectNode optJSONObject(int index) {
            return index < 0 || index >= values.size() ? null : values.get(index);
        }

        public ObjectNode getJSONObject(int index) {
            return optJSONObject(index);
        }
    }

    private final ObjectNode root;

    public KeyboardRuLayoutDefinition(ObjectNode root) {
        if (root == null) throw new IllegalArgumentException("keyboard-layout-root-required");
        this.root = root;
    }

    public ObjectNode root() {
        return root;
    }
}
