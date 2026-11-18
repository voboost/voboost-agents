package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import org.json.JSONObject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentRegistryTest {

    @BeforeAll
    static void registerGeneratedAgents() {
        // The generated static registry exists on the test classpath; the dynamic
        // registerModule path is driven by the privileged loader, so tests populate
        // the registry the bundle way.
        GeneratedAgentRegistry.registerAll();
    }

    @Test
    void launcherIdCreatesItsSymmetricEntrypoint() {
        Agent agent = AgentRegistry.create("launcher");
        assertTrue(agent instanceof ru.voboost.agents.launcher.apps.LauncherAgent);
    }

    @Test
    void registryContainsReleaseProfileAgentsAndNoPlannedAgents() throws Exception {
        // The resident roster is dictated by release-profile.json (the source of
        // truth), not hardcoded: the default release registry ships exactly the
        // profile's stableAgents (unstableAgents ship only with the explicit
        // development set) and no planned metadata id may ever resolve.
        JSONObject profile =
                new JSONObject(
                        new String(
                                Files.readAllBytes(Paths.get("release-profile.json")),
                                StandardCharsets.UTF_8));
        Set<String> profileIds = new LinkedHashSet<>();
        for (int index = 0; index < profile.getJSONArray("stableAgents").length(); index++) {
            profileIds.add(profile.getJSONArray("stableAgents").getString(index));
        }
        assertEquals(profileIds, AgentRegistry.ids());
        Set<String> plannedIds = metadataIdsWithStatus("planned");
        for (String plannedId : plannedIds) {
            assertFalse(AgentRegistry.ids().contains(plannedId), plannedId);
            assertTrue(AgentRegistry.processesFor(plannedId).isEmpty(), plannedId);
        }
    }

    @Test
    void stableKeyboardIdsResolveByExactProcesses() {
        Set<String> keyboardProcesses =
                new HashSet<>(
                        Arrays.asList("com.qinggan.app.qgime", "com.qinggan.app.qgime.second"));
        for (String keyboardId : Arrays.asList("keyboard-ru", "keyboard-en")) {
            assertEquals(keyboardProcesses, AgentRegistry.processesFor(keyboardId), keyboardId);
            assertNotNull(AgentRegistry.create(keyboardId, "com.qinggan.app.qgime"), keyboardId);
            assertNotNull(
                    AgentRegistry.create(keyboardId, "com.qinggan.app.qgime.second"), keyboardId);
            assertNull(AgentRegistry.create(keyboardId, "wrong.process"), keyboardId);
        }
    }

    @Test
    void unknownIdsNeverResolve() {
        assertNull(AgentRegistry.create(""));
        assertNotNull(AgentRegistry.create("launcher"));
        assertNull(AgentRegistry.create("not-a-real-agent"));
    }

    @Test
    void factoryReturnsFreshInstances() {
        Agent first = AgentRegistry.create("launcher");
        Agent second = AgentRegistry.create("launcher");
        assertNotNull(first);
        assertNotNull(second);
        assertFalse(first == second);
        assertEquals(first.getClass(), second.getClass());
    }

    @Test
    void siblingModulesResolveOnlyThroughTheirOwnSuppliedLoaders() {
        RecordingLoader firstLoader = new RecordingLoader(getClass().getClassLoader());
        RecordingLoader secondLoader = new RecordingLoader(getClass().getClassLoader());
        try {
            AgentRegistry.registerModule(
                    "test-module-first",
                    FirstModuleAgent.class.getName(),
                    new String[] {"process.first"},
                    firstLoader);
            AgentRegistry.registerModule(
                    "test-module-second",
                    SecondModuleAgent.class.getName(),
                    new String[] {"process.second", "process.shared"},
                    secondLoader);

            assertEquals(FirstModuleAgent.class.getName(), firstLoader.requestedEntry);
            assertEquals(SecondModuleAgent.class.getName(), secondLoader.requestedEntry);
            assertFalse(firstLoader == secondLoader);
            assertTrue(AgentRegistry.create("test-module-first") instanceof FirstModuleAgent);
            assertTrue(AgentRegistry.create("test-module-second") instanceof SecondModuleAgent);
            assertNotNull(AgentRegistry.create("test-module-first", "process.first"));
            assertNull(AgentRegistry.create("test-module-first", "process.second"));
            assertNotNull(AgentRegistry.create("test-module-second", "process.second"));
            assertNotNull(AgentRegistry.create("test-module-second", "process.shared"));
            assertNull(AgentRegistry.create("test-module-second", "wrong.process"));
        } finally {
            AgentRegistry.clear();
            GeneratedAgentRegistry.registerAll();
        }
    }

    @Test
    void dynamicRegistrationRejectsInvalidOrConflictingBindingsAndClearRemovesLifecycleState() {
        RecordingLoader loader = new RecordingLoader(getClass().getClassLoader());
        try {
            assertThrows(
                    IllegalArgumentException.class,
                    new Executable() {
                        @Override
                        public void execute() {
                            AgentRegistry.registerModule(
                                    "invalid-empty",
                                    FirstModuleAgent.class.getName(),
                                    new String[0],
                                    loader);
                        }
                    });
            assertThrows(
                    IllegalArgumentException.class,
                    new Executable() {
                        @Override
                        public void execute() {
                            AgentRegistry.registerModule(
                                    "invalid-duplicate",
                                    FirstModuleAgent.class.getName(),
                                    new String[] {"process.first", "process.first"},
                                    loader);
                        }
                    });
            assertTrue(AgentRegistry.processesFor("invalid-empty").isEmpty());
            assertTrue(AgentRegistry.processesFor("invalid-duplicate").isEmpty());

            AgentRegistry.registerModule(
                    "conflict",
                    FirstModuleAgent.class.getName(),
                    new String[] {"process.first"},
                    loader);
            assertThrows(
                    IllegalStateException.class,
                    new Executable() {
                        @Override
                        public void execute() {
                            AgentRegistry.registerModule(
                                    "conflict",
                                    SecondModuleAgent.class.getName(),
                                    new String[] {"process.second"},
                                    loader);
                        }
                    });
            assertNotNull(AgentRegistry.create("conflict", "process.first"));
            assertNull(AgentRegistry.create("conflict", "process.second"));

            AgentRegistry.clear();
            assertNull(AgentRegistry.create("conflict", "process.first"));
            assertTrue(AgentRegistry.processesFor("conflict").isEmpty());
        } finally {
            AgentRegistry.clear();
            GeneratedAgentRegistry.registerAll();
        }
    }

    private static Set<String> metadataIdsWithStatus(String expectedStatus) throws Exception {
        Path root = Paths.get("src/main/java");
        if (!Files.isDirectory(root)) root = Paths.get("agents/src/main/java");
        Set<String> ids = new LinkedHashSet<>();
        collectMetadataIds(root.toFile(), expectedStatus, ids);
        return ids;
    }

    private static void collectMetadataIds(
            File directory, String expectedStatus, Set<String> destination) throws Exception {
        File[] children = directory.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                collectMetadataIds(child, expectedStatus, destination);
            } else if (child.getName().endsWith("Agent.json")) {
                JSONObject metadata =
                        new JSONObject(
                                new String(
                                        Files.readAllBytes(child.toPath()),
                                        StandardCharsets.UTF_8));
                if (expectedStatus.equals(metadata.getString("status"))) {
                    assertTrue(destination.add(metadata.getString("id")), child.toString());
                }
            }
        }
    }

    private static final class RecordingLoader extends ClassLoader {
        String requestedEntry;

        RecordingLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(FirstModuleAgent.class.getName())
                    || name.equals(SecondModuleAgent.class.getName())) {
                requestedEntry = name;
            }
            return super.loadClass(name, resolve);
        }
    }

    public static final class FirstModuleAgent implements Agent {
        @Override
        public void start(AgentContext context) {}
    }

    public static final class SecondModuleAgent implements Agent {
        @Override
        public void start(AgentContext context) {}
    }
}
