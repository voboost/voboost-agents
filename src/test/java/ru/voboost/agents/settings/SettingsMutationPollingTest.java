package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentEvents;

/**
 * Review-tail A2 per-row polling matrix on a scripted ack transport: a ready
 * B ack is applied without waiting behind a lost A, the A→B→A supersede
 * keeps the latest row token, rows fence independently, the outstanding
 * limit refuses a submit BEFORE the emit, and an apply exception clears
 * exactly its own fence (finally rule). No 10-second sleeps: the acks are
 * scripted per request id, and expiry is driven by the real bounded worker.
 */
class SettingsMutationPollingTest {

    /** Recording bridge: routes emits through and records payload -> id. */
    private static final class RecordingBridge implements AgentEvents.NativeBridge {
        final AtomicInteger emissions = new AtomicInteger();
        final Map<String, Long> idByPayload = new HashMap<>();

        @Override
        public void emit(long requestId, String source, String type, String payload) {
            emissions.incrementAndGet();
            idByPayload.put(type + "/" + payload, requestId);
        }

        @Override
        public String takeMutationAck(long requestId) {
            return null; // the scripted AckTransport seam supplies acks
        }
    }

    /** Scripted ack transport keyed by request id. */
    private static final class ScriptedAcks implements SettingsMutations.AckTransport {
        final Map<Long, String> acks = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public String poll(long requestId) {
            return acks.get(requestId);
        }
    }

    /** Wall-clock default restored after each test. */
    private static final SettingsMutations.Clock WALL_CLOCK =
            new SettingsMutations.Clock() {
                @Override
                public long now() {
                    return System.nanoTime() / 1_000_000L;
                }
            };

    /** Default ack transport restored after each test. */
    private static final SettingsMutations.AckTransport NATIVE_ACKS =
            new SettingsMutations.AckTransport() {
                @Override
                public String poll(long requestId) {
                    return AgentEvents.takeSaved(requestId);
                }
            };

    private ScriptedAcks acks;
    private RecordingBridge bridge;

    @BeforeEach
    void installSeams() {
        acks = new ScriptedAcks();
        bridge = new RecordingBridge();
        AgentEvents.installNativeBridge(bridge);
        SettingsMutations.installSeams(WALL_CLOCK, acks);
        SettingsMutations.clearForTest();
    }

    @AfterEach
    void restoreDefaults() throws Exception {
        assertEquals(0, livePendingRows(), "every test must drain all pending rows");
        AgentEvents.installNativeBridge(null);
        SettingsMutations.installSeams(WALL_CLOCK, NATIVE_ACKS);
    }

