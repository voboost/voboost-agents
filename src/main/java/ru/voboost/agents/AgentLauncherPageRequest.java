package ru.voboost.agents;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

import org.json.JSONObject;

/** Fixed read-only query; native owns boot, PID, starttime and endpoint authentication. */
final class AgentLauncherPageRequest {
    final JSONObject command;
    final String generationId, catalogSha256;
    final long documentGeneration;

    private AgentLauncherPageRequest(JSONObject command) throws Exception {
        this.command = command;
        generationId = command.getString("generationId");
        catalogSha256 = command.getString("catalogSha256");
        documentGeneration = integer(command.get("documentGeneration"));
    }

    static AgentLauncherPageRequest parse(String raw) throws Exception {
        if (raw == null || raw.length() > 2048) throw new IllegalArgumentException();
        AgentJsonValidator.validate(raw);
        JSONObject value = new JSONObject(raw);
        Set<String> keys = new HashSet<>();
        Iterator<String> names = value.keys();
        while (names.hasNext()) keys.add(names.next());
        if (!keys.equals(
                new HashSet<>(
                        Arrays.asList(
                                "schemaVersion",
                                "operation",
                                "requestId",
                                "generationId",
                                "catalogSha256",
                                "documentGeneration")))) throw new IllegalArgumentException();
        if (integer(value.get("schemaVersion")) != 1
                || !"launcher-page-observe".equals(value.get("operation"))
                || !hash(value.get("requestId"))
                || !hash(value.get("catalogSha256"))
                || !(value.get("generationId") instanceof String)
                || value.getString("generationId").isEmpty()
                || value.getString("generationId").length() > 128
                || integer(value.get("documentGeneration")) <= 0)
            throw new IllegalArgumentException();
        return new AgentLauncherPageRequest(value);
    }

    boolean matches(String generation, String catalog, long document) {
        return generationId.equals(generation)
                && catalogSha256.equals(catalog)
                && documentGeneration == document;
    }

    private static boolean hash(Object value) {
        return value instanceof String && ((String) value).matches("[0-9a-f]{64}");
    }

    private static long integer(Object value) {
        if (!(value instanceof Integer) && !(value instanceof Long))
            throw new IllegalArgumentException();
        return ((Number) value).longValue();
    }
}
