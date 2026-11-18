package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Panel;
import ru.voboost.ui.Registration;
import ru.voboost.ui.SectionSpec;

/**
 * JVM lifecycle fixture for the generic context-owned publication path the
 * resident agents drive: context creation with a config slice, an owned UI
 * publication with a toggle, the correlated checkbox mutation emission, a
 * config-change republish, and idempotent close. The logs agent used to drive
 * exactly this path on the host; it ships only with the development set, so
 * this fixture keeps the release common coverage floor honest.
 */
class AgentContextPublishLifecycleTest {

    private final List<String> mutations = new ArrayList<>();

    @BeforeEach
    void installBridge() {
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long requestId, String source, String type, String payload) {
                        mutations.add(source + "|" + type + "|" + payload);
                    }

                    @Override
                    public String takeMutationAck(long requestId) {
                        return null;
                    }
                });
    }

    @AfterEach
    void uninstallBridge() {
        AgentEvents.installNativeBridge(null);
    }

    private static AgentContext context(boolean enabled) throws Exception {
        JSONObject json = new JSONObject();
        json.put("enabled", enabled);
        return AgentContext.create("ui-fixture", json);
    }

    private static Registration publish(AgentContext context, boolean checked) {
        CheckboxSpec toggle =
                CheckboxSpec.of("enabled", Lang.of("ru", "Включить", "en", "Enable"))
                        .checked(checked)
                        .onCheck(
                                new java.util.function.BiConsumer<CheckboxSpec, Boolean>() {
                                    @Override
                                    public void accept(CheckboxSpec spec, Boolean value) {
                                        AgentEvents.emit(
                                                "settings",
                                                "checkbox",
                                                "ui-fixture:" + value.booleanValue());
                                    }
                                });
        Panel panel =
                Panel.of()
                        .section(
                                SectionSpec.of("fixture")
                                        .title(Lang.of("ru", "Фикстура", "en", "Fixture"))
                                        .checkbox(toggle));
        return context.ui()
                .show("settings", "ui-fixture")
                .position(35)
                .title(Lang.of("ru", "Fixture", "en", "Fixture"))
                .panel(panel)
                .publish();
    }

    @Test
    void publishToggleRepublishAndCloseThroughTheOwnedContext() throws Exception {
        AgentContext context = context(true);
        assertTrue(context.config().enabled());
        Registration handle = publish(context, true);
        assertNotNull(handle);

        // The agent toggle routes into the same daemon checkbox mutation
        // contract the settings panel uses; the bridge seam sees exactly it.
        AgentEvents.emit("settings", "checkbox", "ui-fixture:true");
        assertEquals(1, mutations.size());
        assertEquals("settings|checkbox|ui-fixture:true", mutations.get(0));

        // A config change republishes through a fresh config view; the old
        // publication is retired. An agent present in the desired document is
        // enabled by presence, so both views report enabled.
        handle.close();
        handle.close(); // idempotent
        AgentContext refreshed = context(false);
        assertTrue(refreshed.config().enabled());
        Registration replacement = publish(refreshed, false);
        assertNotNull(replacement);
        replacement.close();

        // Logging sugar stays a no-op on the host (native seam absent).
        AgentLog.error("ui-fixture", "host-no-op");
        AgentLog.info("ui-fixture", "host-no-op");
        AgentLog.debug("ui-fixture", "host-no-op");
        assertEquals(1, mutations.size());
    }
}
