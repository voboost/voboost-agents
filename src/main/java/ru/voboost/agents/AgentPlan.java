package ru.voboost.agents;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

/** Strict parser for the complete per-process desired-agent document. */
public final class AgentPlan {
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_DOCUMENT_BYTES = 1024 * 1024;
    public static final int MAX_AGENT_CONFIG_BYTES = 64 * 1024;

    private static final Set<String> ROOT_FIELDS =
            new HashSet<>(
                    Arrays.asList(
                            "schemaVersion",
                            "generationId",
                            "catalogSha256",
                            "documentGeneration",
                            "runtimeFacts",
                            "uninstallCleanup",
                            "agents"));
    private static final Set<String> ENTRY_FIELDS =
            new HashSet<>(Arrays.asList("id", "enabled", "config"));

    private AgentPlan() {}

    public static AgentPlanUpdate parse(
            byte[] bytes,
            Set<String> registeredIds,
            String expectedGenerationId,
            String expectedCatalogSha256) {
        if (bytes == null) {
            return AgentPlanUpdate.invalid(null, "desired-document-read-failed");
        }
        String hash = sha256(bytes);
        if (bytes.length > MAX_DOCUMENT_BYTES) {
            return AgentPlanUpdate.invalid(hash, "desired-document-too-large");
        }

        final String raw;
        try {
            raw = decodeUtf8(bytes);
            AgentJsonValidator.validate(raw);
        } catch (Throwable failure) {
            return AgentPlanUpdate.invalid(hash, "invalid-desired-document");
        }

        try {
            JSONObject root = new JSONObject(raw);
            Set<String> rootFields = keys(root);
            boolean profileKeyPresent = rootFields.remove("profile");
            // The daemon serializes "profile": null for processes that do not
            // host the settings agent (serde Option::None keeps the key).
            // A JSON-null profile is semantically absent: treat it as no
            // projection so non-settings processes parse a valid plan.
            boolean hasProjection =
                    profileKeyPresent && !JSONObject.NULL.equals(root.opt("profile"));
            if (!rootFields.equals(ROOT_FIELDS)) {
                return AgentPlanUpdate.invalid(hash, "invalid-desired-document-fields");
            }
            Object schema = root.get("schemaVersion");
            if (!(schema instanceof Integer) || ((Integer) schema) != SCHEMA_VERSION) {
                return AgentPlanUpdate.invalid(hash, "unsupported-desired-document-schema");
            }
            Object generationId = root.get("generationId");
            Object catalogSha256 = root.get("catalogSha256");
            if (!(generationId instanceof String)
                    || !(catalogSha256 instanceof String)
                    || !generationId.equals(expectedGenerationId)
                    || !catalogSha256.equals(expectedCatalogSha256)) {
                return AgentPlanUpdate.invalid(hash, "resident-generation-mismatch");
            }
            Object docGenObj = root.get("documentGeneration");
            Long generation = exactLong(docGenObj);
            if (generation == null || generation < 0) {
                return AgentPlanUpdate.invalid(hash, "invalid-document-generation");
            }
            Object uninstallCleanupValue = root.get("uninstallCleanup");
            if (!(uninstallCleanupValue instanceof Boolean)) {
                return AgentPlanUpdate.invalid(hash, "invalid-uninstall-cleanup-flag");
            }
            boolean uninstallCleanup = (Boolean) uninstallCleanupValue;
            Object agentsValue = root.get("agents");
            if (!(agentsValue instanceof JSONArray)) {
                return AgentPlanUpdate.invalid(hash, "invalid-desired-agents");
            }

            JSONArray entries = (JSONArray) agentsValue;
            AgentRuntimeFacts runtimeFacts = parseRuntimeFacts(root.get("runtimeFacts"));
            if (runtimeFacts == null) {
                return AgentPlanUpdate.invalid(hash, "invalid-runtime-facts");
            }
            Map<String, AgentConfig> agents = new LinkedHashMap<>();
            for (int index = 0; index < entries.length(); index++) {
                Object entryValue = entries.get(index);
                if (!(entryValue instanceof JSONObject)) {
                    return AgentPlanUpdate.invalid(hash, "invalid-agent-entry");
                }
                JSONObject entry = (JSONObject) entryValue;
                Set<String> entryKeys = keys(entry);
                if (!entryKeys.equals(ENTRY_FIELDS)) {
                    return AgentPlanUpdate.invalid(hash, "invalid-agent-entry-fields");
                }
                Object idValue = entry.get("id");
                if (!(idValue instanceof String) || ((String) idValue).isEmpty()) {
                    return AgentPlanUpdate.invalid(hash, "invalid-agent-id");
                }
                String id = (String) idValue;
                if (registeredIds == null || !registeredIds.contains(id)) {
                    return AgentPlanUpdate.invalid(hash, "unknown-agent-id");
                }
                if (agents.containsKey(id)) {
                    return AgentPlanUpdate.invalid(hash, "duplicate-agent-id");
                }
                Object enabledValue = entry.get("enabled");
                if (!Boolean.TRUE.equals(enabledValue)) {
                    return AgentPlanUpdate.invalid(hash, "invalid-agent-enabled");
                }
                Object configValue = entry.get("config");
                if (!(configValue instanceof JSONObject)) {
                    return AgentPlanUpdate.invalid(hash, "invalid-agent-config");
                }
                JSONObject config = (JSONObject) configValue;
                int configSize = config.toString().getBytes(StandardCharsets.UTF_8).length;
                if (configSize > MAX_AGENT_CONFIG_BYTES) {
                    return AgentPlanUpdate.invalid(hash, "agent-config-too-large");
                }
                agents.put(id, new AgentConfig(config, true));
            }
            AgentProfile projection = null;
            if (hasProjection) {
                Object projValue = root.get("profile");
                projection = parseProjection(projValue, generation, raw);
                if (projection == null) {
                    return AgentPlanUpdate.invalid(hash, "invalid-settings-projection");
                }
            }
            boolean ownsSettings = agents.containsKey("settings");
            if (ownsSettings != hasProjection) {
                return AgentPlanUpdate.invalid(hash, "invalid-settings-projection-owner");
            }
            AgentPlanUpdate result =
                    new AgentPlanUpdate.ValidDesiredAgents(
                            generation,
                            (String) generationId,
                            (String) catalogSha256,
                            hash,
                            agents,
                            runtimeFacts,
                            projection,
                            uninstallCleanup);
            return result;
        } catch (Throwable failure) {
            return AgentPlanUpdate.invalid(hash, "invalid-desired-document");
        }
    }

