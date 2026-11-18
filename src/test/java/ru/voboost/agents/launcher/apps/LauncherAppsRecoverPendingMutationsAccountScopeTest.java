package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

/**
 * review-069 R3 regression: a pending screen-mutation journal belongs to the
 * account that recorded it. Starting ANOTHER account's runtimerecovering from
 * a crash must neither apply the foreign journal to the new account's
 * preferences (even when its persisted order coincidentally equals the
 * journal's nextOrder) nor delete the journal that the owning account still
 * needs; when the owning account starts, its own recovery restores the
 * original order.
 */
class LauncherAppsRecoverPendingMutationsAccountScopeTest {

    /**
     * Minimal SharedPreferences fake: only the reader surface recovery uses
     * (getString) plus the editor write/commit the undo path drives.
     */
    private static final class FakePreferences implements android.content.SharedPreferences {
        final Map<String, String> values = new HashMap<>();
        int readCount;

        /** Crash-proxy switch: once dead, editor commits do nothing. */
        volatile boolean dead;

        @Override
        public String getString(String key, String defValue) {
            readCount++;
            String value = values.get(key);
            return value != null ? value : defValue;
        }

        @Override
        public android.content.SharedPreferences.Editor edit() {
            return new FakeEditor(this);
        }

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(values);
        }

        @Override
        public int getInt(String key, int defValue) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long getLong(String key, long defValue) {
            throw new UnsupportedOperationException();
        }

        @Override
        public float getFloat(String key, float defValue) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean contains(String key) {
            return values.containsKey(key);
        }

        @Override
        public Set<String> getStringSet(String key, Set<String> defValues) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(
                OnSharedPreferenceChangeListener listener) {}

        @Override
        public void unregisterOnSharedPreferenceChangeListener(
                OnSharedPreferenceChangeListener listener) {}

        private static final class FakeEditor implements android.content.SharedPreferences.Editor {
            private final FakePreferences owner;
            private final Map<String, Runnable> ops = new HashMap<>();

            FakeEditor(FakePreferences owner) {
                this.owner = owner;
            }

            @Override
            public android.content.SharedPreferences.Editor putString(String key, String value) {
                ops.put(
                        key,
                        new Runnable() {
                            @Override
                            public void run() {
                                owner.values.put(key, value);
                            }
                        });
                return this;
            }

            @Override
            public android.content.SharedPreferences.Editor remove(String key) {
                ops.put(
                        key,
                        new Runnable() {
                            @Override
                            public void run() {
                                owner.values.remove(key);
                            }
                        });
                return this;
            }

            @Override
            public boolean commit() {
                if (owner.dead) return false;
                for (Runnable op : ops.values()) op.run();
                return true;
            }

            @Override
            public void apply() {
                commit();
            }

            @Override
            public android.content.SharedPreferences.Editor putInt(String key, int value) {
                throw new UnsupportedOperationException();
            }

            @Override
            public android.content.SharedPreferences.Editor putLong(String key, long value) {
                throw new UnsupportedOperationException();
            }

            @Override
            public android.content.SharedPreferences.Editor putFloat(String key, float value) {
                throw new UnsupportedOperationException();
            }

            @Override
            public android.content.SharedPreferences.Editor putBoolean(String key, boolean value) {
                throw new UnsupportedOperationException();
            }

            @Override
            public android.content.SharedPreferences.Editor putStringSet(
                    String key, Set<String> values) {
                throw new UnsupportedOperationException();
            }

