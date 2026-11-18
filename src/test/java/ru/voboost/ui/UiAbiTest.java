package ru.voboost.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

/** JVM tests for the ru.voboost.ui ABI: Lang, Show validation, State, Events. */
class UiAbiTest {
    private static final Set<String> OWNERS = new HashSet<>(Collections.singletonList("t-abc"));

    @Test
    void disclosureAndCheckboxHaveIndependentStrictEventsAndRetireTogether() {
        final int[] checks = {0};
        final int[] expands = {0};
        CheckboxSpec checkbox =
                CheckboxSpec.of("application", Lang.of("en", "Application"))
                        .onCheck(
                                new java.util.function.BiConsumer<CheckboxSpec, Boolean>() {
                                    @Override
                                    public void accept(CheckboxSpec field, Boolean value) {
                                        checks[0]++;
                                    }
                                })
                        .onExpand(
                                new java.util.function.BiConsumer<CheckboxSpec, Boolean>() {
                                    @Override
                                    public void accept(CheckboxSpec field, Boolean value) {
                                        expands[0]++;
                                    }
                                });
        Registration registration =
                new Show("disclosure-test", "settings", "applications")
                        .panel(Panel.of().section(SectionSpec.of("apps").checkbox(checkbox)))
                        .publish();
        try {
            Events.get().emit("disclosure-test", "application", "expand:true");
            assertEquals(0, checks[0]);
            assertEquals(1, expands[0]);
            Events.get().emit("disclosure-test", "application", "false");
            assertEquals(1, checks[0]);
            assertEquals(1, expands[0]);
            Events.get().emit("disclosure-test", "application", "invalid");
            assertEquals(1, checks[0]);
            assertEquals(1, expands[0]);
        } finally {
            registration.close();
        }
        Events.get().emit("disclosure-test", "application", "expand:false");
        Events.get().emit("disclosure-test", "application", "true");
        assertEquals(1, checks[0]);
        assertEquals(1, expands[0]);
    }

    @Test
    void langResolvesOverrideThenEnglishThenFirst() {
        Lang ruEn = Lang.of("ru", "Первый", "en", "First");
        assertEquals("Первый", ruEn.resolve("ru"));
        assertEquals("First", ruEn.resolve("zh"));
        Lang ruOnly = Lang.of("ru", "Только");
        assertEquals("Только", ruOnly.resolve("en"));
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        Lang.of("ru");
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        Lang.of("ru", "a", "ru", "b");
                    }
                });
    }

    @Test
    void publishInstallsTabMountAndWiresSugarListeners() {
        final AtomicReference<String> got = new AtomicReference<>();
        RadioSpec radio =
                RadioSpec.of("mode")
                        .option("first", Lang.of("ru", "Первый", "en", "First"))
                        .option("second", Lang.of("ru", "Второй", "en", "Second"))
                        .selected("first")
                        .onValueChange(
                                new java.util.function.BiConsumer<RadioSpec, String>() {
                                    @Override
                                    public void accept(RadioSpec r, String v) {
                                        got.set(v);
                                        assertEquals("second", r.selected());
                                    }
                                });
        Panel panel =
                Panel.of()
                        .section(
                                SectionSpec.of("prototype")
                                        .title(Lang.of("ru", "Прототип", "en", "Prototype"))
                                        .radio(radio));
        Registration handle =
                new Show("t-abc", "settings", "voboost").position(10).panel(panel).publish();
        try {
            List<Mount> mounts = State.get().latest();
            assertEquals(1, mounts.size());
            Mount mount = mounts.get(0);
            assertTrue(mount.ownsTab());
            assertEquals("settings", mount.surface());
            assertEquals("voboost", mount.tab());
            assertEquals(10, mount.position());
            Events.get().emit("t-abc", "mode", "second");
            assertEquals("second", got.get());
            // Render passes never emit; a foreign owner key does not dispatch.
            Events.get().emit("t-abc", "other", "x");
            assertEquals("second", got.get());
        } finally {
            handle.close();
        }
        assertTrue(State.get().latest().isEmpty());
    }

    @Test
    void publishRejectsInvalidMounts() {
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new Show("t-abc", "settings", "voboost").publish();
                    }
                });
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new Show("t-abc", "nowhere", "voboost").panel(Panel.of()).publish();
                    }
                });
        // anchor mode requires field content
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new Show("t-abc", "settings", "drv")
                                .anchor("drive_mode_tip_container")
                                .publish();
                    }
                });
        // payload only with ButtonSpec
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new Show("t-abc", "vehiclesetting", "drv")
                                .anchor("tip")
                                .payload("outing-config")
                                .field(
                                        RadioSpec.of("mode")
                                                .option("a", Lang.of("en", "A"))
                                                .option("b", Lang.of("en", "B")))
                                .publish();
                    }
                });
        // duplicate field keys inside a section
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new Show("t-abc", "settings", "dup")
                                .section(
                                        SectionSpec.of("s")
                                                .checkbox(CheckboxSpec.of("x", Lang.of("en", "X")))
                                                .checkbox(CheckboxSpec.of("x", Lang.of("en", "Y"))))
                                .publish();
                    }
                });
        // radio with one option
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new Show("t-abc", "settings", "one")
                                .section(
                                        SectionSpec.of("s")
                                                .radio(
                                                        RadioSpec.of("mode")
                                                                .option("a", Lang.of("en", "A"))))
                                .publish();
                    }
                });
    }

    @Test
    void fieldKeysCoverSectionsAndFields() {
        SectionSpec section =
                SectionSpec.of("s")
                        .checkbox(CheckboxSpec.of("c1", Lang.of("en", "C1")))
                        .button(ButtonSpec.of("b1", Lang.of("en", "B1")));
        Mount mount =
                new Show("t-abc", "settings", "anchor-test")
                        .anchor("some_node")
                        .field(section)
                        .toMount();
        List<String> keys = new ArrayList<>();
        keys.add(section.key());
        for (Field f : section.fields()) {
            keys.add(keyOf(f));
        }
        assertEquals(keys, mount.fieldKeys());
    }

    private static String keyOf(Field f) {
        if (f instanceof CheckboxSpec) {
            return ((CheckboxSpec) f).key();
        }
        if (f instanceof RadioSpec) {
            return ((RadioSpec) f).key();
        }
        return ((ButtonSpec) f).key();
    }

    @Test
    void sectionHeaderCheckboxUsesTheSameEventLifecycleAsRows() {
        final java.util.concurrent.atomic.AtomicInteger calls =
                new java.util.concurrent.atomic.AtomicInteger();
        final AtomicReference<Boolean> value = new AtomicReference<>();
        CheckboxSpec checkbox =
                CheckboxSpec.of("all-installed", Lang.of("en", "Installed apps"))
                        .checked(true)
                        .onCheck(
                                new java.util.function.BiConsumer<CheckboxSpec, Boolean>() {
                                    @Override
                                    public void accept(CheckboxSpec field, Boolean checked) {
                                        calls.incrementAndGet();
                                        value.set(checked);
                                    }
                                });
        Registration handle =
                new Show("t-abc", "settings", "applications")
                        .panel(
                                Panel.of()
                                        .section(
                                                SectionSpec.of("installed")
                                                        .title(Lang.of("en", "Installed apps"))
                                                        .headerCheckbox(checkbox)))
                        .publish();
        Events.get().emit("t-abc", "all-installed", "false");
        assertEquals(Boolean.FALSE, value.get());
        assertEquals(1, calls.get());
        handle.close();
        Events.get().emit("t-abc", "all-installed", "true");
        assertEquals(1, calls.get());
    }
}
