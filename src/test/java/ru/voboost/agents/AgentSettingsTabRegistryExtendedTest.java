package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * JVM tests for the declaration/token validation matrix of {@link
 * AgentSettingsTabRegistry}, the voboost-tab registration path, listener
 * fan-out failure handling (attach rollback and close rollback), and the
 * snapshot ordering/unmodifiability contract. Extends
 * AgentSettingsTabRegistryTest, which owns the declared-owner admission gates.
 */
class AgentSettingsTabRegistryExtendedTest {
    @BeforeEach
    void reset() {
        AgentSettingsTabRegistry.resetForTest();
    }

    @AfterEach
    void clear() {
        AgentSettingsTabRegistry.resetForTest();
    }

    @Test
    void declarationValidatesTagShapeOrderAndReservedName() {
        assertDeclarationFails(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentSettingsTabRegistry.Declaration(null, 1);
                    }
                });
        assertDeclarationFails(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentSettingsTabRegistry.Declaration("", 1);
                    }
                });
        assertDeclarationFails(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentSettingsTabRegistry.Declaration("Bad Tag", 1);
                    }
                });
        assertDeclarationFails(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentSettingsTabRegistry.Declaration("1starts-with-digit", 1);
                    }
                });
        assertDeclarationFails(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentSettingsTabRegistry.Declaration("under_score", 1);
                    }
                });
        StringBuilder tooLong = new StringBuilder();
        for (int index = 0; index < 65; index++) tooLong.append('a');
        assertDeclarationFails(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentSettingsTabRegistry.Declaration(tooLong.toString(), 1);
                    }
                });
        assertDeclarationFails(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentSettingsTabRegistry.Declaration("valid-tag", 0);
                    }
                });
        assertDeclarationFails(
                new Executable() {
                    @Override
                    public void execute() {
                        new AgentSettingsTabRegistry.Declaration("valid-tag", 65);
                    }
                });
        // boundary orders are accepted
        assertEquals(1, new AgentSettingsTabRegistry.Declaration("lower-bound", 1).order);
        assertEquals(64, new AgentSettingsTabRegistry.Declaration("upper-bound", 64).order);
    }

    @Test
    void tabRejectsMissingContentAndExposesItsDeclaration() {
        final AgentSettingsTabRegistry.FragmentFactory factory = factory();
        assertTabFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.register("owner", null, "title", factory);
                    }
                });
        assertTabFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.register(
                                "owner", declaration("tag"), null, factory);
                    }
                });
        assertTabFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.register("owner", declaration("tag"), "", factory);
                    }
                });
        assertTabFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.register(
                                "owner", declaration("tag"), "title", null);
                    }
                });
        // an invalid owner token fails before any publication
        assertTabFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.register(
                                "Owner", declaration("tag"), "title", factory);
                    }
                });

        AgentSettingsTabRegistry.Registration handle =
                AgentSettingsTabRegistry.register("owner", declaration("shown"), "Shown", factory);
        AgentSettingsTabRegistry.Tab tab = AgentSettingsTabRegistry.find("shown");
        assertNotNull(tab);
        assertEquals("owner", tab.ownerId());
        assertEquals("shown", tab.tag());
        assertEquals("Shown", tab.title());
        assertEquals(7, tab.order());
        assertTrue(handle.close());
        assertTrue(handle.close(), "close is idempotent");
        assertNull(AgentSettingsTabRegistry.find("shown"));
    }

    @Test
    void missingFragmentFailsClosedOnCreation() {
        AgentSettingsTabRegistry.Registration handle =
                AgentSettingsTabRegistry.register(
                        "owner",
                        declaration("null-factory"),
                        "Null",
                        new AgentSettingsTabRegistry.FragmentFactory() {
                            @Override
                            public Object create() {
                                return null;
                            }
                        });
        AgentSettingsTabRegistry.Tab tab = AgentSettingsTabRegistry.find("null-factory");
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        tab.createFragment();
                    }
                });
        assertTrue(handle.close());
    }

    @Test
    void voboostTabRegistrationValidatesOwnerAndContent() {
        assertVoboostFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.registerVoboostTab(
                                null, "host-tab", 1, "T", factory());
                    }
                });
        assertVoboostFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.registerVoboostTab(
                                "", "host-tab", 1, "T", factory());
                    }
                });
        assertVoboostFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.registerVoboostTab(
                                "settings", null, 1, "T", factory());
                    }
                });
        assertVoboostFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.registerVoboostTab(
                                "settings", "", 1, "T", factory());
                    }
                });
        assertVoboostFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.registerVoboostTab(
                                "settings", "host-tab", 1, "T", null);
                    }
                });
        assertVoboostFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.registerVoboostTab(
                                "settings", "host-tab", 1, null, factory());
                    }
                });
        // the host path skips the catalog-declaration requirement but still
        // passes the same declaration token/order admission as agents do
        AgentSettingsTabRegistry.Registration host =
                AgentSettingsTabRegistry.registerVoboostTab(
                        "settings", "host-tab", 1, "Host", factory());
        AgentSettingsTabRegistry.Tab tab = AgentSettingsTabRegistry.find("host-tab");
        assertEquals("settings", tab.ownerId());
        assertEquals("Host", tab.title());
        assertVoboostFails(
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.registerVoboostTab(
                                "settings", "another", 1, "Another", factory());
                    }
                });
        assertTrue(host.close());
        assertNull(AgentSettingsTabRegistry.find("host-tab"));
    }

    @Test
    void throwingListenerRollsBackAttachAndClose() {
        final AtomicInteger notifications = new AtomicInteger();
        final boolean[] explode = {true};
        AgentSettingsTabRegistry.subscribe(
                new AgentSettingsTabRegistry.Listener() {
                    @Override
                    public void onChanged() {
                        notifications.incrementAndGet();
                        if (explode[0]) throw new IllegalStateException("controlled-listener");
                    }
                });
        // a failing listener refuses the attach and rolls the tab back
        IllegalStateException attachFailure =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                AgentSettingsTabRegistry.register(
                                        "owner", declaration("rollback"), "Rollback", factory());
                            }
                        });
        assertEquals("settings tab attach failed", attachFailure.getMessage());
        assertNull(AgentSettingsTabRegistry.find("rollback"));

        explode[0] = false;
        AgentSettingsTabRegistry.Registration handle =
                AgentSettingsTabRegistry.register(
                        "owner", declaration("rollback"), "Rollback", factory());
        explode[0] = true;
        assertFalse(handle.close(), "a failing listener refuses the detach");
        assertNotNull(
                AgentSettingsTabRegistry.find("rollback"), "the tab must survive a refused detach");
        explode[0] = false;
        assertTrue(handle.close());
        assertNull(AgentSettingsTabRegistry.find("rollback"));
        assertTrue(notifications.get() > 0);
    }

    @Test
    void listenerSubscriptionIgnoresNullAndDuplicatesAndSnapshotIsOrderedAndImmutable() {
        AgentSettingsTabRegistry.subscribe(null);
        final AtomicInteger notifications = new AtomicInteger();
        AgentSettingsTabRegistry.Listener listener =
                new AgentSettingsTabRegistry.Listener() {
                    @Override
                    public void onChanged() {
                        notifications.incrementAndGet();
                    }
                };
        AgentSettingsTabRegistry.subscribe(listener);
        AgentSettingsTabRegistry.subscribe(listener);
        AgentSettingsTabRegistry.Registration later = register("later", 9);
        assertEquals(1, notifications.get(), "a duplicate subscription must not double-notify");
        AgentSettingsTabRegistry.Registration earlier = register("earlier", 2);
        assertEquals(2, notifications.get());
        assertEquals(
                java.util.Arrays.asList("earlier", "later"),
                tags(AgentSettingsTabRegistry.snapshot()));
        assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentSettingsTabRegistry.snapshot().clear();
                    }
                });
        // unsubscribing stops the fan-out; registration still succeeds
        AgentSettingsTabRegistry.unsubscribe(listener);
        AgentSettingsTabRegistry.unsubscribe(null);
        register("silent", 11);
        assertEquals(2, notifications.get());
        assertTrue(later != null && earlier != null);
    }

    @Test
    void forAgentResolvesDeclaredCatalogTabsOnly() {
        // The release catalog declares no agent-owned settings tab (the only
        // declared owner, logs, ships with voboostAgentSet=development), so
        // forAgent resolves nothing declared for every release agent id.
        for (GeneratedAgentCatalog.Entry entry : GeneratedAgentCatalog.CHECKBOXES) {
            assertFalse(AgentSettingsTabRegistry.forAgent(entry.id).declared(), entry.id);
        }
        AgentSettingsTabs unknown = AgentSettingsTabRegistry.forAgent("ghost-agent");
        assertFalse(unknown.declared());
        // an undeclared agent cannot register: the declaration is the authority
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        unknown.register(factory());
                    }
                });
        // the declared one can, and its catalog tag becomes routable
        AgentSettingsTabs logs =
                new AgentSettingsTabs(
                        "logs", new AgentSettingsTabRegistry.Declaration("logs", 35), "Logs");
        assertTrue(logs.declared());
        AgentSettingsTabRegistry.Registration handle = logs.register(factory());
        assertNotNull(AgentSettingsTabRegistry.find("logs"));
        assertTrue(handle.close());
    }

    private static AgentSettingsTabRegistry.Registration register(String tag, int order) {
        return AgentSettingsTabRegistry.register(
                "owner", new AgentSettingsTabRegistry.Declaration(tag, order), tag, factory());
    }

    private static java.util.List<String> tags(java.util.List<AgentSettingsTabRegistry.Tab> tabs) {
        java.util.List<String> result = new java.util.ArrayList<>();
        for (AgentSettingsTabRegistry.Tab tab : tabs) result.add(tab.tag());
        return result;
    }

    private static AgentSettingsTabRegistry.Declaration declaration(String tag) {
        return new AgentSettingsTabRegistry.Declaration(tag, 7);
    }

    private static AgentSettingsTabRegistry.FragmentFactory factory() {
        return new AgentSettingsTabRegistry.FragmentFactory() {
            @Override
            public Object create() {
                return new Object();
            }
        };
    }

    private static void assertDeclarationFails(Executable executable) {
        assertThrows(IllegalArgumentException.class, executable);
    }

    private static void assertTabFails(Executable executable) {
        assertThrows(RuntimeException.class, executable);
    }

    private static void assertVoboostFails(Executable executable) {
        assertThrows(RuntimeException.class, executable);
    }
}
