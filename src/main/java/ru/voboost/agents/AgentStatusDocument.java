package ru.voboost.agents;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

/** Immutable strict schema-1 status snapshot bound to one loaded generation. */
public final class AgentStatusDocument {
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_REASON_BYTES = 128;
    public static final int MAX_DETAILS_BYTES = 8 * 1024;
    public static final int MAX_DOCUMENT_BYTES = 64 * 1024;

    private final String process;
    private final String generationId;
    private final String catalogSha256;
    private final long documentGeneration;
    private final List<Entry> agents;
    private final byte[] encoded;

    public AgentStatusDocument(
            String process,
            String generationId,
            String catalogSha256,
            long documentGeneration,
            List<Entry> agents) {
        if (process == null || process.isEmpty())
            throw new IllegalArgumentException("empty-process");
        if (documentGeneration < 0) throw new IllegalArgumentException("negative-generation");
        if (generationId == null || generationId.isEmpty())
            throw new IllegalArgumentException("empty-generation-id");
        if (catalogSha256 == null || catalogSha256.isEmpty())
            throw new IllegalArgumentException("empty-catalog-sha256");
        this.process = process;
        this.generationId = generationId;
        this.catalogSha256 = catalogSha256;
        this.documentGeneration = documentGeneration;
        List<Entry> copy = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        if (agents != null) {
            for (Entry entry : agents) {
                if (entry == null || !ids.add(entry.id())) {
                    throw new IllegalArgumentException("duplicate-status-id");
                }
                copy.add(entry.copy());
            }
        }
        this.agents = Collections.unmodifiableList(copy);
        encoded = toBytesUnchecked();
        if (encoded.length > MAX_DOCUMENT_BYTES) {
            throw new IllegalArgumentException("status-document-too-large");
        }
    }

    public String process() {
        return process;
    }

    public long documentGeneration() {
        return documentGeneration;
    }

    public List<Entry> agents() {
        return agents;
    }

    public byte[] toBytes() {
        return encoded.clone();
    }

    private byte[] toBytesUnchecked() {
        try {
            JSONObject root = new JSONObject();
            root.put("schemaVersion", SCHEMA_VERSION);
            root.put("process", process);
            root.put("generationId", generationId);
            root.put("catalogSha256", catalogSha256);
            root.put("documentGeneration", documentGeneration);
            JSONArray entries = new JSONArray();
            for (Entry entry : agents) {
                entries.put(entry.toJson());
            }
            root.put("agents", entries);
            byte[] result = root.toString().getBytes(StandardCharsets.UTF_8);
            return result;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            throw new IllegalArgumentException("Status must be serializable JSON", failure);
        }
    }

    /** One immutable requested-agent readiness entry. */
    public static final class Entry {
        private final String id;
        private final long lifecycleGeneration;
        private final String state;
        private final String reason;
        private final JSONObject details;

        public Entry(
                String id,
                long lifecycleGeneration,
                String state,
                String reason,
                JSONObject details) {
            if (id == null || id.isEmpty()) throw new IllegalArgumentException("empty-status-id");
            if (lifecycleGeneration < 0) {
                throw new IllegalArgumentException("negative-lifecycle-generation");
            }
            if (!"waiting".equals(state) && !"active".equals(state) && !"failed".equals(state)) {
                throw new IllegalArgumentException("invalid-status-state");
            }
            String safeReason = reason == null ? "" : reason;
            if (safeReason.getBytes(StandardCharsets.UTF_8).length > MAX_REASON_BYTES) {
                throw new IllegalArgumentException("status-reason-too-large");
            }
            JSONObject safeDetails = copyJson(details);
            if (safeDetails.toString().getBytes(StandardCharsets.UTF_8).length
                    > MAX_DETAILS_BYTES) {
                throw new IllegalArgumentException("status-details-too-large");
            }
            this.id = id;
            this.lifecycleGeneration = lifecycleGeneration;
            this.state = state;
            this.reason = safeReason;
            this.details = safeDetails;
        }

        public String id() {
            return id;
        }

        public long lifecycleGeneration() {
            return lifecycleGeneration;
        }

        public String state() {
            return state;
        }

        public String reason() {
            return reason;
        }

        public JSONObject details() {
            return copyJson(details);
        }

        Entry copy() {
            return new Entry(id, lifecycleGeneration, state, reason, details);
        }

        JSONObject toJson() {
            try {
                JSONObject json = new JSONObject();
                json.put("id", id);
                json.put("lifecycleGeneration", lifecycleGeneration);
                json.put("state", state);
                json.put("reason", reason);
                json.put("details", copyJson(details));
                return json;
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                throw new IllegalArgumentException(
                        "Status entry must be serializable JSON", failure);
            }
        }

        private static JSONObject copyJson(JSONObject value) {
            if (value == null) return new JSONObject();
            try {
                return new JSONObject(value.toString());
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                throw new IllegalArgumentException("Details must be serializable JSON", failure);
            }
        }
    }
}
