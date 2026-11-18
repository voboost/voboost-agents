package ru.voboost.agents;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** One memoized read of every contract slot referenced by a semantic snapshot. */
public final class AgentContractSemanticSnapshot {
    private final Map<String, AgentContractBinding.SemanticState> states;

    AgentContractSemanticSnapshot(Map<String, AgentContractBinding.SemanticState> states) {
        this.states = Collections.unmodifiableMap(new LinkedHashMap<>(states));
    }

    public AgentContractBinding.SemanticState state(String semantic) {
        AgentContractBinding.SemanticState value = states.get(semantic);
        if (value == null)
            throw new IllegalArgumentException("unknown-snapshot-semantic:" + semantic);
        return value;
    }

    public boolean complete() {
        for (AgentContractBinding.SemanticState state : states.values()) {
            if (state == AgentContractBinding.SemanticState.UNKNOWN) return false;
        }
        return true;
    }
}
