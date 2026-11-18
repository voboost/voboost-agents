package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class AgentLauncherPageRequestTest {
    private JSONObject command() throws Exception {
        return new JSONObject()
                .put("schemaVersion", 1)
                .put("operation", "launcher-page-observe")
                .put("requestId", "a".repeat(64))
                .put("generationId", "resident-generation")
                .put("catalogSha256", "b".repeat(64))
                .put("documentGeneration", 7);
    }

    private void rejected(String raw) {
        try {
            AgentLauncherPageRequest.parse(raw);
            fail("Accepted invalid query");
        } catch (Exception expected) {
        }
    }

    @Test
    void acceptsOnlyExactCurrentBinding() throws Exception {
        AgentLauncherPageRequest request = AgentLauncherPageRequest.parse(command().toString());
        assertTrue(request.matches("resident-generation", "b".repeat(64), 7));
        assertFalse(request.matches("replaced-generation", "b".repeat(64), 7));
        assertFalse(request.matches("resident-generation", "c".repeat(64), 7));
        assertFalse(request.matches("resident-generation", "b".repeat(64), 8));
    }

    @Test
    void rejectsForeignFieldsAndOperations() throws Exception {
        rejected(command().put("className", "arbitrary").toString());
        rejected(command().put("operation", "launcher-cache-quiesce").toString());
        rejected(
                command()
                        .toString()
                        .replace("\"schemaVersion\":1", "\"schemaVersion\":1,\"schemaVersion\":1"));
    }

    @Test
    void rejectsInexactNumbersAndIdentities() throws Exception {
        for (Object value : new Object[] {0, -1, 1.5, "7", JSONObject.NULL})
            rejected(command().put("documentGeneration", value).toString());
        rejected(command().put("requestId", "A".repeat(64)).toString());
        rejected(command().put("generationId", "x".repeat(129)).toString());
        rejected(command().put("catalogSha256", "bad").toString());
    }
}
