package ru.voboost.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

/**
 * Review-tail A1 publication-ownership matrix: a stale registration close
 * (captured before a replacement) must not remove the replacement mount, a
 * replacement must retire exactly the previous publication's event wiring,
 * and one observer's exception must neither abort the remaining deliveries
 * nor leave the observer registered (no leak). Anonymous classes only: the
 * android.jar bootstrap forbids lambdas.
 */
class UiPublicationOwnershipTest {

    // ---- oldCloseCannotRemoveReplacement ----

    @Test
    void oldCloseCannotRemoveReplacement() {
        Registration first =
                new Show("t-own", "settings", "voboost").section(SectionSpec.of("s-one")).publish();
        assertEquals(1, countMounts("t-own"));
        assertEquals(1, State.get().latest().size());

        // The replacement publish for the same key supersedes the first one.
        Registration second =
                new Show("t-own", "settings", "voboost")
                        .position(20)
                        .section(SectionSpec.of("s-two"))
                        .publish();
        assertEquals(1, State.get().latest().size());
        assertEquals(20, State.get().latest().get(0).position());

        // The stale handle is a no-op: identity-based removal must protect
        // the newer publication of the same key.
        first.close();
        assertEquals(1, State.get().latest().size());
        assertEquals(20, State.get().latest().get(0).position());

        // The current handle still closes normally, exactly once.
        second.close();
        assertTrue(State.get().latest().isEmpty());
        second.close();
        assertTrue(State.get().latest().isEmpty());
    }

    // ---- replacementRetiresOldEventWiring ----

    @Test
    void replacementRetiresOldEventWiring() {
        final AtomicInteger firstListener = new AtomicInteger();
        final AtomicInteger secondListener = new AtomicInteger();

        Registration first =
                new Show("t-wire", "settings", null)
                        .anchor("tip_node")
                        .field(wiredCheckbox("c", firstListener))
                        .publish();
        Registration second =
                new Show("t-wire", "settings", null)
                        .anchor("tip_node")
                        .field(wiredCheckbox("c", secondListener))
                        .publish();
        assertEquals(1, State.get().latest().size());

        // The FIRST publication's wiring is retired by the replacement: its
        // listener no longer fires, only the second publication's does.
        Events.get().emit("t-wire", "c", "true");
        assertEquals(0, firstListener.get(), "the retired wiring must not fire");
        assertEquals(1, secondListener.get());

        second.close();
        Events.get().emit("t-wire", "c", "true");
        assertEquals(0, firstListener.get());
        assertEquals(1, secondListener.get(), "closed wiring must not fire");
        assertTrue(State.get().latest().isEmpty());
    }

    private CheckboxSpec wiredCheckbox(final String key, final AtomicInteger counter) {
        CheckboxSpec checkbox = CheckboxSpec.of(key, Lang.of("en", key));
        checkbox.onCheck(
                new BiConsumer<CheckboxSpec, Boolean>() {
                    @Override
                    public void accept(CheckboxSpec spec, Boolean value) {
                        counter.incrementAndGet();
                    }
                });
        return checkbox;
    }

    // ---- observerThrowDoesNotLeakUnownedMount ----

    @Test
    void observerThrowDoesNotLeakUnownedMount() {
        final AtomicInteger deliveries = new AtomicInteger();
        final AtomicBoolean secondObserverHeard = new AtomicBoolean(false);

        Consumer<List<Mount>> thrower =
                new Consumer<List<Mount>>() {
                    @Override
                    public void accept(List<Mount> mounts) {
                        deliveries.incrementAndGet();
                        if (mounts.isEmpty()) {
                            return;
                        }
                        throw new IllegalStateException("observer boom");
                    }
                };
        Registration firstObserver = State.get().observe(thrower);
        Registration secondObserver =
                State.get()
                        .observe(
                                new Consumer<List<Mount>>() {
                                    @Override
                                    public void accept(List<Mount> mounts) {
                                        if (!mounts.isEmpty()) {
                                            secondObserverHeard.set(true);
                                        }
                                    }
                                });

        // The thrower is registered first and throws on the first non-empty
        // delivery; the second observer must still see the committed list.
        Registration published =
                new Show("t-obs", "settings", "voboost").section(SectionSpec.of("s")).publish();
        try {
            assertEquals(2, deliveries.get());
            assertTrue(secondObserverHeard.get(), "the observer exception must be isolated");
        } finally {
            published.close();
            firstObserver.close();
            secondObserver.close();
        }
        assertTrue(State.get().latest().isEmpty());
    }

    private static int countMounts(String owner) {
        int count = 0;
        for (Mount mount : State.get().latest()) {
            if (owner.equals(mount.owner())) count++;
        }
        return count;
    }
}
