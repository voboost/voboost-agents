package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherAppsStateStoreTest {
    @Test
    void failedFullOrderPhaseCommitKeepsPreviousRecoveryState() {
        FakeBackend backend = new FakeBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("owner", "all", 0);
        LauncherAppsFullOrder before =
                new LauncherAppsFullOrder(java.util.Arrays.asList("A", "H", "B"));
        LauncherAppsFullOrder after =
                new LauncherAppsFullOrder(java.util.Arrays.asList("B", "H", "A"));
        store.replaceFullOrder(bucket, before);
        store.recordPendingMutation(bucket, "A,H,B", set("A"), "B,H,A", before, after);
        backend.updateSucceeds = false;
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        store.markPendingOwnershipCommitted(bucket);
                    }
                });
        LauncherAppsStateStore restarted = new LauncherAppsStateStore(backend);
        assertEquals(before.tokens(), restarted.fullOrder(bucket).tokens());
        org.junit.jupiter.api.Assertions.assertFalse(
                restarted.pendingMutation(bucket).ownershipCommitted());
        assertEquals(after.tokens(), restarted.pendingMutation(bucket).nextFullOrder().tokens());
    }

    @Test
    void pendingJournalCommitsFullOrderAtomicallyWithOwnershipPhase() {
        FakeBackend backend = new FakeBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("guest", "all_apps", 0);
        LauncherAppsFullOrder before =
                new LauncherAppsFullOrder(java.util.Arrays.asList("A", "H", "B"));
        LauncherAppsFullOrder after =
                new LauncherAppsFullOrder(java.util.Arrays.asList("B", "H", "A"));
        store.replaceFullOrder(bucket, before);
        store.recordPendingMutation(bucket, "A,H,B", set("A"), "B,H,A", before, after);
        LauncherAppsStateStore restarted = new LauncherAppsStateStore(backend);
        assertEquals(
                before.tokens(), restarted.pendingMutation(bucket).previousFullOrder().tokens());
        assertEquals(after.tokens(), restarted.pendingMutation(bucket).nextFullOrder().tokens());
        assertEquals(before.tokens(), restarted.fullOrder(bucket).tokens());
        int beforeCommit = backend.updateAttempts;
        restarted.markPendingOwnershipCommitted(bucket);
        assertEquals(beforeCommit + 1, backend.updateAttempts);
        assertEquals(after.tokens(), restarted.fullOrder(bucket).tokens());
        assertTrue(restarted.pendingMutation(bucket).ownershipCommitted());
        restarted.clearPendingMutation(bucket);
        assertEquals(after.tokens(), restarted.fullOrder(bucket).tokens());
    }

    @Test
    void fullOrderSurvivesReconstructionAndIsIsolatedByBucket() {
        FakeBackend backend = new FakeBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey left = new LauncherAppsBucketKey("guest", "all_apps", 0);
        LauncherAppsBucketKey right = new LauncherAppsBucketKey("guest", "all_apps", 1);
        store.replaceFullOrder(
                left, new LauncherAppsFullOrder(java.util.Arrays.asList("A", "hidden", "B")));
        LauncherAppsStateStore restarted = new LauncherAppsStateStore(backend);
        assertEquals(
                java.util.Arrays.asList("A", "hidden", "B"), restarted.fullOrder(left).tokens());
        org.junit.jupiter.api.Assertions.assertNull(restarted.fullOrder(right));
        restarted.clearFullOrder(left);
        assertTrue(restarted.empty());
    }

    @Test
    void constructionValidatesWithoutCreatingDurableSchema() {
        FakeBackend backend = new FakeBackend();

        new LauncherAppsStateStore(backend);

        assertTrue(backend.values.isEmpty());
        assertEquals(0, backend.updateAttempts);
        assertEquals(0, backend.deleteAttempts);
    }

    @Test
    void firstOwnershipWriteAtomicallyPublishesSchemaAndBucket() {
        FakeBackend backend = new FakeBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("guest", "all_apps", 0);

        store.replaceOwnedTokens(bucket, set("guest.pkg"));

        assertEquals(1, backend.updateAttempts);
        assertEquals("1", backend.values.get("schemaVersion"));
        assertEquals(2, backend.values.size());
    }

    @Test
    void existingUnsupportedSchemaStillFailsBeforeMutation() {
        FakeBackend backend = new FakeBackend();
        backend.values.put("schemaVersion", "0");

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsStateStore(backend);
                    }
                });

        assertEquals(0, backend.updateAttempts);
        assertEquals("0", backend.values.get("schemaVersion"));
    }

    @Test
    void accountBucketsNeverShareOwnership() {
        FakeBackend backend = new FakeBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey guest = new LauncherAppsBucketKey("guest", "all_apps", 0);
        LauncherAppsBucketKey user = new LauncherAppsBucketKey("user", "all_apps", 0);

        store.replaceOwnedTokens(guest, set("guest.pkg"));
        store.replaceOwnedTokens(user, set("user.pkg"));

        assertEquals(set("guest.pkg"), store.ownedTokens(guest));
        assertEquals(set("user.pkg"), store.ownedTokens(user));
    }

    @Test
    void removingLastEmptyOwnershipLeavesNoVoboostPreferenceKeys() {
        FakeBackend backend = new FakeBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("guest", "all_apps", 0);

        store.replaceOwnedTokens(bucket, set("guest.pkg"));
        store.replaceOwnedTokens(bucket, java.util.Collections.<String>emptySet());

        assertTrue(store.empty());
        assertTrue(backend.values.isEmpty());
    }

    @Test
    void emptyBackingStoreDeletionFailureRemainsRetryable() {
        FakeBackend backend = new FakeBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("guest", "all_apps", 0);
        store.replaceOwnedTokens(bucket, set("guest.pkg"));
        store.replaceOwnedTokens(bucket, java.util.Collections.<String>emptySet());
        backend.deleteSucceeds = false;

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        store.deleteBackingStoreIfEmpty();
                    }
                });
        assertEquals(1, backend.deleteAttempts);

        backend.deleteSucceeds = true;
        store.deleteBackingStoreIfEmpty();
        assertEquals(2, backend.deleteAttempts);
        assertTrue(backend.deleted);
    }

    private static LinkedHashSet<String> set(String value) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        result.add(value);
        return result;
    }

    static final class FakeBackend implements LauncherAppsStateBackend {
        private final Map<String, String> values = new HashMap<>();
        private boolean deleteSucceeds = true;
        private boolean updateSucceeds = true;
        private boolean deleted;
        private int deleteAttempts;
        private int updateAttempts;

        @Override
        public String get(String key) {
            return values.get(key);
        }

        @Override
        public Set<String> keys() {
            return new HashSet<>(values.keySet());
        }

        @Override
        public boolean update(Map<String, String> updates, Set<String> removals) {
            updateAttempts++;
            if (!updateSucceeds) return false;
            Map<String, String> next = new HashMap<>(values);
            next.putAll(updates);
            for (String removal : new HashSet<String>(removals)) next.remove(removal);
            values.clear();
            values.putAll(next);
            return true;
        }

        @Override
        public boolean deleteStore() {
            deleteAttempts++;
            deleted = deleteSucceeds;
            return deleteSucceeds;
        }
    }
}
