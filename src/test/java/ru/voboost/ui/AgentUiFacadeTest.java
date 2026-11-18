package ru.voboost.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;

/**
 * JVM tests for the ctx.ui() facade: owner binding of {@link
 * AgentUi#forOwner(String)}, publish into {@link State}, and the Events
 * delegation of {@link AgentUi#on}.
 */
class AgentUiFacadeTest {
    @Test
    void forOwnerBindsShowOwnerAndPublishesIntoState() throws Exception {
        AgentUi ui = AgentUi.forOwner("t-facade");
        Registration handle =
                ui.show("settings", "logs")
                        .position(35)
                        .section(
                                SectionSpec.of("logs")
                                        .title(Lang.of("ru", "Журналы", "en", "Logs"))
                                        .checkbox(
                                                CheckboxSpec.of(
                                                                "enabled",
                                                                Lang.of(
                                                                        "ru",
                                                                        "Включить журналы",
                                                                        "en",
                                                                        "Enable logs"))
                                                        .checked(true)))
                        .publish();
        try {
            List<Mount> mounts = State.get().latest();
            assertEquals(1, mounts.size());
            Mount mount = mounts.get(0);
            assertEquals("t-facade", mount.owner());
            assertEquals("settings", mount.surface());
            assertEquals("logs", mount.tab());
            assertEquals(35, mount.position());
            assertTrue(mount.ownsTab());
            SectionSpec section = mount.panel().sections().get(0);
            assertEquals("logs", section.key());
            CheckboxSpec checkbox = (CheckboxSpec) section.fields().get(0);
            assertTrue(checkbox.checked());
        } finally {
            handle.close();
        }
        assertTrue(State.get().latest().isEmpty());
    }

    @Test
    void facadeOnDelegatesToEvents() {
        AgentUi ui = AgentUi.forOwner("t-facade");
        final AtomicReference<String> got = new AtomicReference<>();
        Registration handle =
                ui.on(
                        "t-facade",
                        "enabled",
                        new java.util.function.Consumer<String>() {
                            @Override
                            public void accept(String value) {
                                got.set(value);
                            }
                        });
        try {
            Events.get().emit("t-facade", "enabled", "false");
            assertEquals("false", got.get());
            // Foreign owner/key pairs do not dispatch.
            Events.get().emit("other", "enabled", "true");
            assertEquals("false", got.get());
        } finally {
            handle.close();
        }
        Events.get().emit("t-facade", "enabled", "true");
        assertEquals("false", got.get());
    }

    @Test
    void agentContextUiIsBoundToAgentId() throws Exception {
        AgentContext context = AgentContext.create("t-ctx", new JSONObject());
        Registration handle =
                context.ui()
                        .show("settings", "logs")
                        .section(
                                SectionSpec.of("logs")
                                        .title(Lang.of("ru", "Журналы", "en", "Logs"))
                                        .checkbox(
                                                CheckboxSpec.of(
                                                        "enabled",
                                                        Lang.of("ru", "Вкл", "en", "On"))))
                        .publish();
        try {
            List<Mount> mounts = State.get().latest();
            assertEquals(1, mounts.size());
            assertEquals("t-ctx", mounts.get(0).owner());
        } finally {
            handle.close();
        }
        assertTrue(State.get().latest().isEmpty());
    }
}