            @Override
            public android.content.SharedPreferences.Editor clear() {
                throw new UnsupportedOperationException();
            }
        }
    }

    private static final class RecordingBackend implements LauncherAppsStateBackend {
        final Map<String, String> values = new HashMap<>();

        @Override
        public String get(String key) {
            return values.get(key);
        }

        @Override
        public Set<String> keys() {
            return new HashSet<>(values.keySet());
        }

        @Override
        public boolean update(Map<String, String> changed, Set<String> removed) {
            for (Map.Entry<String, String> entry : changed.entrySet()) {
                values.put(entry.getKey(), entry.getValue());
            }
            for (String removedKey : removed) {
                values.remove(removedKey);
            }
            return true;
        }

        @Override
        public boolean deleteStore() {
            values.clear();
            return true;
        }
    }

    private static final class NoopHooks {}

    /**
     * Crash proxy backend: every update passes through to the wrapped
     * backend EXCEPT the one that flips the owned-tokens key, which throws —
     * emulating a process death between the undo's order write and its
     * ownership replacement.
     */
    private static final class OwnershipCrashBackend implements LauncherAppsStateBackend {
        private final LauncherAppsStateBackend wrapped;
        private final FakePreferences preferences;

        OwnershipCrashBackend(LauncherAppsStateBackend wrapped, FakePreferences preferences) {
            this.wrapped = wrapped;
            this.preferences = preferences;
        }

        @Override
        public String get(String key) {
            return wrapped.get(key);
        }

        @Override
        public Set<String> keys() {
            return wrapped.keys();
        }

        @Override
        public boolean update(Map<String, String> changed, Set<String> removed) {
            for (String changedKey : changed.keySet()) {
                if (changedKey.startsWith("owned.")) {
                    // A real process death has no catch clause: kill the
                    // preferences too so commit()'s compensation write
                    // below cannot run and rewind the order back.
                    preferences.dead = true;
                    throw new IllegalStateException("ownership-crash-proxy");
                }
            }
            for (String removedKey : removed) {
                if (removedKey.startsWith("owned.")) {
                    preferences.dead = true;
                    throw new IllegalStateException("ownership-crash-proxy");
                }
            }
            return wrapped.update(changed, removed);
        }

        @Override
        public boolean deleteStore() {
            return wrapped.deleteStore();
        }
    }

    /** Invoke the private recoverPendingMutations through the JVM test seam. */
    private static void recover(LauncherAppsRuntime runtime, LauncherAppsAccountScope account)
            throws Exception {
        Method method =
                LauncherAppsRuntime.class.getDeclaredMethod(
                        "recoverPendingMutations", LauncherAppsAccountScope.class);
        method.setAccessible(true);
        method.invoke(runtime, account);
    }

    private static LauncherAppsRuntime testRuntime(RecordingBackend backend) throws Exception {
        // JVM lifecycle-test seam constructor (cleanupOnlyTestRuntime), built
        // exactly the way LauncherAppsRuntimeTerminalFenceTest builds it: the
        // hook-transaction constructor is private, reflective invocation
        // with an empty handle list.
        java.lang.reflect.Constructor<LauncherAppsHookTransaction> constructor =
                LauncherAppsHookTransaction.class.getDeclaredConstructor(java.util.List.class);
        constructor.setAccessible(true);
        LauncherAppsHookTransaction hooks = constructor.newInstance(new java.util.ArrayList<>());
        LauncherAppsRuntime runtime = new LauncherAppsRuntime(hooks);
        Field stateField = LauncherAppsRuntime.class.getDeclaredField("stateStore");
        stateField.setAccessible(true);
        stateField.set(runtime, new LauncherAppsStateStore(backend));
        return runtime;
    }

    @Test
    void aForeignAccountsJournalIsPreservedAndNeverAppliedToAnotherAccount() throws Exception {
        RecordingBackend backend = new RecordingBackend();
        // Account A recorded an order-phase journal on screen 0.
        FakePreferences accountB = new FakePreferences();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucketA = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        store.recordPendingMutation(
                bucketA, "orig-a", new LinkedHashSet<>(java.util.Arrays.asList("pkg.a")), "next-a");
        // Preexisting journal key set, captured with the store reference.
        final String journalKey;
        {
            Set<String> before = new HashSet<>(store.pendingBuckets());
            assertEquals(1, before.size(), "journal recorded for account A");
            journalKey = before.iterator().next();
        }

        LauncherAppsRuntime runtime = testRuntime(backend);
        // Account B starts with a DIFFERENT persisted order…
        accountB.values.put("all_apps", "untouched-b");
        recover(runtime, new LauncherAppsAccountScope("account-b", accountB));

        // …and the foreign journal was neither applied nor removed.
        assertNotNull(store.pendingMutation(bucketA), "A's journal must survive B's start");
        assertEquals("untouched-b", accountB.values.get("all_apps"), "B's order must be untouched");
    }

    @Test
    void aForeignJournalIsNotAppliedEvenWhenItsNextOrderMatchesTheOtherAccountsOrder()
            throws Exception {
        RecordingBackend backend = new RecordingBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucketA = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        store.recordPendingMutation(bucketA, "orig-a", new LinkedHashSet<String>(), "next-a");

        LauncherAppsRuntime runtime = testRuntime(backend);
        // B's persisted order COINCIDENTALLY equals A's journal nextOrder —
        // the pre-R3 bug applied A's undo to B here and cleared A's journal.
        FakePreferences accountB = new FakePreferences();
        accountB.values.put("all_apps", "next-a");
        recover(runtime, new LauncherAppsAccountScope("account-b", accountB));

        assertEquals(
                "next-a",
                accountB.values.get("all_apps"),
                "B's coincidental order must be untouched");
        assertNotNull(store.pendingMutation(bucketA), "A's journal must survive B's start");
    }

    @Test
    void theOwningAccountsStartRestoresItsOriginalOrder() throws Exception {
        RecordingBackend backend = new RecordingBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucketA = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        store.recordPendingMutation(bucketA, "orig-a", new LinkedHashSet<String>(), "next-a");

        LauncherAppsRuntime runtime = testRuntime(backend);
        // Account A starts with its persisted order equal to nextOrder (the
        // order write landed before the crash): its own recovery undoes the
        // torn mutation back to the original.
        FakePreferences accountA = new FakePreferences();
        accountA.values.put("all_apps", "next-a");
        recover(runtime, new LauncherAppsAccountScope("account-a", accountA));

        assertEquals(
                "orig-a",
                accountA.values.get("all_apps"),
                "A's own recovery must restore the original order");
        assertNull(store.pendingMutation(bucketA), "A's journal clears after its own recovery");
    }

    @Test
    void theRecoveryUndoNeverJournalsAReversedIntent() throws Exception {
        // review-069 R3 crash-inside-undo root cause, stated as an
        // observable contract: the recovery undo must not overwrite the
        // bucket's pending journal with a reversed intent (prev=nextOrder,
        // next=previousOrder). The pre-fix undo journalled its own begin()
        // into the same key, destroying the original previous/next ownership
        // pair; the fixed undo leaves the original record in place the
        // whole time and only clears it after both writes landed. To catch
        // the reversal at its true source, the undo is interrupted mid-way
        // (order written, ownership update throws -> crash proxy), then the
        // durable journal is inspected BEFORE any second start runs.
        RecordingBackend backend = new RecordingBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucketA = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        store.recordPendingMutation(bucketA, "orig-a", new LinkedHashSet<String>(), "next-a");

        LauncherAppsRuntime runtime = testRuntime(backend);
        FakePreferences accountA = new FakePreferences();
        accountA.values.put("all_apps", "next-a");
        // Crash proxy: the ownership replacement blows up after the undo's
        // order write already committed, so the start dies inside recovery.
        OwnershipCrashBackend crashBackend = new OwnershipCrashBackend(backend, accountA);
        Field storeField = LauncherAppsRuntime.class.getDeclaredField("stateStore");
        storeField.setAccessible(true);
        storeField.set(runtime, new LauncherAppsStateStore(crashBackend));
        try {
            recover(runtime, new LauncherAppsAccountScope("account-a", accountA));
            throw new AssertionError("the ownership crash proxy must propagate");
        } catch (java.lang.reflect.InvocationTargetException expectedCrash) {
            // recovery died mid-undo, exactly like a process crash
        }

        assertEquals(
                "orig-a",
                accountA.values.get("all_apps"),
                "the undo's order write landed before the crash");
        LauncherAppsStateStore.PendingMutation survived = store.pendingMutation(bucketA);
        assertNotNull(survived, "the ORIGINAL journal must still be on disk after the crash");
        assertEquals(
                "orig-a",
                survived.previousOrder(),
                "survived journal keeps the ORIGINAL previousOrder");
        assertEquals(
                "next-a", survived.nextOrder(), "survived journal keeps the ORIGINAL nextOrder");
        assertFalse(survived.ownershipCommitted(), "survived journal stays in the order phase");
        // And the NEXT start replays that original journal terminally: the
        // order write already landed (orig-a != nextOrder), so no second
        // undo happens and the journal self-witnesses to a clear.
        storeField.set(runtime, new LauncherAppsStateStore(backend));
        recover(runtime, new LauncherAppsAccountScope("account-a", accountA));
        assertEquals("orig-a", accountA.values.get("all_apps"), "no flip-flop back to next-a");
        assertNull(store.pendingMutation(bucketA), "the original journal clears terminally");
    }

    @Test
    void aCrashInsideTheUndoKeepsTheOriginalJournalAndTheNextStartReplaysItTerminally()
            throws Exception {
        // Fix-plan R3: recovery must survive a crash DURING the undo itself
        // WITHOUT losing the original previous/next ownership and WITHOUT
        // ever journaling a reversed intent in the same key. Post-fix the
        // recovery undo is unjournalled, so a crash after its order write
        // leaves the ORIGINAL journal (prev=orig-a, next=next-a) on disk
        // while the preferences already hold the undo's result (orig-a).
        // The next start must NOT re-undo toward next-a (the pre-fix
        // flip-flop motor): the journal self-witnesses that the undo's
        // order write landed (persisted no longer equals nextOrder), the
        // mutation is terminally rolled back, and the journal clears.
        //
        // A reversed journal (prev=next-a, next=orig-a) is NOT set up here
        // on purpose: the fixed recovery never writes one, and a legacy
        // reversed record is direction-ambiguous (the journal schema stores
        // only previousOrder/previousOwned/nextOrder — no nextOwned — so
        // "forward landed" and "undo landed" leave identical durable
        // state). Prevention at the write site is the only sound fix, and
        // that is exactly what the unjournalled-undo change guarantees.
        RecordingBackend backend = new RecordingBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucketA = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        // journal from the ORIGINAL mutation (order-phase, ownership never
        // committed) — still on disk when the crash inside the undo hits:
        store.recordPendingMutation(bucketA, "orig-a", new LinkedHashSet<String>(), "next-a");

        // Crash inside the recovery undo: the undo's order write already
        // landed in the preferences (back to orig-a); the unjournalled undo
        // left no reversed record; the original journal survived untouched.
        LauncherAppsRuntime runtime = testRuntime(backend);
        FakePreferences accountA = new FakePreferences();
        accountA.values.put("all_apps", "orig-a");
        recover(runtime, new LauncherAppsAccountScope("account-a", accountA));

        assertEquals(
                "orig-a",
                accountA.values.get("all_apps"),
                "the undo's landed order write must not be re-undone back to next-a");
        assertNull(
                store.pendingMutation(bucketA),
                "the original journal clears as terminally rolled back");
    }

    @Test
    void onlyTheOwningAccountIsRecoverableWhenBothAccountsHaveJournals() throws Exception {
        RecordingBackend backend = new RecordingBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucketA = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        LauncherAppsBucketKey bucketB = new LauncherAppsBucketKey("account-b", "all_apps", 0);
        store.recordPendingMutation(bucketA, "orig-a", new LinkedHashSet<String>(), "next-a");
        store.recordPendingMutation(bucketB, "orig-b", new LinkedHashSet<String>(), "next-b");

        LauncherAppsRuntime runtime = testRuntime(backend);
        FakePreferences accountA = new FakePreferences();
        accountA.values.put("all_apps", "next-a");
        recover(runtime, new LauncherAppsAccountScope("account-a", accountA));

        assertNull(store.pendingMutation(bucketA), "own journal consumed by own recovery");
        assertNotNull(store.pendingMutation(bucketB), "the other account's journal untouched");
    }

    // ------------------------------------------------------------------
    // review-0901 F2: ledger restoration. The journal is the SOLE evidence
    // of the pre-mutation ownership when persisted==previousOrder (the
    // crash happened BEFORE the order write landed): destroying it
    // re-treats our own token as foreign.
    // ------------------------------------------------------------------

    @Test
    void anOrderUndoRestoresHiddenAndUnavailableSlotsBeforeConsumingTheJournal() throws Exception {
        RecordingBackend backend = new RecordingBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        LauncherAppsFullOrder before =
                new LauncherAppsFullOrder(java.util.Arrays.asList("A", "hidden", "B", "missing"));
        LauncherAppsFullOrder after =
                new LauncherAppsFullOrder(java.util.Arrays.asList("B", "hidden", "A", "missing"));
        store.replaceFullOrder(bucket, after);
        store.recordPendingMutation(
                bucket, "A,hidden,B", new LinkedHashSet<String>(), "B,hidden,A", before, after);
        FakePreferences preferences = new FakePreferences();
        preferences.values.put("all_apps", "B,hidden,A");

        recover(testRuntime(backend), new LauncherAppsAccountScope("account-a", preferences));

        assertEquals("A,hidden,B", preferences.values.get("all_apps"));
        assertEquals(before.tokens(), store.fullOrder(bucket).tokens());
        assertNull(store.pendingMutation(bucket));
    }

    @Test
    void aCrashBeforeTheOrderWriteRestoresTheLedgerFromTheJournal() throws Exception {
        // Probe scenario from review-0901: previousOrder="stock,old.app",
        // previousOwned={old.app}, nextOrder="stock", persisted=previousOrder
        // (the order write never landed), current ownedTokens EMPTY (the
        // ownership write of NEXT never ran either — or a later disable
        // already removed the token). The old code deleted the journal and
        // kept owned=[]: recovery proof destroyed, our token foreign
        // forever. The fixed recovery must restore previousOwned and keep
        // the order untouched (persisted already equals previousOrder).
        RecordingBackend backend = new RecordingBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        store.recordPendingMutation(
                bucket,
                "stock,old.app",
                new LinkedHashSet<>(java.util.Arrays.asList("old.app")),
                "stock");

        LauncherAppsRuntime runtime = testRuntime(backend);
        FakePreferences accountA = new FakePreferences();
        accountA.values.put("all_apps", "stock,old.app"); // == previousOrder
        recover(runtime, new LauncherAppsAccountScope("account-a", accountA));

        assertEquals(
                "stock,old.app",
                accountA.values.get("all_apps"),
                "the order is already the pre-mutation one: no write needed");
        assertEquals(
                new LinkedHashSet<>(java.util.Arrays.asList("old.app")),
                store.ownedTokens(bucket),
                "the journal's previousOwned must be restored into the ledger");
        assertNull(store.pendingMutation(bucket), "the journal clears once both restored");
    }

    @Test
    void ledgerRestorationAfterCrashInsideTheOrderUndoKeepsTheJournalForReplay() throws Exception {
        // persisted==previousOrder but the CURRENT owned set differs from
        // previousOwned — e.g. the crash cut inside a later run's undo: the
        // ledger write must go through the crash-proxy backend, and if it
        // dies the ORIGINAL journal (not a reversed one) must remain for
        // the next start to replay.
        RecordingBackend backend = new RecordingBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        store.recordPendingMutation(
                bucket,
                "stock,old.app",
                new LinkedHashSet<>(java.util.Arrays.asList("old.app")),
                "stock");

        LauncherAppsRuntime runtime = testRuntime(backend);
        FakePreferences accountA = new FakePreferences();
        accountA.values.put("all_apps", "stock,old.app");
        // replace the owned-tokens key and observe the crash cut there
        class CrashOnOwnedUpdate implements LauncherAppsStateBackend {
            final LauncherAppsStateBackend wrapped;
            volatile boolean armed = true;

            CrashOnOwnedUpdate(LauncherAppsStateBackend wrapped) {
                this.wrapped = wrapped;
            }

            @Override
            public String get(String key) {
                return wrapped.get(key);
            }

            @Override
            public Set<String> keys() {
                return wrapped.keys();
            }

            @Override
            public boolean update(Map<String, String> changed, Set<String> removed) {
                for (String k : changed.keySet())
                    if (k.startsWith("owned.") && armed)
                        throw new IllegalStateException("ownership-crash-proxy");
                for (String k : removed)
                    if (k.startsWith("owned.") && armed)
                        throw new IllegalStateException("ownership-crash-proxy");
                armed = false;
                return wrapped.update(changed, removed);
            }

            @Override
            public boolean deleteStore() {
                return wrapped.deleteStore();
            }
        }
        CrashOnOwnedUpdate crash = new CrashOnOwnedUpdate(backend);
        Field storeField = LauncherAppsRuntime.class.getDeclaredField("stateStore");
        storeField.setAccessible(true);
        storeField.set(runtime, new LauncherAppsStateStore(crash));
        try {
            recover(runtime, new LauncherAppsAccountScope("account-a", accountA));
        } catch (java.lang.reflect.InvocationTargetException expected) {
            // crash cut inside the ledger restoration
        }
        // Journal survives with the ORIGINAL pair for a deterministic replay.
        LauncherAppsStateStore.PendingMutation survived = store.pendingMutation(bucket);
        assertNotNull(survived, "the journal must survive a crash inside the restoration");
        assertEquals("stock,old.app", survived.previousOrder());
        assertEquals("stock", survived.nextOrder());
    }

    @Test
    void anUnknownPersistedOrderNeverDestroysTheJournal() throws Exception {
        RecordingBackend backend = new RecordingBackend();
        LauncherAppsStateStore store = new LauncherAppsStateStore(backend);
        LauncherAppsBucketKey bucket = new LauncherAppsBucketKey("account-a", "all_apps", 0);
        store.recordPendingMutation(
                bucket,
                "stock,old.app",
                new LinkedHashSet<>(java.util.Arrays.asList("old.app")),
                "stock");

        LauncherAppsRuntime runtime = testRuntime(backend);
        FakePreferences accountA = new FakePreferences();
        // an EXTERNAL rewrite landed between the crash and this start: the
        // persisted order matches NEITHER previousOrder NOR nextOrder.
        accountA.values.put("all_apps", "external,user.order");
        recover(runtime, new LauncherAppsAccountScope("account-a", accountA));

        assertEquals(
                "external,user.order", accountA.values.get("all_apps"), "external order untouched");
        assertEquals(
                new LinkedHashSet<>(java.util.Arrays.asList("old.app")),
                store.ownedTokens(bucket),
                "the ledger restoration from the journal still applies: the token is ours");
        assertNull(store.pendingMutation(bucket), "journal consumed after restoration");
    }
}
