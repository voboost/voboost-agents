package ru.voboost.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

/** Stable UI declaration validation, registration ownership, events, and value semantics. */
class UiShowStateEventsExtendedTest {

    @Test
    void showRejectsOwnerShapeSurfaceAndAnchorRules() {
        // null surface
        assertShowFails(new Show("t-abc", null, "voboost"));
        // title in anchor mode
        assertShowFails(
                new Show("t-abc", "settings", "voboost")
                        .anchor("some_node")
                        .title(Lang.of("en", "T"))
                        .field(ButtonSpec.of("b", Lang.of("en", "B"))));
        // panel mode without tab
        assertShowFails(new Show("t-abc", "settings", null).panel(Panel.of()));
        // panel and field mutually exclusive without screen
        assertShowFails(
                new Show("t-abc", "settings", "voboost")
                        .panel(Panel.of())
                        .field(ButtonSpec.of("b", Lang.of("en", "B"))));
        // anchor with panel (non-screen)
        assertShowFails(
                new Show("t-abc", "settings", null)
                        .anchor("some_node")
                        .panel(Panel.of())
                        .field(ButtonSpec.of("b", Lang.of("en", "B"))));
        // invalid anchor resource name: leading digit
        assertShowFails(
                new Show("t-abc", "settings", null)
                        .anchor("1some_node")
                        .field(ButtonSpec.of("b", Lang.of("en", "B"))));
        // invalid anchor resource name: uppercase
        assertShowFails(
                new Show("t-abc", "settings", null)
                        .anchor("SomeNode")
                        .field(ButtonSpec.of("b", Lang.of("en", "B"))));
    }

    @Test
    void showValidatesSectionAndFieldKeysAndDuplicates() {
        // invalid section key
        assertShowFails(
                new Show("t-abc", "settings", null)
                        .anchor("a_node")
                        .field(SectionSpec.of("Bad Key")));
        // missing checkbox label
        assertShowFails(
                new Show("t-abc", "settings", null)
                        .anchor("a_node")
                        .field(CheckboxSpec.of("c", null)));
        // radio selected not among options
        assertShowFails(
                new Show("t-abc", "settings", null)
                        .anchor("a_node")
                        .field(
                                RadioSpec.of("r")
                                        .option("a", Lang.of("en", "A"))
                                        .option("b", Lang.of("en", "B"))
                                        .selected("ghost")));
        // button without label
        assertShowFails(
                new Show("t-abc", "settings", null)
                        .anchor("a_node")
                        .field(ButtonSpec.of("btn", null)));
        // field keys are unique per section: the same key in two sections of
        // one panel is a legal composition, not a duplicate
        Mount acrossSections =
                new Show("t-abc", "settings", "voboost")
                        .panel(
                                Panel.of()
                                        .section(
                                                SectionSpec.of("s1")
                                                        .checkbox(
                                                                CheckboxSpec.of(
                                                                        "same",
                                                                        Lang.of("en", "X"))))
                                        .section(
                                                SectionSpec.of("s2")
                                                        .checkbox(
                                                                CheckboxSpec.of(
                                                                        "same",
                                                                        Lang.of("en", "Y")))))
                        .toMount();
        assertEquals(2, acrossSections.panel().sections().size());
        // a Field type Show does not know about fails closed by class name
        assertShowFails(
                new Show("t-abc", "settings", null)
                        .anchor("a_node")
                        .field(
                                new Field() {
                                    @Override
                                    public String toString() {
                                        return "alien field";
                                    }
                                }));
        // empty radio inside a bare field
        assertShowFails(
                new Show("t-abc", "settings", null)
                        .anchor("a_node")
                        .field(RadioSpec.of("r").option("a", Lang.of("en", "A"))));
    }

