package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherAppsScreenMutationTest {
    @Test
    void commitPreservesOrderBeforeOwnershipAndSkipsUnchangedPreference() throws Throwable {
        List<String> events = new ArrayList<>();
        RecordingGuard guard = new RecordingGuard(events);
        RecordingOrderWriter orders = new RecordingOrderWriter(events, true);
        RecordingOwnershipWriter ownership = new RecordingOwnershipWriter(events);
        LauncherAppsScreenMutation changed = mutation(guard, orders, ownership, "old", "new");

        changed.commit();

        assertEquals(Arrays.asList("active", "order:new", "owned:new"), events);

        events.clear();
        mutation(guard, orders, ownership, "same", new String("same")).commit();
        assertEquals(Arrays.asList("active", "owned:new"), events);
    }

    @Test
    void activeFenceAndOrderFailurePreventOwnershipMutation() {
        List<String> events = new ArrayList<>();
        RecordingGuard guard = new RecordingGuard(events);
        guard.failure = new IllegalStateException("stopped");
        RecordingOrderWriter orders = new RecordingOrderWriter(events, true);
        RecordingOwnershipWriter ownership = new RecordingOwnershipWriter(events);
        IllegalStateException fenced =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                mutation(guard, orders, ownership, "old", "new").commit();
                            }
                        });
        assertEquals("stopped", fenced.getMessage());
        assertEquals(Collections.singletonList("active"), events);

        events.clear();
        guard.failure = null;
        orders.results = new boolean[] {false};
        IllegalStateException rejected =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                mutation(guard, orders, ownership, "old", "new").commit();
                            }
                        });
        assertEquals("launcher-order-commit-failed", rejected.getMessage());
        assertEquals(Arrays.asList("active", "order:new"), events);
    }

    @Test
    void ownershipCommitFailureCompensatesOrderAndRetainsCompensationDebt() {
        List<String> events = new ArrayList<>();
        RecordingGuard guard = new RecordingGuard(events);
        RecordingOrderWriter orders = new RecordingOrderWriter(events, true, false);
        RecordingOwnershipWriter ownership = new RecordingOwnershipWriter(events);
        IllegalArgumentException original = new IllegalArgumentException("ownership-failed");
        ownership.failure = original;

        IllegalArgumentException escaped =
                assertThrows(
                        IllegalArgumentException.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                mutation(guard, orders, ownership, "old", "new").commit();
                            }
                        });

        assertSame(original, escaped);
        assertEquals(Arrays.asList("active", "order:new", "owned:new", "order:old"), events);
        assertEquals(1, escaped.getSuppressed().length);
        assertEquals("launcher-order-compensation-failed", escaped.getSuppressed()[0].getMessage());
    }

    @Test
    void restoreAttemptsBothOwnershipAndOrderAndAggregatesBothFailures() throws Throwable {
        List<String> events = new ArrayList<>();
        RecordingGuard guard = new RecordingGuard(events);
        RecordingOrderWriter orders = new RecordingOrderWriter(events, false);
        RecordingOwnershipWriter ownership = new RecordingOwnershipWriter(events);
        IllegalStateException original = new IllegalStateException("ownership-restore-failed");
        ownership.failure = original;

        IllegalStateException escaped =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                mutation(guard, orders, ownership, null, "new").restore();
                            }
                        });

        assertSame(original, escaped);
        assertEquals(Arrays.asList("owned:old", "order:null"), events);
        assertEquals(1, escaped.getSuppressed().length);
        assertEquals("launcher-order-compensation-failed", escaped.getSuppressed()[0].getMessage());

        events.clear();
        ownership.failure = null;
        orders.results = new boolean[] {true};
        mutation(guard, orders, ownership, "old", "new").restore();
        assertEquals(Arrays.asList("owned:old", "order:old"), events);
    }

    @Test
    void malformedBoundaryDependenciesAreRejectedBeforeMutation() {
        List<String> events = new ArrayList<>();
        RecordingGuard guard = new RecordingGuard(events);
        RecordingOrderWriter orders = new RecordingOrderWriter(events, true);
        RecordingOwnershipWriter ownership = new RecordingOwnershipWriter(events);
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsScreenMutation(
                                null, orders, ownership, "a", "b", set("old"), set("new"));
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsScreenMutation(
                                guard, null, ownership, "a", "b", set("old"), set("new"));
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsScreenMutation(
                                guard, orders, null, "a", "b", set("old"), set("new"));
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsScreenMutation(
                                guard, orders, ownership, "a", "b", null, set("new"));
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsScreenMutation(
                                guard, orders, ownership, "a", "b", set("old"), null);
                    }
                });
        assertTrue(events.isEmpty());
    }

    private static LauncherAppsScreenMutation mutation(
            RecordingGuard guard,
            RecordingOrderWriter orders,
            RecordingOwnershipWriter ownership,
            String previous,
            String next) {
        return new LauncherAppsScreenMutation(
                guard, orders, ownership, previous, next, set("old"), set("new"));
    }

    private static Set<String> set(String value) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Collections.singleton(value)));
    }

    private static final class RecordingGuard implements LauncherAppsScreenMutation.ActiveGuard {
        private final List<String> events;
        private RuntimeException failure;

        RecordingGuard(List<String> events) {
            this.events = events;
        }

        @Override
        public void ensureActive() {
            events.add("active");
            if (failure != null) throw failure;
        }
    }

    private static final class RecordingOrderWriter
            implements LauncherAppsScreenMutation.OrderWriter {
        private final List<String> events;
        private boolean[] results;
        private int calls;

        RecordingOrderWriter(List<String> events, boolean... results) {
            this.events = events;
            this.results = results;
        }

        @Override
        public boolean write(String value) {
            events.add("order:" + value);
            return calls < results.length ? results[calls++] : true;
        }
    }

    private static final class RecordingOwnershipWriter
            implements LauncherAppsScreenMutation.OwnershipWriter {
        private final List<String> events;
        private RuntimeException failure;

        RecordingOwnershipWriter(List<String> events) {
            this.events = events;
        }

        @Override
        public void replace(Set<String> value) {
            events.add("owned:" + value.iterator().next());
            if (failure != null) throw failure;
        }
    }
}
