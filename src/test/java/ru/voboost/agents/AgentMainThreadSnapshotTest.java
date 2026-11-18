package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class AgentMainThreadSnapshotTest {
    private static final String PROCESS = "com.qinggan.app.launcher";

    private static AgentScheduler worker() {
        return new AgentScheduler(
                "snapshot-test",
                new AgentScheduler.MainPoster() {
                    public boolean post(Runnable action) {
                        throw new AssertionError("must not post to main");
                    }
                });
    }

    @Test
    void completedInitBeforeDelayDropsWithoutStackAndCancelledGenerationStaysSilent()
            throws Exception {
        final List<String> records = new CopyOnWriteArrayList<>();
        final CountDownLatch dropped = new CountDownLatch(1);
        AgentMainThreadSnapshot snapshot =
                new AgentMainThreadSnapshot(
                                worker(),
                                new AgentMainThreadSnapshot.Source() {
                                    public Thread mainThread() {
                                        throw new AssertionError("finished init must not capture");
                                    }

                                    public StackTraceElement[] stack(Thread thread) {
                                        throw new AssertionError();
                                    }
                                },
                                new AgentMainThreadSnapshot.Sink() {
                                    public void emit(String outcome, Object... fields) {
                                        records.add(outcome);
                                        if ("dropped".equals(outcome)) dropped.countDown();
                                    }
                                })
                        .preInit(50);
        snapshot.activate(1);
        snapshot.schedule(PROCESS);
        snapshot.finished();
        assertTrue(dropped.await(3, TimeUnit.SECONDS));
        assertEquals(java.util.Collections.singletonList("dropped"), records);
        snapshot.activate(2);
        snapshot.schedule(PROCESS);
        snapshot.cancel();
        Thread.sleep(100);
        assertEquals(1, records.size());
    }

    @Test
    void settingsUsesIndependentProbeWithExactProcessAttribution() throws Exception {
        final Thread caller = Thread.currentThread();
        final List<JSONObject> records = new CopyOnWriteArrayList<>();
        final CountDownLatch complete = new CountDownLatch(1);
        AgentMainThreadSnapshot snapshot =
                new AgentMainThreadSnapshot(
                        worker(),
                        new AgentMainThreadSnapshot.Source() {
                            public Thread mainThread() {
                                assertNotEquals(caller, Thread.currentThread());
                                assertFalse(Thread.holdsLock(AgentEntry.class));
                                return caller;
                            }

                            public StackTraceElement[] stack(Thread thread) {
                                return new StackTraceElement[] {
                                    new StackTraceElement("Owner", "waiting", null, 1)
                                };
                            }
                        },
                        sink(records, complete));
        snapshot.activate(1);
        snapshot.schedule("foreign.application");
        assertTrue(records.isEmpty());
        snapshot.schedule("com.qinggan.app.setting");
        assertTrue(complete.await(3, TimeUnit.SECONDS));
        for (JSONObject record : records) {
            JSONObject fields = record.getJSONObject("fields");
            if (fields.has("process"))
                assertEquals("com.qinggan.app.setting", fields.getString("process"));
        }
        assertEquals("complete", records.get(records.size() - 1).getString("outcome"));
    }

    @Test
    void oneShotUsesIndependentWorkerAndBoundsPrivateArgumentFreeFrames() throws Exception {
        final Thread caller = Thread.currentThread();
        final List<JSONObject> records = new CopyOnWriteArrayList<>();
        final CountDownLatch complete = new CountDownLatch(1);
        AgentMainThreadSnapshot snapshot =
                new AgentMainThreadSnapshot(
                        worker(),
                        new AgentMainThreadSnapshot.Source() {
                            public Thread mainThread() {
                                assertNotEquals(caller, Thread.currentThread());
                                assertFalse(Thread.holdsLock(AgentEntry.class));
                                return caller;
                            }

                            public StackTraceElement[] stack(Thread thread) {
                                StackTraceElement[] frames = new StackTraceElement[40];
                                for (int i = 0; i < frames.length; i++)
                                    frames[i] =
                                            new StackTraceElement(
                                                    "android.os.BinderProxy",
                                                    "transactNative",
                                                    "/private/user-data",
                                                    i);
                                return frames;
                            }
                        },
                        sink(records, complete));
        snapshot.activate(1);
        snapshot.schedule(PROCESS);
        assertTrue(complete.await(3, TimeUnit.SECONDS));
        assertTrue(records.get(0).getJSONObject("fields").getBoolean("task_registered"));
        assertTrue(records.get(0).getJSONObject("fields").getBoolean("may_precede_ptrace_release"));
        int frames = 0;
        for (JSONObject record : records) {
            assertFalse(record.toString().contains("/private/user-data"));
            if ("frame".equals(record.getString("outcome"))) frames++;
        }
        assertEquals(24, frames);
        assertTrue(records.get(records.size() - 1).getJSONObject("fields").getBoolean("truncated"));
        int before = records.size();
        snapshot.schedule(PROCESS);
        assertEquals(before, records.size());
    }

    @Test
    void blockedObservationDoesNotOwnEntryMonitorAndCancellationFencesLateOutput()
            throws Exception {
        final List<JSONObject> records = new CopyOnWriteArrayList<>();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch returned = new CountDownLatch(1);
        AgentMainThreadSnapshot snapshot =
                new AgentMainThreadSnapshot(
                                worker(),
                                new AgentMainThreadSnapshot.Source() {
                                    public Thread mainThread() {
                                        return Thread.currentThread();
                                    }

                                    public StackTraceElement[] stack(Thread thread) {
                                        assertFalse(Thread.holdsLock(AgentEntry.class));
                                        entered.countDown();
                                        try {
                                            assertTrue(release.await(3, TimeUnit.SECONDS));
                                        } catch (InterruptedException failure) {
                                            throw new AssertionError(failure);
                                        } finally {
                                            returned.countDown();
                                        }
                                        return new StackTraceElement[] {
                                            new StackTraceElement("Owner", "method", null, 1)
                                        };
                                    }
                                },
                                sink(records, new CountDownLatch(1)))
                        .preInit(10);
        snapshot.activate(1);
        snapshot.schedule(PROCESS);
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        // The exact canonical update method can acquire its class monitor while observation is
        // stuck.
        assertFalse(AgentEntry.applyDesiredSnapshot(null));
        new AgentChineseAckIntegrationTest().productionAckRetainsStartupWhileSystemLocaleOwnsText();
        snapshot.cancel();
        int before = records.size();
        release.countDown();
        assertTrue(returned.await(3, TimeUnit.SECONDS));
        Thread.sleep(50);
        assertEquals(before, records.size());
    }

    @Test
    void unavailableMainAndObservationFailureAreDiagnosticOnly() throws Exception {
        for (final boolean throwsFailure : new boolean[] {false, true}) {
            final List<JSONObject> records = new CopyOnWriteArrayList<>();
            CountDownLatch done = new CountDownLatch(1);
            AgentMainThreadSnapshot snapshot =
                    new AgentMainThreadSnapshot(
                            worker(),
                            new AgentMainThreadSnapshot.Source() {
                                public Thread mainThread() {
                                    if (throwsFailure)
                                        throw new IllegalStateException(
                                                "user-argument-must-not-leak");
                                    return null;
                                }

                                public StackTraceElement[] stack(Thread thread) {
                                    throw new AssertionError("no main");
                                }
                            },
                            sink(records, done));
            snapshot.activate(1);
            snapshot.schedule(PROCESS);
            assertTrue(done.await(3, TimeUnit.SECONDS));
            assertEquals("unavailable", records.get(records.size() - 1).getString("outcome"));
            for (JSONObject record : records)
                assertFalse(record.toString().contains("user-argument"));
        }
    }

    @Test
    void newSuccessfulGenerationAllowsAnotherSingleObservationAfterCancellation() throws Exception {
        final CountDownLatch done = new CountDownLatch(2);
        final List<JSONObject> records = new CopyOnWriteArrayList<>();
        AgentMainThreadSnapshot snapshot =
                new AgentMainThreadSnapshot(
                        worker(),
                        new AgentMainThreadSnapshot.Source() {
                            public Thread mainThread() {
                                return Thread.currentThread();
                            }

                            public StackTraceElement[] stack(Thread thread) {
                                return new StackTraceElement[0];
                            }
                        },
                        sink(records, done));
        snapshot.activate(1);
        snapshot.cancel();
        snapshot.schedule(PROCESS);
        assertTrue(records.isEmpty());
        snapshot.activate(2);
        snapshot.schedule(PROCESS);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (done.getCount() != 1 && System.nanoTime() < deadline) Thread.sleep(1);
        assertEquals(1, done.getCount());
        snapshot.cancel();
        snapshot.activate(3);
        snapshot.schedule(PROCESS);
        assertTrue(done.await(3, TimeUnit.SECONDS));
    }

    private static AgentMainThreadSnapshot.Sink sink(
            final List<JSONObject> records, final CountDownLatch terminal) {
        return new AgentMainThreadSnapshot.Sink() {
            public void emit(String outcome, Object... fields) {
                try {
                    String text =
                            AgentDiagnostics.format(
                                    "runtime", "main-thread.snapshot", outcome, fields);
                    assertTrue(
                            text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 3000);
                    records.add(new JSONObject(text.substring(AgentDiagnostics.PREFIX.length())));
                    if ("complete".equals(outcome) || "unavailable".equals(outcome))
                        terminal.countDown();
                } catch (org.json.JSONException failure) {
                    throw new AssertionError(failure);
                }
            }
        };
    }
}
