package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentRuntimeControllerConstructionTest {
    @AfterEach
    void clearRegistry() {
        AgentContextRegistry.clear();
        AgentProfileState.clear();
        FatalConstructorAgent.failure = null;
    }

    @Test
    void constructorFailureKeepsExistingAgentAndStartsLaterAgent() {
        final HealthyAgent first = new HealthyAgent();
        final HealthyAgent later = new HealthyAgent();
        final AgentRegistry.AgentFactory broken =
                AgentRegistry.factory(ThrowingConstructorAgent.class);
        CapturingPublisher statuses = new CapturingPublisher();
        RestartCounter restarts = new RestartCounter();
        AgentRuntimeController controller =
                controller(
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                if ("broken".equals(id)) return broken.create();
                                return "first".equals(id) ? first : later;
                            }
                        },
                        statuses,
                        null,
                        restarts);
        assertTrue(controller.reconcile(valid(1, "first")));

        assertTrue(controller.reconcile(valid(2, "first", "broken", "later")));

        assertEquals(1, first.starts);
        assertEquals(1, first.configChanges);
        assertEquals(0, first.stops);
        assertEquals(1, later.starts);
        assertEquals(0, later.stops);
        assertEquals(3, statuses.last().agents().size());
        assertEquals("active", statuses.entry("first").state());
        assertEquals("active", statuses.entry("later").state());
        assertEquals("failed", statuses.entry("broken").state());
        assertEquals("agent-construction-failed", statuses.entry("broken").reason());
        assertEquals(
                IllegalStateException.class.getName(),
                statuses.entry("broken").details().optString("exception"));
        assertEquals(2, controller.documentGeneration());
        assertEquals("hash-2", controller.acceptedHash());
        assertEquals(0, restarts.requests);
        assertEquals(2, AgentContextRegistry.agents().size());
        assertSame(first, AgentContextRegistry.agent("first"));
        assertSame(later, AgentContextRegistry.agent("later"));
        assertNull(AgentContextRegistry.context("broken"));
        assertTrue(controller.close(null));
        assertEquals(1, first.stops);
        assertEquals(1, later.stops);
    }

    @Test
    void contextFailureDoesNotConstructAgentOrStopHealthyNeighbors() {
        final HealthyAgent first = new HealthyAgent();
        final HealthyAgent later = new HealthyAgent();
        final List<String> constructed = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        RestartCounter restarts = new RestartCounter();
        AgentRuntimeController controller =
                controller(
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                constructed.add(id);
                                return "first".equals(id) ? first : later;
                            }
                        },
                        statuses,
                        new AgentRuntimeController.ContextFactory() {
                            @Override
                            public AgentContext create(
                                    String id, JSONObject config, AgentRuntimeFacts runtimeFacts) {
                                if ("broken".equals(id)) {
                                    throw new IllegalStateException("synthetic-context-failure");
                                }
                                return AgentContext.create(id, config, runtimeFacts);
                            }
                        },
                        restarts);
        assertTrue(controller.reconcile(valid(1, "first")));

        assertTrue(controller.reconcile(valid(2, "first", "broken", "later")));

        assertEquals(2, constructed.size());
        assertFalse(constructed.contains("broken"));
        assertEquals(1, first.starts);
        assertEquals(0, first.stops);
        assertEquals(1, later.starts);
        assertEquals("active", statuses.entry("first").state());
        assertEquals("active", statuses.entry("later").state());
        assertEquals("failed", statuses.entry("broken").state());
        assertEquals("agent-context-failed", statuses.entry("broken").reason());
        assertEquals(0, restarts.requests);
        assertTrue(controller.close(null));
    }

    @Test
    void constructorFailureIsStableOnReplayAndRetriesOnNewerDesired() {
        final HealthyAgent first = new HealthyAgent();
        final HealthyAgent recovered = new HealthyAgent();
        final int[] attempts = new int[1];
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                controller(
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                if (!"broken".equals(id)) return first;
                                if (++attempts[0] == 1) {
                                    throw new IllegalStateException(
                                            "synthetic-constructor-failure");
                                }
                                return recovered;
                            }
                        },
                        statuses,
                        null,
                        new RestartCounter());
        AgentPlanUpdate.ValidDesiredAgents initial = valid(1, "broken", "first");
        assertTrue(controller.reconcile(initial));
        long failedLifecycle = statuses.entry("broken").lifecycleGeneration();

        assertTrue(controller.reconcile(initial));
        assertEquals(1, attempts[0]);
        assertEquals(failedLifecycle, statuses.entry("broken").lifecycleGeneration());
        assertEquals("failed", statuses.entry("broken").state());
        assertTrue(controller.reconcile(valid(2, "broken", "first")));

        assertEquals(2, attempts[0]);
        assertNotEquals(failedLifecycle, statuses.entry("broken").lifecycleGeneration());
        assertEquals("active", statuses.entry("broken").state());
        assertEquals("ready", statuses.entry("broken").reason());
        assertEquals(1, recovered.starts);
        assertEquals(1, first.starts);
        assertEquals(0, first.stops);
        assertTrue(controller.close(null));
    }

    @Test
    void fatalConstructionErrorsEscapeWithoutSlotFailure() {
        for (Error fatal : new Error[] {new SyntheticVmError(), new ThreadDeath()}) {
            assertFatalConstructionEscapes(fatal, false, false);
            assertFatalConstructionEscapes(fatal, true, false);
            assertFatalConstructionEscapes(fatal, false, true);
        }
    }

    @Test
    void invalidDesiredStillStopsAllAgents() {
        final HealthyAgent first = new HealthyAgent();
        final HealthyAgent later = new HealthyAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                controller(
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                if ("broken".equals(id)) {
                                    throw new IllegalStateException(
                                            "synthetic-constructor-failure");
                                }
                                return "first".equals(id) ? first : later;
                            }
                        },
                        statuses,
                        null,
                        new RestartCounter());
        assertTrue(controller.reconcile(valid(1, "first", "broken", "later")));

        assertFalse(controller.reconcile(AgentPlanUpdate.invalid("invalid", "invalid-document")));

        assertEquals(1, first.stops);
        assertEquals(1, later.stops);
        assertNull(controller.acceptedHash());
        assertEquals(3, statuses.last().agents().size());
        for (AgentStatusDocument.Entry entry : statuses.last().agents()) {
            assertEquals("failed", entry.state());
            assertEquals("invalid-document", entry.reason());
        }
        assertTrue(controller.close(null));
    }

    private static void assertFatalConstructionEscapes(
            final Error fatal, final boolean reflective, final boolean contextFailure) {
        final HealthyAgent later = new HealthyAgent();
        final CapturingPublisher statuses = new CapturingPublisher();
        RestartCounter restarts = new RestartCounter();
        FatalConstructorAgent.failure = fatal;
        final AgentRegistry.AgentFactory registered =
                AgentRegistry.factory(FatalConstructorAgent.class);
        final AgentRuntimeController controller =
                controller(
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                if (!"broken".equals(id)) return later;
                                if (reflective) return registered.create();
                                throw fatal;
                            }
                        },
                        statuses,
                        contextFailure
                                ? new AgentRuntimeController.ContextFactory() {
                                    @Override
                                    public AgentContext create(
                                            String id,
                                            JSONObject config,
                                            AgentRuntimeFacts runtimeFacts) {
                                        throw fatal;
                                    }
                                }
                                : null,
                        restarts);

        assertSame(
                fatal,
                assertThrows(
                        fatal.getClass(),
                        new Executable() {
                            @Override
                            public void execute() {
                                controller.reconcile(valid(1, "broken", "later"));
                            }
                        }));
        assertEquals(0, later.starts);
        assertEquals(0, restarts.requests);
        assertTrue(statuses.documents.isEmpty());
        FatalConstructorAgent.failure = null;
    }

    private static AgentRuntimeController controller(
            AgentRuntimeController.AgentResolver resolver,
            CapturingPublisher publisher,
            AgentRuntimeController.ContextFactory contexts,
            RestartCounter restarts) {
        return new AgentRuntimeController(
                "process", resolver, publisher, "generation", "catalog", contexts, restarts);
    }

    private static AgentPlanUpdate.ValidDesiredAgents valid(long generation, String... ids) {
        Map<String, AgentConfig> agents = new LinkedHashMap<>();
        for (String id : ids) agents.put(id, new AgentConfig(new JSONObject(), true));
        return new AgentPlanUpdate.ValidDesiredAgents(
                generation,
                "generation",
                "catalog",
                "hash-" + generation,
                agents,
                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"));
    }

    public static final class ThrowingConstructorAgent extends HealthyAgent {
        public ThrowingConstructorAgent() {
            throw new IllegalStateException("synthetic-constructor-failure");
        }
    }

    public static final class FatalConstructorAgent extends HealthyAgent {
        static Error failure;

        public FatalConstructorAgent() {
            throw failure;
        }
    }

    private static final class SyntheticVmError extends VirtualMachineError {}

    public static class HealthyAgent implements Agent {
        int starts;
        int stops;
        int configChanges;

        @Override
        public AgentStopMode stopMode() {
            return AgentStopMode.IN_PLACE;
        }

        @Override
        public void start(AgentContext context) {
            starts++;
        }

        @Override
        public void stop() {
            stops++;
        }

        @Override
        public void onConfigChanged(AgentConfig config) {
            configChanges++;
        }
    }

    private static final class RestartCounter implements AgentRuntimeController.RestartHandler {
        int requests;

        @Override
        public void restart(AgentContext context, String process, long generation) {
            requests++;
        }
    }

    private static final class CapturingPublisher
            implements AgentRuntimeController.StatusPublisher {
        final List<AgentStatusDocument> documents = new ArrayList<>();

        @Override
        public void publish(AgentStatusDocument document) {
            documents.add(document);
        }

        AgentStatusDocument last() {
            return documents.get(documents.size() - 1);
        }

        AgentStatusDocument.Entry entry(String id) {
            for (AgentStatusDocument.Entry entry : last().agents()) {
                if (id.equals(entry.id())) return entry;
            }
            throw new AssertionError("missing-agent-status: " + id);
        }
    }
}
