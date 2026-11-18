package ru.voboost.agents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Cross-agent physical-surface conflicts rejected before any lifecycle starts. */
public final class AgentOwnershipPolicy {
    public static final String DECLARED_AGENT_OWNER_CONFLICT = "declared-agent-owner-conflict";

    private AgentOwnershipPolicy() {}

    public static String conflictReason(Map<String, AgentConfig> desiredAgents) {
        if (desiredAgents == null) {
            return null;
        }
        List<String> ids = new ArrayList<>(desiredAgents.keySet());
        for (int first = 0; first < ids.size(); first++) {
            for (int second = first + 1; second < ids.size(); second++) {
                String reason = conflictReason(ids.get(first), ids.get(second));
                if (reason != null) {
                    return reason;
                }
            }
        }
        return null;
    }

    /** True when the generated catalog or a shared physical-owner rule relates two agents. */
    public static boolean conflicts(String firstId, String secondId) {
        boolean result = conflictReason(firstId, secondId) != null;
        return result;
    }

    private static String conflictReason(String firstId, String secondId) {
        boolean firstDisablesSecond = GeneratedAgentCatalog.disables(firstId, secondId);
        boolean secondDisablesFirst = GeneratedAgentCatalog.disables(secondId, firstId);
        if (firstDisablesSecond || secondDisablesFirst) {
            return DECLARED_AGENT_OWNER_CONFLICT;
        }
        return null;
    }
}
