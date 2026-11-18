package ru.voboost.agents;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.json.JSONArray;
import org.json.JSONObject;

public final class AgentClusterProjectionFixture {
    public static final String HASH =
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    private AgentClusterProjectionFixture() {}

    public static void reset() {
        AgentClusterState.resetForTest();
    }

    public static String snapshot(
            long publication, long desired, long observed, boolean enabled, String state)
            throws Exception {
        return snapshotFor(
                "cluster-vehicle-status-fuel", publication, desired, observed, enabled, state);
    }

    public static String snapshotFor(
            String id, long publication, long desired, long observed, boolean enabled, String state)
            throws Exception {
        String semantic = "[{\"id\":\"" + id + "\",\"enabled\":" + enabled + ",\"options\":{}}]\n";
        byte[] digest =
                MessageDigest.getInstance("SHA-256")
                        .digest(semantic.getBytes(StandardCharsets.US_ASCII));
        StringBuilder sha = new StringBuilder();
        for (byte b : digest) sha.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        JSONObject process =
                new JSONObject()
                        .put("pid", 123)
                        .put("birthIdentity", HASH)
                        .put("executableSha256", HASH)
                        .put("endpointEpoch", HASH)
                        .put("lifecycleGeneration", 1);
        JSONObject agent =
                new JSONObject()
                        .put("id", id)
                        .put("enabled", enabled)
                        .put("options", new JSONObject())
                        .put("state", state)
                        .put("reason", "verified")
                        .put("process", process)
                        .put(
                                "targets",
                                new JSONArray()
                                        .put(
                                                new JSONObject()
                                                        .put("id", id)
                                                        .put("targetProcess", "gauge")
                                                        .put("state", state)
                                                        .put("reason", "verified")
                                                        .put("process", process)));
        return new JSONObject()
                .put("schemaVersion", 1)
                .put("domain", "cluster")
                .put("snapshotRevision", publication)
                .put("catalogSha256", HASH)
                .put("generationId", HASH)
                .put("desiredRevision", desired)
                .put("desiredSha256", sha.toString())
                .put("observationRevision", observed)
                .put("bootId", "boot-1")
                .put("daemonEpoch", HASH)
                .put("deliveryState", "idle")
                .put("agents", new JSONArray().put(agent))
                .toString();
    }

    public static String profile() throws Exception {
        JSONObject row =
                new JSONObject()
                        .put("id", "cluster-vehicle-status-fuel")
                        .put("domain", "cluster")
                        .put("status", "unstable")
                        .put("category", "vehicle")
                        .put("order", 30)
                        .put("applicability", "supported")
                        .put("title", new JSONObject().put("en", "To full").put("ru", "До полного"))
                        .put(
                                "description",
                                new JSONObject().put("en", "Fuel refill").put("ru", "Заправка"))
                        .put(
                                "activation",
                                new JSONObject().put("type", "checkbox").put("default", false))
                        .put("disables", new JSONArray())
                        .put("options", new JSONArray())
                        .put("values", new JSONObject().put("enabled", false));
        return new JSONObject()
                .put("documentGeneration", 10)
                .put("catalogSha256", HASH)
                .put(
                        "profile",
                        new JSONObject()
                                .put("startup", "interface")
                                .put("entries", new JSONArray().put(row)))
                .toString();
    }
}
