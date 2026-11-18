package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentLifecycleDefaultsTest {
    @Test
    void synchronousDefaultsAreNoOpsAndAsyncStartFailsClosed() {
        Agent synchronous =
                new Agent() {
                    @Override
                    public void start(AgentContext context) {}
                };
        synchronous.onConfigChanged(null);
        synchronous.stop();

        AgentAsync asynchronous =
                new AgentAsync() {
                    @Override
                    public AgentStartHandle startAsync(
                            AgentContext context,
                            long lifecycleGeneration,
                            AgentReadinessCallback callback) {
                        return AgentStartHandle.NONE;
                    }
                };
        UnsupportedOperationException failure =
                assertThrows(
                        UnsupportedOperationException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                asynchronous.start(null);
                            }
                        });
        assertEquals("async agent requires startAsync", failure.getMessage());
    }
}
