package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AgentCacheQuiescenceTest {
    private static final String GENERATION = repeat('a'),
            CATALOG = repeat('b'),
            NONCE = repeat('c');
    private Object oldController, oldGeneration, oldCatalog;

    @BeforeEach
    void setup() throws Exception {
        oldController = field(AgentEntry.class, "controller").get(null);
        oldGeneration = field(AgentEntry.class, "generationId").get(null);
        oldCatalog = field(AgentEntry.class, "catalogSha256").get(null);
        resetFence();
    }

    @AfterEach
    void cleanup() throws Exception {
        assertEquals(0, field(AgentCacheFence.class, "admitted").getInt(null));
        field(AgentEntry.class, "controller").set(null, oldController);
        field(AgentEntry.class, "generationId").set(null, oldGeneration);
        field(AgentEntry.class, "catalogSha256").set(null, oldCatalog);
        resetFence();
        AgentContextRegistry.clear();
        AgentProfileState.clear();
    }

    @Test
    void malformedUnknownDuplicateAndStaleCommandsCannotFenceTheCache() throws Exception {
        AgentRuntimeController controller = controller(new LinkedHashMap<String, Agent>());
        assertTrue(controller.reconcile(desired(0)));
        install(controller);
        String valid = command(0);
        String[] invalid = {
            null,
            "",
            valid.replace("\"schemaVersion\":1", "\"schemaVersion\":1.0"),
            valid.replace("launcher-cache-quiesce", "stop-agent"),
            valid.replace(NONCE, NONCE.toUpperCase()),
            valid.replace("\"requestId\"", "\"other\""),
            valid.replace("{", "{\"unknown\":1,"),
            valid.replace("{", "{\"schemaVersion\":1,"),
            valid + " {}",
            command(1),
            valid.replace(GENERATION, repeat('d')),
            valid.replace(CATALOG, repeat('e')),
            command(-1),
            valid.replace("\"documentGeneration\":0", "\"documentGeneration\":0.0"),
            valid.replace("\"documentGeneration\":0", "\"documentGeneration\":\"0\""),
            valid.replace("\"schemaVersion\":1", "\"schemaVersion\":2"),
            valid.replace(NONCE, NONCE.substring(1)),
            valid + new String(new char[1025]).replace('\0', ' ')
        };
        for (String raw : invalid) {
            assertFalse(AgentEntry.quiesceLauncherIconCache(raw));
            assertFalse(AgentCacheFence.launcherIconsClosed());
        }
    }

    @Test
    void inactiveLauncherStillFencesFutureInstancesAndNeverStopsOtherAgents() throws Exception {
        Map<String, Agent> agents = new LinkedHashMap<>();
        FakeCacheAgent launcher = new FakeCacheAgent(), font = new FakeCacheAgent();
        agents.put("launcher", launcher);
        agents.put("font-cyrillic", font);
        AgentRuntimeController controller = controller(agents);
        assertTrue(controller.reconcile(desired(0, "font-cyrillic")));
        install(controller);
        assertTrue(AgentEntry.quiesceLauncherIconCache(command(0)));
        assertTrue(AgentCacheFence.launcherIconsClosed());
        assertEquals(0, font.quiesces);
        assertEquals(0, font.stops);
        assertTrue(controller.reconcile(desired(1, "font-cyrillic", "launcher")));
        assertTrue(launcher.closedAtStart);
        assertNull(AgentCacheFence.acquireLauncherIcons());
    }

    @Test
    void activeLauncherCacheDrainsWithoutHoldingEntryOrControllerMonitors() throws Exception {
        CountDownLatch entered = new CountDownLatch(1),
                release = new CountDownLatch(1),
                done = new CountDownLatch(1);
        FakeCacheAgent launcher = new FakeCacheAgent();
        launcher.action =
                new Runnable() {
                    @Override
                    public void run() {
                        entered.countDown();
                        await(release);
                    }
                };
        Map<String, Agent> agents = new LinkedHashMap<>();
        agents.put("launcher", launcher);
        AgentRuntimeController controller = controller(agents);
        assertTrue(controller.reconcile(desired(1, "launcher")));
        install(controller);
        AtomicBoolean accepted = new AtomicBoolean();
        Thread command =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                accepted.set(AgentEntry.quiesceLauncherIconCache(command(1)));
                                done.countDown();
                            }
                        });
        command.start();
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        try {
            CountDownLatch monitors = new CountDownLatch(1);
            Thread observer =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    synchronized (AgentEntry.class) {
                                        synchronized (controller) {
                                            monitors.countDown();
                                        }
                                    }
                                }
                            });
            observer.start();
            assertTrue(monitors.await(2, TimeUnit.SECONDS));
            observer.join(2000);
            assertFalse(done.await(30, TimeUnit.MILLISECONDS));
            assertEquals(0, launcher.stops);
        } finally {
            release.countDown();
            command.join(2000);
        }
        assertTrue(accepted.get());
        assertEquals(1, launcher.quiesces);
        assertTrue(AgentEntry.quiesceLauncherIconCache(command(1)));
        assertEquals(0, launcher.stops);
    }

    @Test
    void admissionBeforeAnUnpublishedRuntimeMustDrainBeforeAcknowledgement() throws Exception {
        AgentRuntimeController controller = controller(new LinkedHashMap<String, Agent>());
        assertTrue(controller.reconcile(desired(0)));
        install(controller);
        AgentCacheFence.Lease constructor = AgentCacheFence.acquireLauncherIcons();
        assertNotNull(constructor);
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean accepted = new AtomicBoolean();
        Thread command =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                accepted.set(AgentEntry.quiesceLauncherIconCache(command(0)));
                                done.countDown();
                            }
                        });
        command.start();
        try {
            assertFalse(done.await(50, TimeUnit.MILLISECONDS));
        } finally {
            constructor.close();
            constructor.close();
            command.join(2000);
        }
        assertTrue(accepted.get());
        assertNull(AgentCacheFence.acquireLauncherIcons());
    }

    @Test
    void documentCutoverDuringDrainCannotAcknowledgeTheOldCommand() throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        FakeCacheAgent launcher = new FakeCacheAgent();
        launcher.action =
                new Runnable() {
                    @Override
                    public void run() {
                        entered.countDown();
                        await(release);
                    }
                };
        Map<String, Agent> agents = new LinkedHashMap<>();
        agents.put("launcher", launcher);
        AgentRuntimeController controller = controller(agents);
        assertTrue(controller.reconcile(desired(1, "launcher")));
        install(controller);
        AtomicBoolean accepted = new AtomicBoolean(true);
        Thread command =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                accepted.set(AgentEntry.quiesceLauncherIconCache(command(1)));
                            }
                        });
        command.start();
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        try {
            assertTrue(controller.reconcile(desired(2, "launcher")));
        } finally {
            release.countDown();
            command.join(2000);
        }
        assertFalse(accepted.get());
        assertTrue(AgentCacheFence.launcherIconsClosed());
    }

    @Test
    void anActiveUnknownCacheOwnerDoesNotAcknowledgeOrFence() throws Exception {
        Map<String, Agent> agents = new LinkedHashMap<>();
        agents.put(
                "launcher",
                new Agent() {
                    @Override
                    public void start(AgentContext context) {}
                });
        AgentRuntimeController controller = controller(agents);
        assertTrue(controller.reconcile(desired(0, "launcher")));
        install(controller);
        assertFalse(AgentEntry.quiesceLauncherIconCache(command(0)));
        assertFalse(AgentCacheFence.launcherIconsClosed());
    }

    @Test
    void failedCleanupOwnerIsStillIncludedInCacheOnlyDrain() throws Exception {
        Map<String, Agent> agents = new LinkedHashMap<>();
        FakeCacheAgent launcher = new FakeCacheAgent();
        agents.put("launcher", launcher);
        AgentRuntimeController controller = controller(agents);
        assertTrue(controller.reconcile(desired(0, "launcher")));
        install(controller);
        launcher.failStop = true;
        controller.reconcile(desired(1));
        try {
            assertTrue(AgentEntry.quiesceLauncherIconCache(command(1)));
            assertEquals(1, launcher.quiesces);
        } finally {
            launcher.failStop = false;
            controller.reconcile(desired(2));
        }
    }

    @Test
    void cacheCloseFailureAndWrongProcessCannotAcknowledge() throws Exception {
        Map<String, Agent> agents = new LinkedHashMap<>();
        FakeCacheAgent launcher = new FakeCacheAgent();
        agents.put("launcher", launcher);
        AgentRuntimeController wrong =
                new AgentRuntimeController(
                        "com.qinggan.systemservice",
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                return agents.get(id);
                            }
                        },
                        new AgentRuntimeController.StatusPublisher() {
                            @Override
                            public void publish(AgentStatusDocument status) {}
                        },
                        GENERATION,
                        CATALOG);
        assertTrue(wrong.reconcile(desired(0, "launcher")));
        install(wrong);
        assertFalse(AgentEntry.quiesceLauncherIconCache(command(0)));
        assertFalse(AgentCacheFence.launcherIconsClosed());
        AgentRuntimeController controller = controller(agents);
        assertTrue(controller.reconcile(desired(0, "launcher")));
        install(controller);
        launcher.action =
                new Runnable() {
                    @Override
                    public void run() {
                        throw new IllegalStateException("close failure");
                    }
                };
        assertFalse(AgentEntry.quiesceLauncherIconCache(command(0)));
        assertTrue(AgentCacheFence.launcherIconsClosed());
        assertEquals(0, launcher.stops);
    }

    @Test
    void controllerHandoffDuringDrainCannotAcknowledgeTheRetiredRuntime() throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        FakeCacheAgent launcher = new FakeCacheAgent();
        launcher.action =
                new Runnable() {
                    @Override
                    public void run() {
                        entered.countDown();
                        await(release);
                    }
                };
        Map<String, Agent> agents = new LinkedHashMap<>();
        agents.put("launcher", launcher);
        AgentRuntimeController first = controller(agents);
        assertTrue(first.reconcile(desired(1, "launcher")));
        install(first);
        AtomicBoolean accepted = new AtomicBoolean(true);
        Thread command =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                accepted.set(AgentEntry.quiesceLauncherIconCache(command(1)));
                            }
                        });
        command.start();
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        try {
            AgentRuntimeController replacement = controller(new LinkedHashMap<String, Agent>());
            assertTrue(replacement.reconcile(desired(1)));
            install(replacement);
        } finally {
            release.countDown();
            command.join(2000);
        }
        assertFalse(accepted.get());
        assertTrue(AgentCacheFence.launcherIconsClosed());
    }

    private static final class FakeCacheAgent implements Agent, AgentCacheQuiescence {
        int quiesces, stops;
        boolean failStop;
        boolean closedAtStart;
        Runnable action;

        @Override
        public AgentStopMode stopMode() {
            return AgentStopMode.IN_PLACE;
        }

        @Override
        public void start(AgentContext context) {
            closedAtStart = AgentCacheFence.launcherIconsClosed();
        }

        @Override
        public void stop() {
            stops++;
            if (failStop) throw new IllegalStateException("cleanup pending");
        }

        @Override
        public void quiesceCache() {
            quiesces++;
            if (action != null) action.run();
        }
    }

    private static AgentRuntimeController controller(Map<String, Agent> agents) {
        return new AgentRuntimeController(
                "com.qinggan.app.launcher",
                new AgentRuntimeController.AgentResolver() {
                    @Override
                    public Agent create(String id) {
                        return agents.get(id);
                    }
                },
                new AgentRuntimeController.StatusPublisher() {
                    @Override
                    public void publish(AgentStatusDocument status) {}
                },
                GENERATION,
                CATALOG);
    }

    private static AgentPlanUpdate desired(long generation, String... ids) {
        StringBuilder entries = new StringBuilder();
        for (String id : ids) {
            if (entries.length() > 0) entries.append(',');
            entries.append("{\"id\":\"").append(id).append("\",\"enabled\":true,\"config\":{}}");
        }
        String raw =
                "{\"schemaVersion\":1,\"generationId\":\""
                        + GENERATION
                        + "\",\"catalogSha256\":\""
                        + CATALOG
                        + "\",\"documentGeneration\":"
                        + generation
                        + ",\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":["
                        + entries
                        + "]}";
        return AgentPlan.parse(
                raw.getBytes(StandardCharsets.UTF_8),
                new HashSet<>(Arrays.asList("launcher", "font-cyrillic")),
                GENERATION,
                CATALOG);
    }

    private static String command(long generation) {
        return "{\"schemaVersion\":1,\"operation\":\"launcher-cache-quiesce\",\"requestId\":\""
                + NONCE
                + "\",\"generationId\":\""
                + GENERATION
                + "\",\"catalogSha256\":\""
                + CATALOG
                + "\",\"documentGeneration\":"
                + generation
                + "}";
    }

    private static void install(AgentRuntimeController controller) throws Exception {
        field(AgentEntry.class, "controller").set(null, controller);
        field(AgentEntry.class, "generationId").set(null, GENERATION);
        field(AgentEntry.class, "catalogSha256").set(null, CATALOG);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static String repeat(char value) {
        char[] chars = new char[64];
        Arrays.fill(chars, value);
        return new String(chars);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(2, TimeUnit.SECONDS)) throw new AssertionError("release timeout");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    private static void resetFence() throws Exception {
        assertEquals(0, field(AgentCacheFence.class, "admitted").getInt(null));
        field(AgentCacheFence.class, "closed").setBoolean(null, false);
    }
}