    private static AgentRuntimeFacts parseRuntimeFacts(Object value) {
        if (!(value instanceof JSONObject)) {
            return null;
        }
        JSONObject source = (JSONObject) value;
        Set<String> expected = new HashSet<>();
        for (AgentRuntimeFacts.Axis axis : AgentRuntimeFacts.Axis.values()) {
            expected.add(axis.wireName());
        }
        Set<String> sourceKeys = keys(source);
        if (!sourceKeys.equals(expected)) {
            return null;
        }
        Map<AgentRuntimeFacts.Axis, AgentRuntimeFacts.Fact> facts =
                new EnumMap<>(AgentRuntimeFacts.Axis.class);
        for (AgentRuntimeFacts.Axis axis : AgentRuntimeFacts.Axis.values()) {
            Object raw = source.opt(axis.wireName());
            if (!(raw instanceof JSONObject)) {
                return null;
            }
            JSONObject fact = (JSONObject) raw;
            Set<String> fields = keys(fact);
            if (fields.equals(Collections.singleton("unknown"))) {
                Object reasonValue = fact.opt("unknown");
                if (!(reasonValue instanceof String)) {
                    return null;
                }
                AgentRuntimeFacts.UnknownReason reason =
                        AgentRuntimeFacts.UnknownReason.fromWireName((String) reasonValue);
                if (reason == null) {
                    return null;
                }
                facts.put(axis, AgentRuntimeFacts.Fact.unknown(reason));
            } else if (fields.equals(Collections.singleton("value"))) {
                Object known = fact.opt("value");
                if (!validRuntimeFact(axis, known)) {
                    return null;
                }
                facts.put(axis, AgentRuntimeFacts.Fact.known(known));
            } else {
                return null;
            }
        }
        return new AgentRuntimeFacts(facts);
    }

