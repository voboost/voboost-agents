package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Verifies the split-DEX loader topology for the beta roster: settings (the
 * Voboost tab customer, Setting process only) and ui-qinggan (one DEX per
 * logical module), core classes in agent-common.dex, and planned agents
 * absent from the payload.
 */
final class AgentLoaderTopologyTest {
    private static final String SETTING_DEX = "agent-settings.dex";
    private static final String UI_SETTING_DEX = "agent-ui-qinggan.dex";

    @Test
    void commonLoadsWithoutModulesAndEveryChildSeesOnlyItsModule() throws Exception {
        Path classes = Paths.get("build/classes/java/main");
        List<String> placement =
                Files.readAllLines(
                        Paths.get("build/agents-dex/descriptor-placement.tsv"),
                        StandardCharsets.UTF_8);
        Set<String> commonNames = names(placement, "agent-common.dex");
        Set<String> settingNames = names(placement, SETTING_DEX);
        assertTrue(commonNames.contains("ru.voboost.agents.AgentRegistry"));
        assertTrue(commonNames.contains("ru.voboost.reflect.Reflect"));
        assertTrue(!commonNames.contains("ru.voboost.agents.GeneratedAgentRegistry"));
        assertTrue(!commonNames.contains("ru.voboost.agents.AgentBinaryPatchPlan"));
        // The UI ABI stays in core; the family materializer never leaks there.
        assertTrue(commonNames.contains("ru.voboost.ui.State"));
        assertTrue(!commonNames.contains("ru.voboost.ui.qinggan.Composer"));

        PartitionLoader common =
                new PartitionLoader(
                        AgentLoaderTopologyTest.class.getClassLoader(), classes, commonNames);
        PartitionLoader setting = new PartitionLoader(common, classes, settingNames);

        Class<?> agent = common.loadClass("ru.voboost.agents.Agent");
        Class<?> registry = common.loadClass("ru.voboost.agents.AgentRegistry");
        assertSame(common, agent.getClassLoader());
        assertSame(common, registry.getClassLoader());
        // The Voboost tab customer (agent id "settings") owns the whole
        // settings package in the Setting target DEX; the removed settings-test
        // experiment is absent from every module.
        assertThrows(
                ClassNotFoundException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        common.loadClass("ru.voboost.agents.settings.SettingsAgent");
                    }
                });

        Class<?> settingsAgent = setting.loadClass("ru.voboost.agents.settings.SettingsAgent");
        assertSame(setting, settingsAgent.getClassLoader());
        assertSame(agent, settingsAgent.getInterfaces()[0]);
        // The customer-side mutation facade ships in the common dex so that
        // every module (settings, ui-qinggan, logs, ...) shares one ABI.
        assertSame(common, setting.loadClass("ru.voboost.agents.AgentEvents").getClassLoader());
        for (String className : settingNames) {
            assertSame(setting, setting.loadClass(className).getClassLoader(), className);
        }
        // The logs diagnostics contributor ships in its own target DEX module,
        // never in the settings module or in core — but only when the generated
        // catalog selects it: the release set excludes unstable agents (user
        // decision 2026-10-02), so the module exists only under
        // voboostAgentSet=development.
        org.json.JSONObject manifest =
                new org.json.JSONObject(
                        new String(
                                Files.readAllBytes(Paths.get("build/agents.json")),
                                StandardCharsets.UTF_8));
        Set<String> logsNames = names(placement, "agent-logs.dex");
        if (manifestAgentIds(manifest).contains("logs")) {
            PartitionLoader logs = new PartitionLoader(common, classes, logsNames);
            assertSame(logs, logs.loadClass("ru.voboost.agents.logs.LogsAgent").getClassLoader());
        } else {
            assertTrue(
                    logsNames.isEmpty(),
                    "agent-logs.dex must stay out of the stable-only release payload");
        }
        assertThrows(
                ClassNotFoundException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        setting.loadClass("ru.voboost.agents.logs.LogsAgent");
                    }
                });

        // The ui-qinggan executor module: entry class and the family
        // materializer package land in its shared module DEX, and the ABI
        // stays in core.
        Set<String> uiSettingNames = names(placement, UI_SETTING_DEX);
        PartitionLoader uiSetting = new PartitionLoader(common, classes, uiSettingNames);
        Class<?> uiAgent = uiSetting.loadClass("ru.voboost.ui.qinggan.QingganExecutor");
        assertSame(uiSetting, uiAgent.getClassLoader());
        Class<?> executorAbi = common.loadClass("ru.voboost.agents.AgentExecutor");
        assertTrue(executorAbi.isAssignableFrom(uiAgent));
        assertSame(
                uiSetting, uiSetting.loadClass("ru.voboost.ui.qinggan.Composer").getClassLoader());
        assertTrue(uiSettingNames.contains("ru.voboost.ui.qinggan.Section"));
        assertTrue(!uiSettingNames.contains("ru.voboost.ui.State"));
        assertThrows(
                ClassNotFoundException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        common.loadClass("ru.voboost.ui.qinggan.Composer");
                    }
                });

        Map<String, Set<String>> modules = moduleNames(placement);
        assertEquals(expectedModuleDexes(manifest), modules.keySet());
        for (Map.Entry<String, Set<String>> module : modules.entrySet()) {
            PartitionLoader loader = new PartitionLoader(common, classes, module.getValue());
            for (String className : module.getValue()) {
                assertSame(loader, loader.loadClass(className).getClassLoader(), module.getKey());
            }
            String sibling = siblingClass(modules, module.getKey(), module.getValue());
            if (sibling != null) {
                assertThrows(
                        ClassNotFoundException.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                loader.loadClass(sibling);
                            }
                        },
                        module.getKey());
            }
        }
    }

    /**
     * The module DEX set must match the release roster exactly: one DEX per
     * selected logical agent or executor, derived from the generated catalog.
     */
    private static Set<String> expectedModuleDexes(org.json.JSONObject document)
            throws org.json.JSONException {
        org.json.JSONArray agents = document.getJSONArray("agents");
        Set<String> dexes = new HashSet<>();
        for (int index = 0; index < agents.length(); index++) {
            org.json.JSONArray targets = agents.getJSONObject(index).getJSONArray("targets");
            for (int target = 0; target < targets.length(); target++) {
                org.json.JSONObject row = targets.getJSONObject(target);
                if ("android".equals(row.getString("platform"))) dexes.add(row.getString("file"));
            }
        }
        return dexes;
    }

    private static Set<String> manifestAgentIds(org.json.JSONObject document)
            throws org.json.JSONException {
        org.json.JSONArray agents = document.getJSONArray("agents");
        Set<String> ids = new HashSet<>();
        for (int index = 0; index < agents.length(); index++) {
            ids.add(agents.getJSONObject(index).getString("id"));
        }
        return ids;
    }

    private static Map<String, Set<String>> moduleNames(List<String> placement) {
        Map<String, Set<String>> result = new LinkedHashMap<>();
        for (String line : placement) {
            String[] fields = line.split("\\t");
            if (fields.length != 2 || fields[0].equals("agent-common.dex")) continue;
            Set<String> names = result.get(fields[0]);
            if (names == null) {
                names = new HashSet<>();
                result.put(fields[0], names);
            }
            names.add(fields[1].substring(1, fields[1].length() - 1).replace('/', '.'));
        }
        return result;
    }

    private static String siblingClass(
            Map<String, Set<String>> modules, String current, Set<String> owned) {
        for (Map.Entry<String, Set<String>> candidate : modules.entrySet()) {
            if (candidate.getKey().equals(current)) continue;
            for (String className : candidate.getValue()) {
                if (!owned.contains(className)) return className;
            }
        }
        return null;
    }

    private static Set<String> names(List<String> placement, String dex) {
        Set<String> result = new HashSet<>();
        for (String line : placement) {
            String[] fields = line.split("\\t");
            if (fields.length != 2 || !fields[0].equals(dex)) continue;
            String descriptor = fields[1];
            assertTrue(descriptor.startsWith("L") && descriptor.endsWith(";"));
            result.add(descriptor.substring(1, descriptor.length() - 1).replace('/', '.'));
        }
        return result;
    }

    private static final class PartitionLoader extends ClassLoader {
        private final Path classes;
        private final Set<String> owned;

        PartitionLoader(ClassLoader parent, Path classes, Set<String> owned) {
            super(parent);
            this.classes = classes;
            this.owned = owned;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (this) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null && name.startsWith("ru.voboost.")) {
                    if (owned.contains(name)) {
                        loaded = findClass(name);
                    } else if (getParent() instanceof PartitionLoader) {
                        loaded = getParent().loadClass(name);
                    } else {
                        throw new ClassNotFoundException(name);
                    }
                }
                if (loaded == null) loaded = super.loadClass(name, false);
                if (resolve) resolveClass(loaded);
                return loaded;
            }
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (!owned.contains(name)) throw new ClassNotFoundException(name);
            Path path = classes.resolve(name.replace('.', '/') + ".class");
            try {
                byte[] bytes = Files.readAllBytes(path);
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException failure) {
                throw new ClassNotFoundException(name, failure);
            }
        }
    }
}
