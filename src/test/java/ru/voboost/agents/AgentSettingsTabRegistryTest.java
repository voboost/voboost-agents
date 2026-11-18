package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentSettingsTabRegistryTest {
    @BeforeEach
    void reset() {
        AgentSettingsTabRegistry.resetForTest();
    }

    @AfterEach
    void clear() {
        AgentSettingsTabRegistry.resetForTest();
    }

    @Test
    void registrationRequiresDeclaredOwner() {
        // The release catalog declares no agent-owned settings tab (the only
        // declared owner, logs, ships with voboostAgentSet=development), so
        // the declared owner is built through the same package authority seam
        // AgentSettingsTabRegistry.forAgent feeds AgentSettingsTabs with.
        AgentSettingsTabs logs =
                new AgentSettingsTabs(
                        "logs", new AgentSettingsTabRegistry.Declaration("logs", 35), "Logs");
        AgentSettingsTabs settings =
                AgentContext.create("settings", new JSONObject()).settingsTabs();
        assertTrue(logs.declared());
        assertFalse(settings.declared());
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        settings.register(
                                new AgentSettingsTabRegistry.FragmentFactory() {
                                    @Override
                                    public Object create() {
                                        return new Object();
                                    }
                                });
                    }
                });

        final Object fragment = new Object();
        AgentSettingsTabRegistry.Registration handle =
                logs.register(
                        new AgentSettingsTabRegistry.FragmentFactory() {
                            @Override
                            public Object create() {
                                return fragment;
                            }
                        });
        AgentSettingsTabRegistry.Tab tab = AgentSettingsTabRegistry.find("logs");
        assertEquals("logs", tab.ownerId());
        assertSame(fragment, tab.createFragment());
        assertTrue(handle.close());
        assertNull(AgentSettingsTabRegistry.find("logs"));
    }

    @Test
    void registrationOrdersCreatesAndDetachesExtension() {
        AgentSettingsTabRegistry.Registration second = registerForTest("second", "second", 2);
        AgentSettingsTabRegistry.Registration first = registerForTest("first", "first", 1);
        assertEquals("first", AgentSettingsTabRegistry.snapshot().get(0).tag());
        assertEquals("second", AgentSettingsTabRegistry.snapshot().get(1).tag());
        assertTrue(first.close());
        assertNull(AgentSettingsTabRegistry.find("first"));
        assertTrue(second.close());
    }

    @Test
    void duplicateOrderAndReservedTagAreRejected() {
        AgentSettingsTabRegistry.Registration first = registerForTest("first", "first", 1);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        registerForTest("second", "second", 1);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentSettingsTabRegistry.Declaration("voboost", 2);
                    }
                });
        first.close();
    }

    private static AgentSettingsTabRegistry.Registration registerForTest(
            String owner, String tag, int order) {
        return AgentSettingsTabRegistry.register(
                owner,
                new AgentSettingsTabRegistry.Declaration(tag, order),
                tag,
                new AgentSettingsTabRegistry.FragmentFactory() {
                    @Override
                    public Object create() {
                        return new Object();
                    }
                });
    }
}
