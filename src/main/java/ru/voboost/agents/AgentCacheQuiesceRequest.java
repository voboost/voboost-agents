package ru.voboost.agents;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

import org.json.JSONObject;

/** Closed maintenance command. Transport PID/starttime/endpoint are checked by the native owner. */
final class AgentCacheQuiesceRequest {
    final String generationId, catalogSha256;
    final long documentGeneration;

    private AgentCacheQuiesceRequest(
            String generationId, String catalogSha256, long documentGeneration) {
        this.generationId = generationId;
        this.catalogSha256 = catalogSha256;
        this.documentGeneration = documentGeneration;
    }

    static AgentCacheQuiesceRequest parse(String raw) throws org.json.JSONException {
        if (raw == null || raw.length() > 1024)
            throw new IllegalArgumentException("cache-command-size");
        AgentJsonValidator.validate(raw);
        JSONObject object = new JSONObject(raw);
        Set<String> actual = new HashSet<>();
        Iterator<String> iterator = object.keys();
        while (iterator.hasNext()) actual.add(iterator.next());
        if (!actual.equals(
                new HashSet<>(
                        Arrays.asList(
                                "schemaVersion",
                                "operation",
                                "requestId",
                                "generationId",
                                "catalogSha256",
                                "documentGeneration"))))
            throw new IllegalArgumentException("cache-command-fields");
        if (exactLong(object.get("schemaVersion")) != 1L
                || !"launcher-cache-quiesce".equals(object.get("operation")))
            throw new IllegalArgumentException("cache-command-operation");
        hash(object.get("requestId"));
        String generation = hash(object.get("generationId")),
                catalog = hash(object.get("catalogSha256"));
        long document = exactLong(object.get("documentGeneration"));
        if (document < 0) throw new IllegalArgumentException("cache-command-generation");
        return new AgentCacheQuiesceRequest(generation, catalog, document);
    }

    boolean matchesCode(String generation, String catalog) {
        return generationId.equals(generation) && catalogSha256.equals(catalog);
    }

    private static String hash(Object value) {
        if (!(value instanceof String) || !((String) value).matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("cache-command-identity");
        return (String) value;
    }

    private static long exactLong(Object value) {
        if (!(value instanceof Integer) && !(value instanceof Long))
            throw new IllegalArgumentException("cache-command-integer");
        return ((Number) value).longValue();
    }
}
