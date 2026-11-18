package ru.voboost.agents;

/** Optional cache-only maintenance; it never tears down the agent or its hooks. */
public interface AgentCacheQuiescence {
    void quiesceCache();
}
