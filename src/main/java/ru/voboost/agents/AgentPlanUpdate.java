package ru.voboost.agents;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Typed result of reading and validating one complete desired-agent document. */
public abstract class AgentPlanUpdate {
    private AgentPlanUpdate() {}

    /** A complete valid desired state in document order. */
    public static final class ValidDesiredAgents extends AgentPlanUpdate {
        private final long documentGeneration;
        private final String generationId;
        private final String catalogSha256;
        private final String documentHash;
        private final Map<String, AgentConfig> agents;
        private final AgentRuntimeFacts runtimeFacts;
        private final AgentProfile profile;
        private final boolean uninstallCleanup;

        ValidDesiredAgents(
                long documentGeneration,
                String generationId,
                String catalogSha256,
                String documentHash,
                Map<String, AgentConfig> agents,
                AgentRuntimeFacts runtimeFacts) {
            this(
                    documentGeneration,
                    generationId,
                    catalogSha256,
                    documentHash,
                    agents,
                    runtimeFacts,
                    null);
        }

        ValidDesiredAgents(
                long documentGeneration,
                String generationId,
                String catalogSha256,
                String documentHash,
                Map<String, AgentConfig> agents,
                AgentRuntimeFacts runtimeFacts,
                AgentProfile profile) {
            this(
                    documentGeneration,
                    generationId,
                    catalogSha256,
                    documentHash,
                    agents,
                    runtimeFacts,
                    profile,
                    false);
        }

        ValidDesiredAgents(
                long documentGeneration,
                String generationId,
                String catalogSha256,
                String documentHash,
                Map<String, AgentConfig> agents,
                AgentRuntimeFacts runtimeFacts,
                AgentProfile profile,
                boolean uninstallCleanup) {
            this.documentGeneration = documentGeneration;
            this.generationId = generationId;
            this.catalogSha256 = catalogSha256;
            this.documentHash = documentHash;
            this.agents = Collections.unmodifiableMap(new LinkedHashMap<>(agents));
            this.runtimeFacts = java.util.Objects.requireNonNull(runtimeFacts, "runtime-facts");
            this.profile = profile;
            this.uninstallCleanup = uninstallCleanup;
        }

        public long documentGeneration() {
            return documentGeneration;
        }

        public String documentHash() {
            return documentHash;
        }

        public String generationId() {
            return generationId;
        }

        public String catalogSha256() {
            return catalogSha256;
        }

        public Map<String, AgentConfig> agents() {
            return agents;
        }

        public AgentRuntimeFacts runtimeFacts() {
            return runtimeFacts;
        }

        /** Confirmed settings projection; null for non-Settings processes. */
        public AgentProfile profile() {
            return profile;
        }

        /**
         * Uninstall cleanup projection: the document is the ephemeral uninstall
         * disable-all snapshot, so a resident settings host must stop
         * mid-session instead of surviving until the next process boot.
         */
        public boolean uninstallCleanup() {
            return uninstallCleanup;
        }
    }

    /** A present candidate that failed whole-document validation. */
    public static final class InvalidDesiredAgents extends AgentPlanUpdate {
        private final String candidateHash;
        private final String reason;

        InvalidDesiredAgents(String candidateHash, String reason) {
            this.candidateHash = candidateHash;
            this.reason = reason;
        }

        public String candidateHash() {
            return candidateHash;
        }

        public String reason() {
            return reason;
        }
    }

    /** The exact desired-document basename no longer exists. */
    public static final class DesiredAgentsDocumentRemoved extends AgentPlanUpdate {
        private DesiredAgentsDocumentRemoved() {}
    }

    public static InvalidDesiredAgents invalid(String candidateHash, String reason) {
        return new InvalidDesiredAgents(candidateHash, reason);
    }

    public static DesiredAgentsDocumentRemoved removed() {
        return new DesiredAgentsDocumentRemoved();
    }
}