    private static boolean validRuntimeFact(AgentRuntimeFacts.Axis axis, Object value) {
        switch (axis) {
            case CHIP:
                return "8155".equals(value) || "nxp".equals(value);
            case VEHICLE:
                return "free".equals(value) || "dreamer".equals(value);
            case ANDROID:
                return value instanceof Integer
                        && (((Integer) value) == 9 || ((Integer) value) == 11);
            case POWERTRAIN:
                return "ev".equals(value) || "hybrid".equals(value);
            case MARKET:
                return "china".equals(value) || "global".equals(value);
            default:
                return false;
        }
    }

    /**
     * Strict projection parse: startup enum plus the complete
     * resident catalog surface. AgentProfile validates localized copy,
     * checkbox activation/conflicts and cataloged enum options/current values;
     * unknown control types and fields fail closed.
     */
    private static AgentProfile parseProjection(
            Object value, long documentGeneration, String documentIdentity) {
        try {
            if (!(value instanceof JSONObject)) {
                return null;
            }
            JSONObject projection = (JSONObject) value;
            Map<String, Boolean> enabledById = new LinkedHashMap<>();
            String startup = projection.optString("startup", null);
            if (!"none".equals(startup)
                    && !"hidden".equals(startup)
                    && !"interface".equals(startup)) {
                return null;
            }
            Object entriesValue = projection.get("entries");
            if (!(entriesValue instanceof JSONArray)) {
                return null;
            }
            JSONArray entries = (JSONArray) entriesValue;
            if (entries.length() > 256) {
                return null;
            }
            for (int i = 0; i < entries.length(); i++) {
                Object entryValue = entries.get(i);
                if (!(entryValue instanceof JSONObject)) {
                    return null;
                }
                JSONObject entry = (JSONObject) entryValue;
                Object idValue = entry.get("id");
                if (!(idValue instanceof String) || ((String) idValue).isEmpty()) {
                    return null;
                }
                if (enabledById.containsKey(idValue)) {
                    return null;
                }
                Object valuesValue = entry.get("values");
                if (!(valuesValue instanceof JSONObject)) {
                    return null;
                }
                Object enabled = ((JSONObject) valuesValue).get("enabled");
                if (!(enabled instanceof Boolean)) {
                    return null;
                }
                enabledById.put((String) idValue, (Boolean) enabled);
            }
            AgentProfile parsed =
                    AgentProfile.fromConfirmedSnapshot(
                            new JSONObject()
                                    .put("documentGeneration", documentGeneration)
                                    .put("profile", projection)
                                    .toString());
            AgentProfile result =
                    AgentProfile.withAuthority(parsed, documentGeneration, documentIdentity);
            return result;
        } catch (Throwable failure) {
            return null;
        }
    }

    private static Long exactLong(Object value) {
        if (value instanceof Integer) {
            return ((Integer) value).longValue();
        }
        if (value instanceof Long) {
            return (Long) value;
        }
        return null;
    }

    private static Set<String> keys(JSONObject value) {
        Set<String> result = new HashSet<>();
        Iterator<String> keys = value.keys();
        while (keys.hasNext()) result.add(keys.next());
        return result;
    }

    private static String decodeUtf8(byte[] bytes) throws CharacterCodingException {
        CharBuffer decoded =
                StandardCharsets.UTF_8
                        .newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes));
        return decoded.toString();
    }

    static String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] value = digest.digest(bytes);
            StringBuilder result = new StringBuilder(value.length * 2);
            for (byte item : value) result.append(String.format("%02x", item & 0xff));
            return result.toString();
        } catch (Throwable failure) {
            return null;
        }
    }
}
