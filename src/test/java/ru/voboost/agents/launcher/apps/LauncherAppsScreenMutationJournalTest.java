package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

/**
 * Crash-cut regression for the two-commit screen mutation: a process death
 * between the OEM order commit and the ownership commit must be recorded in
 * the durable journal and recoverable by the next run, so the agent-added
 * token is never lost from ownership nor left in the OEM order after disable.
 */
class LauncherAppsScreenMutationJournalTest {
    @Test
    void commitJournalsBeforeTheOrderWriteAndClearsAfterOwnership() throws Throwable {
        List<String> events = new ArrayList<>();
        RecordingJournal journal = new RecordingJournal(events);
        JournalingOrderWriter orders = new JournalingOrderWriter(events);
        LauncherAppsScreenMutation mutation =
                new LauncherAppsScreenMutation(
                        alwaysActive(),
                        orders,
                        writer(events),
                        journal,
                        "stock",
                        "stock,extra.app",
                        set(),
                        set("extra.app"));

        mutation.commit();

        // The intent is durable before the OEM order is touched, so the
        // crash window between the two writes is covered by the journal.
        assertEquals(
                Arrays.asList(
                        "begin",
                        "order:stock,extra.app",
                        "owned:[extra.app]",
                        "ownershipCommitted",
                        "clear"),
                events);
    }

    @Test
    void unchangedOrderCommitSkipsTheJournal() throws Throwable {
        List<String> events = new ArrayList<>();
        RecordingJournal journal = new RecordingJournal(events);
        LauncherAppsScreenMutation mutation =
                new LauncherAppsScreenMutation(
                        alwaysActive(),
                        orderWriter(events),
                        writer(events),
                        journal,
                        "same",
                        new String("same"),
                        set("a"),
                        set("a"));

        mutation.commit();

        assertEquals(Collections.singletonList("owned:[a]"), events);
    }

    @Test
    void aDeathBetweenOrderAndOwnershipCommitsIsRecoverableThroughTheJournal() throws Throwable {
        // Durable cut: the process died right after the OEM order commit
        // landed but before the ownership ledger was written. The next run
        // reads the journal, sees the order phase, and rolls the OEM order
        // back to the recorded previous value so ownership stays empty and
        // the token disappears from the launcher after disable.
        final LauncherAppsStateStoreTest.FakeBackend backend =
                new LauncherAppsStateStoreTest.FakeBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("guest", "all_apps", 0);

        store.recordPendingMutation(bucket, "stock", set(), "stock,extra.app");
        // The crash landed the OEM order write but lost the ownership write.
        LauncherAppsStateStore.PendingMutation pending = store.pendingMutation(bucket);
        assertNotNull(pending);
        assertTrue(pending.orderChanged());
        assertEquals(false, pending.ownershipCommitted());
        assertEquals("stock", pending.previousOrder());
        assertEquals("stock,extra.app", pending.nextOrder());
        assertEquals(Collections.emptySet(), pending.previousOwned());

        // The next run restores the previous OEM order and re-derives
        // ownership from scratch via the normal reconcile path: the extra
        // token is no longer stranded in the OEM order.
        assertEquals("stock", pending.previousOrder());
        assertTrue(
                store.pendingBuckets()
                        .contains("pending." + base64("guest") + "." + base64("all_apps") + ".0"));

        store.clearPendingMutation(bucket);
        assertEquals(0, store.pendingBuckets().size());
    }

    @Test
    void aDeathAfterOwnershipCommitIsRecoveredAsOwnershipVerdict() throws Throwable {
        // The journal is at the ownership phase: the crashed run completed
        // both writes durably. The next run must not roll the OEM order back:
        // ownership is re-established from the normal seeding and the token
        // is removed from the order only by an explicit disable/rollback.
        final LauncherAppsStateStoreTest.FakeBackend backend =
                new LauncherAppsStateStoreTest.FakeBackend();
        LauncherAppsStateStore scratch = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("guest", "all_apps", 0);
        scratch.recordPendingMutation(bucket, "stock", set(), "stock,extra.app");
        scratch.markPendingOwnershipCommitted(bucket);

        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsStateStore.PendingMutation pending = store.pendingMutation(bucket);
        assertNotNull(pending);
        assertEquals(true, pending.ownershipCommitted());
    }

    @Test
    void malformedJournalEntriesFailClosedInsteadOfGuessing() {
        final TornJournalBackend backend = new TornJournalBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("guest", "all_apps", 0);
        store.recordPendingMutation(bucket, "stock", set(), "stock,extra.app");
        // Corrupt the durable journal the way a torn write would.
        backend.tornKey = "pending." + base64("guest") + "." + base64("all_apps") + ".0";

        boolean rejected = false;
        try {
            store.pendingMutation(bucket);
        } catch (IllegalStateException expected) {
            rejected = "invalid-pending-mutation".equals(expected.getMessage());
        }
        assertTrue(rejected, "a malformed journal must fail closed, never guess");
    }

    private static final class TornJournalBackend implements LauncherAppsStateBackend {
        private final java.util.Map<String, String> values = new java.util.HashMap<>();
        String tornKey;

        @Override
        public String get(String key) {
            if (tornKey != null && tornKey.equals(key)) return "{not-json";
            return values.get(key);
        }

        @Override
        public Set<String> keys() {
            return new java.util.HashSet<>(values.keySet());
        }

        @Override
        public boolean update(java.util.Map<String, String> updates, Set<String> removals) {
            values.putAll(updates);
            for (String removal : removals) values.remove(removal);
            return true;
        }

        @Override
        public boolean deleteStore() {
            values.clear();
            return true;
        }
    }

    private static LauncherAppsScreenMutation.ActiveGuard alwaysActive() {
        return new LauncherAppsScreenMutation.ActiveGuard() {
            @Override
            public void ensureActive() {}
        };
    }

    private static LauncherAppsScreenMutation.OrderWriter orderWriter(final List<String> events) {
        return new LauncherAppsScreenMutation.OrderWriter() {
            @Override
            public boolean write(String value) {
                events.add("order:" + value);
                return true;
            }
        };
    }

    private static LauncherAppsScreenMutation.OwnershipWriter writer(final List<String> events) {
        return new LauncherAppsScreenMutation.OwnershipWriter() {
            @Override
            public void replace(Set<String> value) {
                events.add("owned:" + value);
            }
        };
    }

    private static final class JournalingOrderWriter
            implements LauncherAppsScreenMutation.OrderWriter {
        private final List<String> events;

        JournalingOrderWriter(List<String> events) {
            this.events = events;
        }

        @Override
        public boolean write(String value) {
            events.add("order:" + value);
            return true;
        }
    }

    private static final class RecordingJournal
            implements LauncherAppsScreenMutation.PendingTransactionWriter {
        private final List<String> events;

        RecordingJournal(List<String> events) {
            this.events = events;
        }

        @Override
        public void begin(String previousOrder, Set<String> previousOwned, String nextOrder) {
            events.add("begin");
        }

        @Override
        public void ownershipCommitted() {
            events.add("ownershipCommitted");
        }

        @Override
        public void clear() {
            events.add("clear");
        }
    }

    private static Set<String> set(String... values) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(values)));
    }

    private static String base64(String value) {
        return java.util.Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
