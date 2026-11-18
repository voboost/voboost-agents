package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.settings.SettingsAgent;
import ru.voboost.ui.Mount;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

class AgentChineseAckIntegrationTest {
    @Test
    void productionAckRetainsStartupWhileSystemLocaleOwnsText() throws Exception {
        AgentRegistry.clear();
        AgentProfileState.clear();
        AgentRegistry.register(
                "settings", "com.qinggan.app.setting", AgentRegistry.factory(SettingsAgent.class));
        final List<Boolean> retained = new ArrayList<>();
        AgentRuntimeController controller =
                new AgentRuntimeController(
                        "com.qinggan.app.setting",
                        new AgentRuntimeController.AgentResolver() {
                            public Agent create(String id) {
                                return new SettingsAgent();
                            }
                        },
                        new AgentRuntimeController.StatusPublisher() {
                            public void publish(AgentStatusDocument document) {}
                        },
                        "generation",
                        "catalog");
        Object oldController = field("controller");
        Object oldGeneration = field("generationId");
        Object oldCatalog = field("catalogSha256");
        Registration observer = null;
        java.util.Locale previousLocale = java.util.Locale.getDefault();
        try {
            set("controller", controller);
            set("generationId", "generation");
            set("catalogSha256", "catalog");
            assertTrue(AgentEntry.applyDesiredSnapshot(document("en", 1)));
            assertEquals(1, State.get().latest().size());
            observer =
                    State.get()
                            .observe(
                                    new java.util.function.Consumer<List<Mount>>() {
                                        public void accept(List<Mount> mounts) {
                                            retained.add(!mounts.isEmpty());
                                        }
                                    });
            assertTrue(AgentEntry.applyDesiredSnapshot(document("zh", 2)));
            assertFalse(
                    new org.json.JSONObject(AgentProfileState.latest().snapshotIdentity())
                            .getJSONObject("profile")
                            .has("language"));
            assertEquals(2, AgentProfileState.latest().desiredRevision());
            assertEquals(1, State.get().latest().size());
            Mount translated = State.get().latest().get(0);
            assertEquals("voboost", translated.tab());
            RadioSpec initialMode =
                    (RadioSpec) translated.panel().sections().get(0).fields().get(0);
            assertEquals("interface", initialMode.selected());
            int revision = 3;
            Agent liveSettings = AgentContextRegistry.agent("settings");
            for (String startup : new String[] {"hidden", "interface", "none"}) {
                for (String locale : new String[] {"ru", "en", "zh"}) {
                    String snapshot = document(locale, revision++, startup);
                    assertTrue(AgentEntry.applyDesiredSnapshot(snapshot));
                    assertTrue(AgentEntry.applyDesiredSnapshot(snapshot));
                    java.util.Locale.setDefault(java.util.Locale.forLanguageTag(locale));
                    assertEquals(
                            "zh".equals(locale) ? "zh" : "en",
                            ru.voboost.ui.SystemLanguage.current());
                    assertEquals(startup, AgentProfileState.latest().startup());
                    assertSame(liveSettings, AgentContextRegistry.agent("settings"));
                    assertEquals(1, State.get().latest().size());
                    RadioSpec mode =
                            (RadioSpec)
                                    State.get()
                                            .latest()
                                            .get(0)
                                            .panel()
                                            .sections()
                                            .get(0)
                                            .fields()
                                            .get(0);
                    assertEquals(startup, mode.selected());
                    assertEquals(
                            ru.voboost.agents.settings.SettingsMenuPolicy.startupDescription(
                                    startup, locale),
                            mode.description().resolve(locale));
                }
            }
            assertTrue(retained.size() >= 2);
            for (Boolean value : retained) assertTrue(value, "valid ACK must not withdraw the tab");
            org.json.JSONObject legacy = new org.json.JSONObject(document("en", revision));
            legacy.getJSONObject("profile").put("language", "en");
            AgentPlanUpdate invalid =
                    AgentPlan.parse(
                            legacy.toString().getBytes("UTF-8"),
                            AgentRegistry.ids(),
                            "generation",
                            "catalog");
            assertTrue(invalid instanceof AgentPlanUpdate.InvalidDesiredAgents);
        } finally {
            java.util.Locale.setDefault(previousLocale);
            if (observer != null) observer.close();
            controller.close();
            set("controller", oldController);
            set("generationId", oldGeneration);
            set("catalogSha256", oldCatalog);
            AgentRegistry.clear();
            AgentProfileState.clear();
        }
    }

    private static String document(String language, int revision) {
        return document(language, revision, "interface");
    }

    private static String document(String language, int revision, String startup) {
        return "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\","
                + "\"documentGeneration\":"
                + revision
                + ",\"uninstallCleanup\":false,"
                + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},"
                + "\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                + "\"profile\":{\"startup\":\""
                + startup
                + "\",\"entries\":[]}}";
    }

    private static Object field(String name) throws Exception {
        Field field = AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static void set(String name, Object value) throws Exception {
        Field field = AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}
