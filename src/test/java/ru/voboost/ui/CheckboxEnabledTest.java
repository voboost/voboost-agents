package ru.voboost.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;

class CheckboxEnabledTest {
    @Test
    void disabledRowsAndHeadersRejectEventsAndDefaultRemainsEnabled() {
        final AtomicInteger actions = new AtomicInteger();
        CheckboxSpec row =
                CheckboxSpec.of("row", Lang.of("en", "Row"))
                        .enabled(false)
                        .onCheck(
                                new java.util.function.BiConsumer<CheckboxSpec, Boolean>() {
                                    public void accept(CheckboxSpec field, Boolean value) {
                                        actions.incrementAndGet();
                                    }
                                });
        CheckboxSpec header =
                CheckboxSpec.of("header", Lang.of("en", "Header"))
                        .enabled(false)
                        .onCheck(
                                new java.util.function.BiConsumer<CheckboxSpec, Boolean>() {
                                    public void accept(CheckboxSpec field, Boolean value) {
                                        actions.incrementAndGet();
                                    }
                                });
        SectionSpec section =
                SectionSpec.of("section")
                        .title(Lang.of("en", "Section"))
                        .headerCheckbox(header)
                        .checkbox(row);
        Registration registration =
                AgentContext.create("checkbox-enabled-test", new JSONObject())
                        .ui()
                        .show("settings", "checkbox-enabled")
                        .panel(Panel.of().section(section))
                        .publish();
        try {
            Events.get().emit("checkbox-enabled-test", "row", "true");
            Events.get().emit("checkbox-enabled-test", "header", "true");
            assertEquals(0, actions.get());
            row.enabled(true);
            header.enabled(true);
            Events.get().emit("checkbox-enabled-test", "row", "true");
            Events.get().emit("checkbox-enabled-test", "header", "true");
            assertEquals(2, actions.get());
            assertTrue(CheckboxSpec.of("default", Lang.of("en", "Default")).enabled());
        } finally {
            registration.close();
        }
    }
}