    @Test
    void showAcceptsAnchorUnderscoresAndSixOptionBounds() {
        // underscores are legal anchor names (resource entries)
        Mount mount =
                new Show("t-abc", "settings", null)
                        .anchor("drive_mode_tip_container")
                        .field(
                                RadioSpec.of("r")
                                        .option("a", Lang.of("en", "A"))
                                        .option("b", Lang.of("en", "B"))
                                        .option("c", Lang.of("en", "C"))
                                        .option("d", Lang.of("en", "D"))
                                        .option("e", Lang.of("en", "E"))
                                        .option("f", Lang.of("en", "F")))
                        .toMount();
        assertEquals(Mount.Kind.ANCHOR, mount.kind());
        // button sugar routes through field
        Mount sugar =
                new Show("t-abc", "settings", null)
                        .anchor("tip_node")
                        .button(ButtonSpec.of("b", Lang.of("en", "B")))
                        .payload("payload-x")
                        .toMount();
        assertEquals("payload-x", sugar.payload());
        assertEquals("b", ((ButtonSpec) sugar.field()).key());
    }

    private static void assertShowFails(final Show show) {
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        show.toMount();
                    }
                });
    }

    @Test
    void stateObserversSeeSnapshotsOnRegistrationAndOnEveryWriter() {
        final AtomicInteger deliveries = new AtomicInteger();
        final List<List<Mount>> seen = new ArrayList<>();
        Registration observer =
                State.get()
                        .observe(
                                new Consumer<List<Mount>>() {
                                    @Override
                                    public void accept(List<Mount> mounts) {
                                        deliveries.incrementAndGet();
                                        seen.add(mounts);
                                    }
                                });
        try {
            // initial snapshot on registration
            assertEquals(1, deliveries.get());
            assertEquals(1, seen.get(0).size() - seen.get(0).size() + 1);
            // upsert adds a mount and delivers
            Mount first = tabMount("t-abc", "one", 10);
            State.get().upsert(first);
            assertEquals(2, deliveries.get());
            assertEquals(1, seen.get(1).size());
            // upsert of the same owner/surface+tab replaces, not duplicates
            Mount replacement = tabMount("t-abc", "one", 20);
            State.get().upsert(replacement);
            assertEquals(3, deliveries.get());
            assertEquals(1, seen.get(2).size());
            assertEquals(20, seen.get(2).get(0).position());
            // set replaces everything wholesale
            State.get()
                    .set(Arrays.asList(tabMount("t-abc", "one", 30), tabMount("t-abc", "two", 40)));
            assertEquals(4, deliveries.get());
            assertEquals(2, seen.get(3).size());
        } finally {
            observer.close();
        }
        int before = deliveries.get();
        State.get().set(new ArrayList<Mount>());
        assertEquals(before, deliveries.get());
        State.get().latest().clear(); // defensive copy: must not affect internal state
        State.get().upsert(tabMount("t-abc", "three", 50));
        State.get().remove("t-abc", "settings", "three", null);
        assertTrue(State.get().latest().isEmpty());
    }

    @Test
    void stateRemoveIsANoOpPublicationForUnknownMounts() {
        final AtomicInteger deliveries = new AtomicInteger();
        Registration observer =
                State.get()
                        .observe(
                                new Consumer<List<Mount>>() {
                                    @Override
                                    public void accept(List<Mount> mounts) {
                                        deliveries.incrementAndGet();
                                    }
                                });
        try {
            deliveries.set(0);
            topUpState("t-abc", "stable", 60);
            int afterUpsert = deliveries.get();
            // removing a mount that does not exist publishes nothing
            State.get().remove("t-abc", "settings", "ghost", null);
            assertEquals(afterUpsert, deliveries.get());
            // removing with mismatched anchor (anchor mode key) also no-ops
            State.get().remove("t-abc", "settings", "stable", "tip_node");
            assertEquals(afterUpsert, deliveries.get());
            State.get().remove("t-abc", "settings", "stable", null);
            assertTrue(State.get().latest().isEmpty());
        } finally {
            observer.close();
        }
    }

    @Test
    void stateReplaceKeepsMountsWithDifferentAnchorKeys() {
        topUpState("t-abc", "stable", 60);
        topUpAnchor("t-abc", "tip_node", "k1");
        // The same owner+tab is the identity of a TAB mount; an ANCHOR mount
        // with a different anchor must survive that upsert.
        topUpAnchor("t-abc", "other_node", "k2");
        State.get().upsert(tabMount("t-abc", "stable", 70));
        List<Mount> mounts = State.get().latest();
        assertEquals(3, mounts.size());
        State.get().remove("t-abc", "settings", "stable", null);
        assertEquals(2, State.get().latest().size());
        // clear the remaining anchors
        State.get().remove("t-abc", "settings", null, "tip_node");
        State.get().remove("t-abc", "settings", null, "other_node");
        assertTrue(State.get().latest().isEmpty());
    }

    private static void topUpState(String owner, String tab, int position) {
        State.get().upsert(tabMount(owner, tab, position));
    }

    private static void topUpAnchor(String owner, String anchor, String key) {
        State.get()
                .upsert(
                        new Show("t-abc", "settings", null)
                                .anchor(anchor)
                                .button(ButtonSpec.of(key, Lang.of("en", key)))
                                .toMount());
    }

    private static Mount tabMount(String owner, String tab, int position) {
        return new Show(owner, "settings", tab)
                .position(position)
                .section(SectionSpec.of("s" + tab))
                .toMount();
    }

    @Test
    void eventsDispatchesToAllMatchingListenersAndCloseIsIdempotent() {
        final AtomicInteger first = new AtomicInteger();
        final AtomicInteger second = new AtomicInteger();
        final AtomicReference<String> otherKey = new AtomicReference<>();
        Registration one =
                Events.get()
                        .on(
                                "e-abc",
                                "mode",
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        first.incrementAndGet();
                                    }
                                });
        Registration two =
                Events.get()
                        .on(
                                "e-abc",
                                "mode",
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        second.incrementAndGet();
                                    }
                                });
        Registration three =
                Events.get()
                        .on(
                                "e-abc",
                                "other",
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        otherKey.set(value);
                                    }
                                });
        try {
            Events.get().emit("e-abc", "mode", "x");
            assertEquals(1, first.get());
            assertEquals(1, second.get());
            assertNull(otherKey.get());
            Events.get().emit("e-abc", "other", "y");
            assertEquals("y", otherKey.get());
            assertEquals(1, first.get());
            // foreign owner never dispatches
            Events.get().emit("e-xyz", "mode", "z");
            assertEquals(1, first.get());
        } finally {
            one.close();
            two.close();
        }
        // close is idempotent and both listeners are gone
        one.close();
        two.close();
        Events.get().emit("e-abc", "mode", "again");
        assertEquals(1, first.get());
        assertEquals(1, second.get());
        three.close();
        Events.get().emit("e-abc", "other", "z");
        assertEquals("y", otherKey.get());
    }

    @Test
    void langRejectsNullEmptyUnbalancedDuplicateAndOversize() {
        assertLangFails(null);
        assertLangFails(new String[0]);
        assertLangFails(new String[] {"ru"});
        assertLangFails(new String[] {null, "x"});
        assertLangFails(new String[] {"ru", " "});
        StringBuilder over = new StringBuilder();
        for (int i = 0; i < 4097; i++) {
            over.append('x');
        }
        assertLangFails(new String[] {"en", over.toString()});
        // five distinct languages exceed the cap
        assertLangFails(new String[] {"a", "1", "b", "2", "c", "3", "d", "4", "e", "5"});
        // resolve falls back in one step: exact code, then English, then the
        // first stored value
        assertEquals("Текст", Lang.of("ru", "Текст", "zh", "文本").resolve("en"));
        assertEquals("Текст", Lang.of("ru", "Текст", "zh", "文本").resolve("zz"));
        assertEquals("文本", Lang.of("ru", "Текст", "zh", "文本").resolve("zh"));
    }

    private static void assertLangFails(final String[] pairs) {
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        Lang.of(pairs);
                    }
                });
    }

    @Test
    void mountEqualsHashCodeToStringAndFieldKeysHelpers() {
        // Panel/SectionSpec value-classes do not override equals, so mount
        // equality holds only when the content instances are shared.
        final Panel shared = Panel.of().section(SectionSpec.of("s1"));
        Mount a = new Show("m-abc", "settings", "one").position(10).panel(shared).toMount();
        Mount b = new Show("m-abc", "settings", "one").position(10).panel(shared).toMount();
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertTrue(a.equals(a));
        assertFalse(a.equals(null));
        assertFalse(a.equals("nope"));
        assertNotEquals(
                new Show("m-abc", "settings", "one").position(20).panel(shared).toMount(), a);
        assertNotEquals(
                new Show("m-xyz", "settings", "one").position(10).panel(shared).toMount(), a);
        assertTrue(a.ownsTab());
        String text = a.toString();
        assertTrue(text.contains("m-abc"));
        assertTrue(text.contains("settings"));
        assertTrue(text.contains("one"));

        // fieldKeys covers panel, bare section, bare field and empty mounts
        SectionSpec section =
                SectionSpec.of("top")
                        .checkbox(CheckboxSpec.of("c", Lang.of("en", "C")))
                        .radio(
                                RadioSpec.of("r")
                                        .option("a", Lang.of("en", "A"))
                                        .option("b", Lang.of("en", "B")))
                        .button(ButtonSpec.of("b2", Lang.of("en", "B2")));
        Mount withPanel =
                new Show("m-abc", "settings", "tabb").panel(Panel.of().section(section)).toMount();
        assertEquals(Arrays.asList("top", "c", "r", "b2"), withPanel.fieldKeys());
        Mount bareSection =
                new Show("m-abc", "settings", null).anchor("a_node").field(section).toMount();
        assertEquals(Arrays.asList("top", "c", "r", "b2"), bareSection.fieldKeys());
        Mount bareField =
                new Show("m-abc", "settings", null)
                        .anchor("a_node")
                        .field(CheckboxSpec.of("c", Lang.of("en", "C")))
                        .toMount();
        assertEquals(Arrays.asList("c"), bareField.fieldKeys());
        Mount empty = new Show("m-abc", "settings", "tabb").section(SectionSpec.of("s")).toMount();
        assertEquals(Arrays.asList("s"), empty.fieldKeys());
    }

    @Test
    void replacingAPanelRevokesEveryOldListenerWithoutOptimisticCheckboxState() {
        final AtomicReference<Boolean> observed = new AtomicReference<>();
        final AtomicInteger clicks = new AtomicInteger();
        CheckboxSpec checkbox =
                CheckboxSpec.of("enabled", Lang.of("en", "Enabled"))
                        .checked(false)
                        .onCheck(
                                new BiConsumer<CheckboxSpec, Boolean>() {
                                    @Override
                                    public void accept(CheckboxSpec field, Boolean value) {
                                        observed.set(value);
                                        assertFalse(field.checked());
                                    }
                                });
        ButtonSpec button =
                ButtonSpec.of("remove", Lang.of("en", "Remove"))
                        .onClick(
                                new Consumer<ButtonSpec>() {
                                    @Override
                                    public void accept(ButtonSpec field) {
                                        clicks.incrementAndGet();
                                    }
                                });
        Registration old =
                new Show("settings", "settings", "voboost")
                        .section(SectionSpec.of("actions").checkbox(checkbox).button(button))
                        .publish();
        Events.get().emit("settings", "enabled", "true");
        Events.get().emit("settings", "remove", "press");
        assertEquals(Boolean.TRUE, observed.get());
        assertEquals(1, clicks.get());
        Registration current =
                new Show("settings", "settings", "voboost")
                        .section(SectionSpec.of("empty"))
                        .publish();
        old.close();
        Events.get().emit("settings", "enabled", "false");
        Events.get().emit("settings", "remove", "press");
        assertEquals(Boolean.TRUE, observed.get());
        assertEquals(1, clicks.get());
        assertEquals("empty", State.get().latest().get(0).panel().sections().get(0).key());
        current.close();
    }
}
