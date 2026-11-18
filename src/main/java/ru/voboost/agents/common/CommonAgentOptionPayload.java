package ru.voboost.agents.common;

/**
 * Wire payloads shared across agents (review-069 R7): the exact option
 * E-line body the daemon's agent_events.rs option handler consumes. Every
 * writer — the Settings panel radio rows and each agent's own canonical
 * submitter — must build the SAME string here, so a payload mismatch is a
 * single-class defect instead of a per-agent drift. Kept deliberately
 * dependency-free (no Context, no UI) so it can live in shared DEX code
 * without pulling ownership chains along.
 */
public final class CommonAgentOptionPayload {

    private CommonAgentOptionPayload() {}

    /** Exact option payload consumed by daemon agent_events.rs. */
    public static String optionPayload(String agentId, String optionKey, String value) {
        requireToken(agentId, "agent id");
        requireToken(optionKey, "option key");
        requireToken(value, "option value");
        return agentId + "/" + optionKey + ":" + value;
    }

    /**
     * Same token discipline every wire-facing Settings helper uses: ASCII
     * slug of at most 128 characters — the payload separators (/ and :)
     * are therefore unambiguous.
     */
    private static void requireToken(String value, String label) {
        if (value == null || value.isEmpty() || value.length() > 128) {
            throw new IllegalArgumentException("invalid " + label);
        }
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (!((current >= 'a' && current <= 'z')
                    || (current >= '0' && current <= '9')
                    || current == '-')) {
                throw new IllegalArgumentException("invalid " + label);
            }
        }
    }
}
