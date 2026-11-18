package ru.voboost.agents;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Registry of started agents and their contexts for this process.
 *
 * <p>Filled by {@link AgentEntry} after each agent's {@code start()} succeeds.
 * The runtime reaches a live agent (and its context) here for teardown
 * ({@code stop()} on process death / live-disable) and for live-update
 * (dispatching {@code onConfigChanged} when the desired-state document changes).
 * Both maps are keyed by agent id and always hold the same set of keys: an
 * entry exists only for an agent that started successfully in this process.
 */
public final class AgentContextRegistry {
    private static volatile Map<String, Agent> agents = Collections.emptyMap();
    private static volatile Map<String, AgentContext> contexts = Collections.emptyMap();

    private AgentContextRegistry() {}

    /** Record the started agents and their contexts (replaces all prior entries). */
    public static void set(Map<String, Agent> agentMap, Map<String, AgentContext> contextMap) {
        agents = immutableCopy(agentMap);
        contexts = immutableCopy(contextMap);
    }

    /** @return an unmodifiable view of the started agents keyed by id. */
    public static Map<String, Agent> agents() {
        return agents;
    }

    /** @return an unmodifiable view of the started agents' contexts keyed by id. */
    public static Map<String, AgentContext> contexts() {
        return contexts;
    }

    /** @return the started agent for id, or null. */
    public static Agent agent(String id) {
        Agent result = agents.get(id);
        return result;
    }

    /** @return the started agent's context for id, or null. */
    public static AgentContext context(String id) {
        AgentContext result = contexts.get(id);
        return result;
    }

    /** Clear all entries (used on teardown). */
    public static void clear() {
        agents = Collections.emptyMap();
        contexts = Collections.emptyMap();
    }

    private static <T> Map<String, T> immutableCopy(Map<String, T> source) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, T> copy = Collections.unmodifiableMap(new HashMap<>(source));
        return copy;
    }
}
