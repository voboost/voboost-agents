package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AgentContextRegistryTest {
    @AfterEach
    void cleanup() {
        AgentContextRegistry.clear();
    }

    @Test
    void publishedContextsAreIsolatedFromCallerMutationAndRevokedOnTeardown() {
        AgentContext context = AgentContext.create("settings", new JSONObject());
        Agent agent =
                new Agent() {
                    @Override
                    public void start(AgentContext ignored) {}

                    @Override
                    public void onConfigChanged(AgentConfig ignored) {}

                    @Override
                    public void stop() {}
                };
        Map<String, Agent> agents = new HashMap<>();
        Map<String, AgentContext> contexts = new HashMap<>();
        agents.put("settings", agent);
        contexts.put("settings", context);
        AgentContextRegistry.set(agents, contexts);
        agents.clear();
        contexts.clear();
        assertSame(agent, AgentContextRegistry.agent("settings"));
        assertSame(context, AgentContextRegistry.context("settings"));
        assertNull(AgentContextRegistry.agent("missing"));
        assertNull(AgentContextRegistry.context("missing"));
        assertThrows(
                UnsupportedOperationException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        AgentContextRegistry.agents().clear();
                    }
                });
        assertThrows(
                UnsupportedOperationException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        AgentContextRegistry.contexts().clear();
                    }
                });
        AgentContextRegistry.clear();
        assertNull(AgentContextRegistry.context("settings"));
        AgentContextRegistry.set(null, null);
        assertTrue(AgentContextRegistry.agents().isEmpty());
        assertTrue(AgentContextRegistry.contexts().isEmpty());
    }
}