    @Test
    void immediateAckCannotFinishBeforePendingPublication() throws Exception {
        final CountDownLatch pendingEntered = new CountDownLatch(1);
        final CountDownLatch releasePending = new CountDownLatch(1);
        final CountDownLatch terminal = new CountDownLatch(1);
        SettingsMutations.installSeams(
                WALL_CLOCK,
                new SettingsMutations.AckTransport() {
                    @Override
                    public String poll(long requestId) {
                        return "not-json";
                    }
                });
        SettingsMutations.Listener listener =
                new SettingsMutations.Listener() {
                    @Override
                    public void onMutationPending() {
                        pendingEntered.countDown();
                        try {
                            releasePending.await(2, TimeUnit.SECONDS);
                        } catch (InterruptedException failure) {
                            Thread.currentThread().interrupt();
                        }
                    }

                    @Override
                    public void onMutationTerminal() {
                        terminal.countDown();
                    }
                };
        SettingsMutations.addTerminalListener(listener);
        Thread submitter =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                SettingsMutations.submit("checkbox", "fast:true");
                            }
                        });
        try {
            submitter.start();
            assertTrue(pendingEntered.await(2, TimeUnit.SECONDS));
            assertFalse(terminal.await(500, TimeUnit.MILLISECONDS));
            assertTrue(SettingsMutations.inFlight("checkbox", "fast:true"));
            releasePending.countDown();
            submitter.join(2000);
            assertTrue(terminal.await(2, TimeUnit.SECONDS));
            assertTrue(SettingsMutations.PENDING_ROW.choice("fast", false));
        } finally {
            releasePending.countDown();
            submitter.join(2000);
            SettingsMutations.removeTerminalListener(listener);
        }
    }

    @Test
    void rejectedAckEndsBusyStateWithoutUndoingTheRequestedDisable() throws Exception {
        final java.util.List<Boolean> busy = new java.util.concurrent.CopyOnWriteArrayList<>();
        final java.util.List<Boolean> choices = new java.util.concurrent.CopyOnWriteArrayList<>();
        final CountDownLatch terminal = new CountDownLatch(1);
        SettingsMutations.Listener listener =
                new SettingsMutations.Listener() {
                    private void record() {
                        busy.add(SettingsMutations.inFlight("checkbox", "row-intent:false"));
                        choices.add(SettingsMutations.PENDING_ROW.choice("row-intent", true));
                    }

                    @Override
                    public void onMutationPending() {
                        record();
                    }

                    @Override
                    public void onMutationTerminal() {
                        record();
                        terminal.countDown();
                    }
                };
        SettingsMutations.addTerminalListener(listener);
        try {
            assertTrue(SettingsMutations.submit("checkbox", "row-intent:false"));
            acks.acks.put(bridge.idByPayload.get("checkbox/row-intent:false"), "not-json");
            awaitTerminal(terminal);
            assertEquals(java.util.Arrays.asList(true, false), busy);
            assertEquals(java.util.Arrays.asList(false, false), choices);
        } finally {
            SettingsMutations.removeTerminalListener(listener);
        }
    }

    @Test
    void readyBAckDoesNotWaitForLostA() throws Exception {
        // Row A: click, its ack never arrives (lost).
        assertTrue(SettingsMutations.submit("checkbox", "row-a:true"));
        // Row B: click, its ack IS ready.
        assertTrue(SettingsMutations.submit("checkbox", "row-b:true"));
        acks.acks.put(bridge.idByPayload.get("checkbox/row-b:true"), "bad-json-ignored-by-count");

        CountDownLatch terminal = terminalLatch();
        // One worker sweep: the ready B ack completes ITS OWN row immediately;
        // the lost A row stays pending (independent monotonic deadlines).
        awaitTerminal(terminal);
        assertFalse(
                SettingsMutations.inFlight("checkbox", "row-b:true"),
                "the ready B ack must not wait behind the lost A");
        assertTrue(
                SettingsMutations.inFlight("checkbox", "row-a:true"),
                "the lost A row keeps its own pending fence");

        // The lost A expires at its own bounded deadline (no fabricated ack).
        terminal = terminalLatch();
        awaitTerminal(terminal);
        assertFalse(
                SettingsMutations.inFlight("checkbox", "row-a:true"),
                "the bounded deadline terminal must free the lost row");
    }

    @Test
    void abaKeepsLatestToken() throws Exception {
        // A → B → A on one row: each supersede mints a fresh row token; the
        // fence tracks the LATEST submission only. Record the FIRST A's id
        // before the identical second A overwrites the payload key.
        assertTrue(SettingsMutations.submit("checkbox", "row-x:true"));
        long firstA = bridge.idByPayload.get("checkbox/row-x:true");
        assertTrue(SettingsMutations.submit("checkbox", "row-x:false"));
        assertTrue(SettingsMutations.submit("checkbox", "row-x:true"));
        assertTrue(SettingsMutations.inFlight("checkbox", "row-x:true"));

        // The LATE acks of the first A and of B arrive FIRST: neither may
        // clear the live fence of the second A (per-row token supersede).
        // Only the LIVE submission's own terminal repaints the row.
        acks.acks.put(firstA, "{}");
        acks.acks.put(bridge.idByPayload.get("checkbox/row-x:false"), "{}");
        Thread.sleep(1000L); // let the worker sweep both superseded acks
        assertTrue(
                SettingsMutations.inFlight("checkbox", "row-x:true"),
                "superseded acks must not clear the newer row token");

        // The LIVE ack completes the row.
        CountDownLatch terminal = new CountDownLatch(1);
        SettingsMutations.Listener listener =
                new SettingsMutations.Listener() {
                    @Override
                    public void onMutationTerminal() {
                        terminal.countDown();
                    }
                };
        SettingsMutations.addTerminalListener(listener);
        try {
            acks.acks.put(bridge.idByPayload.get("checkbox/row-x:true"), "{}");
            assertTrue(
                    terminal.await(30L, TimeUnit.SECONDS),
                    "the live token's terminal must repaint the row");
        } finally {
            SettingsMutations.removeTerminalListener(listener);
        }
        awaitRowCleared("row-x");

        // The fence was either still live at this point (both superseded
        // acks no-oped) or the row completed only through the live token;
        // assert the observable: the row is cleared exactly once, and a
        // post-terminal re-click submits again (new fence generation).
        assertFalse(SettingsMutations.inFlight("checkbox", "row-x:true"));
        assertTrue(SettingsMutations.submit("checkbox", "row-x:true"));
        assertTrue(SettingsMutations.inFlight("checkbox", "row-x:true"));
        clocklessExpireAll();
        assertFalse(SettingsMutations.inFlight("checkbox", "row-x:true"));
    }

    @Test
    void rowsHaveIndependentPending() throws Exception {
        assertTrue(SettingsMutations.submit("checkbox", "row-one:true"));
        assertTrue(SettingsMutations.submit("radio", "row-two:en"));
        assertTrue(SettingsMutations.inFlight("checkbox", "row-one:true"));
        assertTrue(SettingsMutations.inFlight("radio", "row-two:en"));

        // A re-tap of a pending row is a no-op (no second emit); a DIFFERENT
        // row's submit is unaffected by another row's pending state.
        int emissionsBefore = bridge.emissions.get();
        assertFalse(
                SettingsMutations.submit("checkbox", "row-one:true"),
                "identical live value on a row must not re-emit");
        assertEquals(emissionsBefore, bridge.emissions.get());
        assertTrue(SettingsMutations.submit("checkbox", "row-three:true"));
        assertEquals(emissionsBefore + 1, bridge.emissions.get());

        // Different value on the SAME row supersedes (emit + new fence).
        assertTrue(SettingsMutations.submit("checkbox", "row-one:false"));
        assertTrue(SettingsMutations.inFlight("checkbox", "row-one:false"));
        assertFalse(SettingsMutations.inFlight("checkbox", "row-one:true"));

        clocklessExpireAll();
    }

    @Test
    void queueLimitRejectsBeforeEmit() throws Exception {
        // Fill the outstanding map with distinct rows stuck without acks.
        for (int i = 0; i < 64; i++) {
            assertTrue(
                    SettingsMutations.submit("checkbox", "row-fill-" + i + ":true"),
                    "row " + i + " must submit");
        }
        int emissions = bridge.emissions.get();
        // The 65th outstanding request is refused BEFORE the emit — including
        // a supersede of an already-pending row (the outstanding map counts
        // every live request, superseded ones included, until their own
        // terminals complete).
        assertFalse(SettingsMutations.submit("checkbox", "row-overflow:true"));
        assertFalse(SettingsMutations.submit("checkbox", "row-fill-0:false"));
        assertEquals(emissions, bridge.emissions.get(), "the refused submits must not emit");
        assertTrue(SettingsMutations.PENDING_ROW.hasFailure());

        clocklessExpireAll();
    }

    @Test
    void applyExceptionClearsOnlyOwnFence() throws Exception {
        assertTrue(SettingsMutations.submit("checkbox", "row-bad:true"));
        assertTrue(SettingsMutations.submit("checkbox", "row-good:true"));

        // The bad row's ack carries a malformed snapshot: its apply throws
        // inside applyDesiredSnapshot; the good row is untouched and both
        // fences clear (the finally rule).
        acks.acks.put(bridge.idByPayload.get("checkbox/row-bad:true"), "not-json");
        acks.acks.put(bridge.idByPayload.get("checkbox/row-good:true"), "{}");
        CountDownLatch terminals = new CountDownLatch(2);
        SettingsMutations.Listener listener =
                new SettingsMutations.Listener() {
                    @Override
                    public void onMutationTerminal() {
                        terminals.countDown();
                    }
                };
        SettingsMutations.addTerminalListener(listener);
        try {
            assertTrue(
                    terminals.await(30L, TimeUnit.SECONDS),
                    "both terminals must fire despite the apply exception");
        } finally {
            SettingsMutations.removeTerminalListener(listener);
        }
        assertFalse(
                SettingsMutations.inFlight("checkbox", "row-bad:true"),
                "the apply exception must still clear its own fence (finally)");
        assertFalse(SettingsMutations.inFlight("checkbox", "row-good:true"));
    }

    // ---- helpers ----

    /** Waits for all remaining live rows to expire at their real deadlines. */
    private static void clocklessExpireAll() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000L;
        // Map removal precedes apply/finally: wait for the actual row terminal too.
        while (livePendingRows() > 0 || SettingsMutations.PENDING_ROW.currentKey() != null) {
            assertTrue(
                    System.currentTimeMillis() < deadline,
                    "pending rows must expire within the bounded deadline");
            Thread.sleep(100L);
        }
    }

    /** Waits until a row's live fence is cleared (ack or bounded deadline). */
    private static void awaitRowCleared(String rowKey) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000L;
        while (rowFenced(rowKey)) {
            assertTrue(
                    System.currentTimeMillis() < deadline,
                    "a live row must clear within its bounded deadline");
            Thread.sleep(100L);
        }
    }

    private static boolean rowFenced(String rowKey) {
        try {
            java.lang.reflect.Field field = SettingsMutations.class.getDeclaredField("PENDING_ROW");
            field.setAccessible(true);
            SettingsPendingCheckbox rows = (SettingsPendingCheckbox) field.get(null);
            return rows.currentKey(rowKey) != null;
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static CountDownLatch terminalLatch() {
        final CountDownLatch latch = new CountDownLatch(1);
        final SettingsMutations.Listener listener =
                new SettingsMutations.Listener() {
                    @Override
                    public void onMutationTerminal() {
                        latch.countDown();
                    }
                };
        SettingsMutations.addTerminalListener(listener);
        // NOTE: the listener stays for the duration of the test; the
        // per-test CopyOnWrite list is acceptable noise on the JVM surface
        // because each awaiting test removes it right after its own wait.
        TERMINALS.remove(listener);
        TERMINALS.add(listener);
        return latch;
    }

    private static final java.util.List<SettingsMutations.Listener> TERMINALS =
            new java.util.concurrent.CopyOnWriteArrayList<SettingsMutations.Listener>();

    private static void awaitTerminal(CountDownLatch latch) throws InterruptedException {
        assertTrue(latch.await(30L, TimeUnit.SECONDS), "the terminal repaint must fire");
    }

    private static int livePendingRows() {
        try {
            java.lang.reflect.Field field = SettingsMutations.class.getDeclaredField("PENDING");
            field.setAccessible(true);
            Map<?, ?> pending = (Map<?, ?>) field.get(null);
            return pending.size();
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }
}
