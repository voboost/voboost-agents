package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class AgentOwnershipPolicyTest {
    @Test
    void composedNavigationCardOwnsItsInternalSurfacesAsOneAgent() {
        assertNull(AgentOwnershipPolicy.conflictReason(agents("home-card-navigation")));
    }

    @Test
    void russianAndEnglishKeyboardOwnersCannotHookTheSameImeTogether() {
        assertEquals(
                AgentOwnershipPolicy.DECLARED_AGENT_OWNER_CONFLICT,
                AgentOwnershipPolicy.conflictReason(agents("keyboard-ru", "keyboard-en")));
    }

    private static Map<String, AgentConfig> agents(String... ids) {
        Map<String, AgentConfig> result = new LinkedHashMap<>();
        for (String id : ids) result.put(id, new AgentConfig(new JSONObject(), true));
        return result;
    }
}
