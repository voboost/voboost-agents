package ru.voboost.agents;

import org.json.JSONObject;

/**
 * Per-agent config slice. The daemon (plan.rs config_for_process) writes
 * `{"agents":[{"id","config":{...}}]}`; each agent receives only its own
 * `config` object. There are no shared process settings in the desired-state
 * document.
 */
public final class AgentConfig {
    private static final String TAG = "voboost-config";
    private final JSONObject cfg;
    private final boolean enabled;

    public AgentConfig(JSONObject cfg, boolean enabled) {
        this.cfg = copy(cfg);
        this.enabled = enabled;
    }

    /** An agent in the desired-state document is enabled by presence. */
    public boolean enabled() {
        return enabled;
    }

    /** Per-agent parameter, or null if absent. */
    @SuppressWarnings("unchecked")
    public <T> T get(String key, Class<T> type) {
        if (!cfg.has(key)) return null;
        try {
            Object v = cfg.get(key);
            if (v == null || type.isInstance(v)) return (T) v;
            // Coerce string<->primitive loosely.
            if (type == String.class) return (T) String.valueOf(v);
            if (type == Integer.class) return (T) Integer.valueOf(String.valueOf(v));
            if (type == Boolean.class) return (T) Boolean.valueOf(String.valueOf(v));
            return (T) v;
        } catch (Throwable t) {
            AgentLog.error(TAG, "get " + key + " failed: " + t);
            return null;
        }
    }

    public String raw() {
        return cfg.toString();
    }

    JSONObject jsonCopy() {
        return copy(cfg);
    }

    private static JSONObject copy(JSONObject value) {
        if (value == null) return new JSONObject();
        try {
            return new JSONObject(value.toString());
        } catch (Throwable failure) {
            throw new IllegalArgumentException("AgentConfig must be serializable JSON", failure);
        }
    }
}
