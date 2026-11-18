package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link AgentConfig} — the per-agent config slice. Covers the opaque
 * key/type access and the loose string<->primitive coercion, which are the
 * testable parts of the agent runtime on a plain JVM (no Android deps).
 *
 * <p>Note: {@code AgentConfig.get} logs a parse failure through {@link ru.voboost.agents.AgentLog}, the
 * native agent log facade; the happy-path cases here never hit that path, so
 * no android.jar is needed at test runtime. Methods declare
 * {@code throws Exception} because the reference {@code org.json} (used at
 * test runtime) throws checked {@code JSONException}, unlike Android's
 * runtime variant.
 */
class ConfigTest {

    @Test
    void enabledReflectsTheConstructorFlag() {
        assertTrue(new AgentConfig(new JSONObject(), true).enabled());
        assertFalse(new AgentConfig(new JSONObject(), false).enabled());
    }

    @Test
    void nullJsonIsTreatedAsEmpty() {
        AgentConfig cfg = new AgentConfig(null, true);
        assertNull(cfg.get("missing", String.class));
        assertEquals("{}", cfg.raw());
    }

    @Test
    void getStringReturnsTheValue() throws Exception {
        AgentConfig cfg = new AgentConfig(new JSONObject().put("menuTitle", "Voboost"), true);
        assertEquals("Voboost", cfg.get("menuTitle", String.class));
    }

    @Test
    void absentKeyReturnsNull() {
        AgentConfig cfg = new AgentConfig(new JSONObject(), true);
        assertNull(cfg.get("nope", String.class));
    }

    @Test
    void getCoercesNumberToString() throws Exception {
        AgentConfig cfg = new AgentConfig(new JSONObject().put("count", 5), true);
        // The daemon may emit a JSON number where the agent expects a string;
        // AgentConfig coerces loosely.
        assertEquals("5", cfg.get("count", String.class));
    }

    @Test
    void getCoercesStringToInteger() throws Exception {
        AgentConfig cfg = new AgentConfig(new JSONObject().put("seq", "7"), true);
        assertEquals(Integer.valueOf(7), cfg.get("seq", Integer.class));
    }

    @Test
    void getCoercesStringToBoolean() throws Exception {
        AgentConfig cfg = new AgentConfig(new JSONObject().put("enabled", "true"), true);
        assertEquals(Boolean.TRUE, cfg.get("enabled", Boolean.class));
    }
}
