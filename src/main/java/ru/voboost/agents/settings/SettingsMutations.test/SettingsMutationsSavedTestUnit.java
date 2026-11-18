package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentEvents;

final class SettingsMutationsSavedTestUnit {
    @Test
    void failedOffEmissionSurvivesDifferentOwnerRead() throws Exception {
        failedChoiceRead(false, true);
    }

    @Test
    void timedOutOffSurvivesReopenReadingOldOn() throws Exception {
        failedChoiceRead(true, true);
    }

    @Test
    void matchingOwnerReadRecoversLostSavedReceipt() throws Exception {
        failedChoiceRead(true, false);
    }

    private static void failedChoiceRead(final boolean timeout, final boolean ownerValue)
            throws Exception {
        SettingsMutations.clearForTest();
        final AtomicLong clock = new AtomicLong();
        final Map<Long, String> receipts = new ConcurrentHashMap<>();
        final Semaphore terminals = new Semaphore(0);
        SettingsMutations.Listener listener =
                new SettingsMutations.Listener() {
                    @Override
                    public void onMutationTerminal() {
                        terminals.release();
                    }
                };
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {
                        if ("desired-read".equals(type)) {
                            receipts.put(id, receipt(id, "launcher", ownerValue, 1));
                        } else if (!timeout) throw new IllegalStateException("pipe unavailable");
                    }

                    @Override
                    public String takeMutationAck(long id) {
                        return null;
                    }
                });
        SettingsMutations.installSeams(
                new SettingsMutations.Clock() {
                    @Override
                    public long now() {
                        return clock.get();
                    }
                },
                new SettingsMutations.AckTransport() {
                    @Override
                    public String poll(long id) {
                        return receipts.get(id);
                    }
                });
        SettingsMutations.addTerminalListener(listener);
        try {
            assertEquals(timeout, SettingsMutations.submit("checkbox", "launcher:false"));
            clock.set(10_001L);
            assertTrue(terminals.tryAcquire(2, TimeUnit.SECONDS));
            assertTrue(SettingsMutations.PENDING_ROW.hasFailure());
            SettingsMutations.readDesired("checkbox", "launcher");
            assertTrue(terminals.tryAcquire(2, TimeUnit.SECONDS));
            assertFalse(SettingsMutations.PENDING_ROW.choice("launcher", true, 999L));
            assertEquals(ownerValue, SettingsMutations.PENDING_ROW.hasFailure());
            assertNull(SettingsMutations.PENDING_ROW.currentKey("launcher"));
        } finally {
            SettingsMutations.removeTerminalListener(listener);
            SettingsMutations.clearForTest();
            SettingsMutations.installSeams(
                    new SettingsMutations.Clock() {
                        @Override
                        public long now() {
                            return System.nanoTime() / 1_000_000L;
                        }
                    },
                    new SettingsMutations.AckTransport() {
                        @Override
                        public String poll(long id) {
                            return AgentEvents.takeSaved(id);
                        }
                    });
            AgentEvents.installNativeBridge(null);
        }
    }

    @Test
    void savedConflictRefreshesPreviouslyPinnedNeighborWithoutWaitingForThrottle()
            throws Exception {
        conflictRefresh(false);
    }

    @Test
    void conflictRefreshCannotReplaceNewerPendingNeighborEdit() throws Exception {
        conflictRefresh(true);
    }

    private static void conflictRefresh(final boolean editDuringRead) throws Exception {
        SettingsMutations.clearForTest();
        final Map<Long, String> receipts = new ConcurrentHashMap<>();
        final AtomicInteger reads = new AtomicInteger();
        final AtomicLong heldRead = new AtomicLong();
        final Semaphore terminals = new Semaphore(0);
        SettingsMutations.Listener listener =
                new SettingsMutations.Listener() {
                    @Override
                    public void onMutationTerminal() {
                        terminals.release();
                    }
                };
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {
                        if ("desired-read".equals(type)) {
                            int count = reads.incrementAndGet();
                            if (count > 1 && editDuringRead) heldRead.set(id);
                            else
                                receipts.put(
                                        id,
                                        receipt(id, "keyboard-b", count == 1, count == 1 ? 1 : 2));
                        } else if (payload.equals("keyboard-a:true")) {
                            receipts.put(id, receipt(id, "keyboard-a", true, 2));
                        }
                    }

                    @Override
                    public String takeMutationAck(long id) {
                        return null;
                    }
                });
        SettingsMutations.installSeams(
                new SettingsMutations.Clock() {
                    @Override
                    public long now() {
                        return 0L;
                    }
                },
                new SettingsMutations.AckTransport() {
                    @Override
                    public String poll(long id) {
                        return receipts.get(id);
                    }
                });
        SettingsMutations.addTerminalListener(listener);
        try {
            SettingsMutations.readDesired("checkbox", "keyboard-b");
            assertTrue(terminals.tryAcquire(2, TimeUnit.SECONDS));
            assertTrue(SettingsMutations.PENDING_ROW.choice("keyboard-b", false, 100L));
            SettingsMutations.readDesired("checkbox", "keyboard-b");
            assertEquals(1, reads.get(), "read receipt must preserve the throttle");
            assertTrue(SettingsMutations.submit("checkbox", "keyboard-a:true"));
            assertTrue(terminals.tryAcquire(2, TimeUnit.SECONDS));
            SettingsMutations.readDesired("checkbox", "keyboard-b");
            assertEquals(2, reads.get(), "saved mutation must invalidate neighbor read throttle");
            if (editDuringRead) {
                assertTrue(SettingsMutations.submit("checkbox", "keyboard-b:true"));
                receipts.put(heldRead.get(), receipt(heldRead.get(), "keyboard-b", false, 2));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                java.lang.reflect.Field pending =
                        SettingsMutations.class.getDeclaredField("PENDING");
                pending.setAccessible(true);
                while (((Map<?, ?>) pending.get(null)).size() > 1 && System.nanoTime() < deadline) {
                    Thread.sleep(10L);
                }
                assertEquals(1, ((Map<?, ?>) pending.get(null)).size());
                assertTrue(SettingsMutations.inFlight("checkbox", "keyboard-b:true"));
                assertTrue(SettingsMutations.PENDING_ROW.choice("keyboard-b", false, 100L));
            } else {
                assertTrue(terminals.tryAcquire(2, TimeUnit.SECONDS));
                assertFalse(SettingsMutations.PENDING_ROW.choice("keyboard-b", true, 100L));
                SettingsMutations.readDesired("checkbox", "keyboard-b");
                assertEquals(
                        2, reads.get(), "owner read completion must not create a refresh loop");
            }
        } finally {
            SettingsMutations.removeTerminalListener(listener);
            SettingsMutations.clearForTest();
            SettingsMutations.installSeams(
                    new SettingsMutations.Clock() {
                        @Override
                        public long now() {
                            return System.nanoTime() / 1_000_000L;
                        }
                    },
                    new SettingsMutations.AckTransport() {
                        @Override
                        public String poll(long id) {
                            return AgentEvents.takeSaved(id);
                        }
                    });
            AgentEvents.installNativeBridge(null);
        }
    }

    private static String receipt(long id, String agent, boolean value, long revision) {
        return "{\"requestId\":"
                + id
                + ",\"userRevision\":"
                + revision
                + ",\"disposition\":\"saved\",\"field\":{\"kind\":\"enabled\",\"agent\":\""
                + agent
                + "\"},\"value\":"
                + value
                + "}";
    }

    @Test
    void durableReceiptFinishesBeforeAnyAppliedSnapshotAndReadRecoversOwnerValue()
            throws Exception {
        SettingsMutations.clearForTest();
        final String[] field = {"launcher"};
        final Object[] value = {false};
        final CountDownLatch saved = new CountDownLatch(1);
        final CountDownLatch read = new CountDownLatch(1);
        SettingsMutations.Listener listener =
                new SettingsMutations.Listener() {
                    @Override
                    public void onMutationTerminal() {
                        if (SettingsMutations.PENDING_ROW.choice("launcher", true))
                            read.countDown();
                        else saved.countDown();
                    }
                };
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {
                        if ("desired-read".equals(type)) {
                            assertEquals("settings", source);
                            assertTrue(payload.startsWith("field:"));
                            value[0] = true;
                        }
                    }

                    @Override
                    public String takeMutationAck(long id) {
                        fail("Saved polling must not wait for an applied snapshot");
                        return null;
                    }
                });
        SettingsMutations.installSeams(
                new SettingsMutations.Clock() {
                    @Override
                    public long now() {
                        return 0L;
                    }
                },
                new SettingsMutations.AckTransport() {
                    @Override
                    public String poll(long id) {
                        return "{\"requestId\":"
                                + id
                                + ",\"userRevision\":8,\"disposition\":\"saved\","
                                + "\"field\":{\"kind\":\"enabled\",\"agent\":\""
                                + field[0]
                                + "\"},\"value\":"
                                + value[0]
                                + "}";
                    }
                });
        SettingsMutations.addTerminalListener(listener);
        try {
            assertTrue(SettingsMutations.submit("checkbox", "launcher:false"));
            assertTrue(saved.await(2, TimeUnit.SECONDS));
            assertFalse(SettingsMutations.PENDING_ROW.choice("launcher", true, 999L));
            assertFalse(SettingsMutations.inFlight("checkbox", "launcher:false"));
            SettingsMutations.readDesired("checkbox", "launcher");
            assertTrue(read.await(2, TimeUnit.SECONDS));
            assertTrue(SettingsMutations.PENDING_ROW.choice("launcher", false, 1000L));
        } finally {
            SettingsMutations.removeTerminalListener(listener);
            SettingsMutations.clearForTest();
            SettingsMutations.installSeams(
                    new SettingsMutations.Clock() {
                        @Override
                        public long now() {
                            return System.nanoTime() / 1_000_000L;
                        }
                    },
                    new SettingsMutations.AckTransport() {
                        @Override
                        public String poll(long id) {
                            return AgentEvents.takeSaved(id);
                        }
                    });
            AgentEvents.installNativeBridge(null);
        }
    }
}
