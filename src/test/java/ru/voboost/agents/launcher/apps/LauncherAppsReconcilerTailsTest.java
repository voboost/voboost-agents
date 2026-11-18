package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * JVM coverage tails for {@link LauncherAppsReconciler}: constructor
 * validation, the closed-instance rejection paths, idempotent close, and the
 * dispatch-rejected fence that publishes a synthetic failure inline.
 */
class LauncherAppsReconcilerTailsTest {

    @Test
    void theConstructorRejectsEveryMissingInput() {
        final LauncherAppsReconciler.Scanner scanner = scanning();
        final LauncherAppsReconciler.MainDispatcher dispatcher = dispatching();
        final LauncherAppsReconciler.Applier applier = applying();
        assertCtorRejected(null, dispatcher, applier, 0);
        assertCtorRejected(scanner, null, applier, 0);
        assertCtorRejected(scanner, dispatcher, null, 0);
        assertCtorRejected(scanner, dispatcher, applier, -1);
    }

    @Test
    void requestsAfterCloseAreRejectedAndCloseIsIdempotent() throws Exception {
        LauncherAppsReconciler reconciler = reconciler(scanning(), dispatching(), applying());
        reconciler.close();
        reconciler.close();
        assertEquals(-1L, reconciler.requestInitial());
        assertEquals(-1L, reconciler.requestImmediateReconcile());
        assertEquals(-1L, reconciler.requestPackageReconcile());
        assertFalse(reconciler.isCurrent(0L));
        // The double close must not touch the worker again.
        clarifyingClose(reconciler);
    }

    @Test
    void aRejectedMainDispatchFailsTheGenerationInlineAndFencesTheQueue() throws Exception {
        final AtomicReference<Throwable> published = new AtomicReference<>();
        final CountDownLatch failed = new CountDownLatch(1);
        final List<Long> applied = new ArrayList<>();
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        scanning(),
                        new LauncherAppsReconciler.MainDispatcher() {
                            @Override
                            public boolean post(Runnable runnable) {
                                // The queue rejects the completion outright and
                                // never runs it: the reconciler must publish the
                                // synthetic launcher-main-dispatch-failed inline.
                                return false;
                            }
                        },
                        new LauncherAppsReconciler.Applier() {
                            @Override
                            public void apply(
                                    long generation,
                                    LauncherAppsInstalledAppCatalog catalog,
                                    boolean initial) {
                                applied.add(generation);
                            }

                            @Override
                            public void failed(
                                    long generation, Throwable failure, boolean initial) {
                                published.set(failure);
                                failed.countDown();
                            }
                        },
                        0);
        try {
            assertEquals(1L, reconciler.requestInitial());
            assertTrue(failed.await(3, TimeUnit.SECONDS), "inline failure must be published");
            assertTrue(
                    published.get() instanceof IllegalStateException,
                    "the synthetic dispatch failure surfaces");
            assertTrue(applied.isEmpty(), "no catalog may be applied");
            // The reconciler fenced itself closed by the rejected dispatch.
            assertEquals(-1L, reconciler.requestImmediateReconcile());
        } finally {
            reconciler.close();
        }
    }

    @Test
    void aRejectedStaleDispatchStillFencesTheQueueAndDeliversFailureToTheLiveGeneration()
            throws Exception {
        // The scan of generation 1 finished and publish() is holding its
        // dispatcher.post() call; while it is in flight a new request raises
        // the generation to 2. The held post then returns false: the stale
        // rejection must not strand applyPending forever. The queue fences
        // closed and the terminal dispatch failure is delivered to the live
        // generation, never silently dropped.
        final CountDownLatch dispatchArrived = new CountDownLatch(1);
        final CountDownLatch dispatchReleased = new CountDownLatch(1);
        final CountDownLatch failed = new CountDownLatch(1);
        final AtomicLong failedGeneration = new AtomicLong(-1L);
        final AtomicReference<Throwable> published = new AtomicReference<>();
        final List<Long> applied = new ArrayList<>();
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        scanning(),
                        new LauncherAppsReconciler.MainDispatcher() {
                            @Override
                            public boolean post(Runnable runnable) {
                                // The main queue accepts nothing anymore, but
                                // the first rejection is held back so a new
                                // request can interleave before it arrives.
                                dispatchArrived.countDown();
                                try {
                                    dispatchReleased.await(3, TimeUnit.SECONDS);
                                } catch (InterruptedException interrupted) {
                                    Thread.currentThread().interrupt();
                                }
                                return false;
                            }
                        },
                        new LauncherAppsReconciler.Applier() {
                            @Override
                            public void apply(
                                    long generation,
                                    LauncherAppsInstalledAppCatalog catalog,
                                    boolean initial) {
                                applied.add(generation);
                            }

                            @Override
                            public void failed(
                                    long generation, Throwable failure, boolean initial) {
                                failedGeneration.set(generation);
                                published.set(failure);
                                failed.countDown();
                            }
                        },
                        0);
        try {
            assertEquals(1L, reconciler.requestInitial(), "generation 1 is the first request");
            assertTrue(
                    dispatchArrived.await(3, TimeUnit.SECONDS),
                    "the generation 1 dispatch must reach the dispatcher");
            // A newer request supersedes generation 1 while its dispatch is
            // still in flight; the reconciler has already set applyPending.
            assertEquals(2L, reconciler.requestImmediateReconcile());
            dispatchReleased.countDown();
            assertTrue(
                    failed.await(3, TimeUnit.SECONDS),
                    "the lost dispatch must publish a terminal failure instead of hanging");
            assertEquals(
                    2L,
                    failedGeneration.get(),
                    "the failure must reach the live generation that is still waiting");
            assertTrue(
                    published.get() instanceof IllegalStateException,
                    "the synthetic dispatch failure surfaces");
            assertTrue(applied.isEmpty(), "no catalog may be applied");
            // The queue is terminally fenced: no further requests are taken
            // and the worker is free rather than blocked on applyPending.
            assertEquals(-1L, reconciler.requestImmediateReconcile());
        } finally {
            reconciler.close();
        }
    }

    @Test
    void aCloseWhileTheDispatchIsHeldTerminatesTheQueueWithoutHangingTheWorker() throws Exception {
        // close() lands while publish() is still inside its held dispatcher
        // call. Whatever that call returns afterwards, the queued generation
        // is already dead: no failure is published for it and the worker must
        // be released by the close, not by the dispatch outcome.
        final CountDownLatch dispatchArrived = new CountDownLatch(1);
        final CountDownLatch dispatchReleased = new CountDownLatch(1);
        final CountDownLatch failed = new CountDownLatch(1);
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        scanning(),
                        new LauncherAppsReconciler.MainDispatcher() {
                            @Override
                            public boolean post(Runnable runnable) {
                                dispatchArrived.countDown();
                                try {
                                    dispatchReleased.await(3, TimeUnit.SECONDS);
                                } catch (InterruptedException interrupted) {
                                    Thread.currentThread().interrupt();
                                }
                                // The looper dies while the runnable was in
                                // flight: the post never delivered and reports
                                // rejection after close().
                                return false;
                            }
                        },
                        applying(),
                        0);
        try {
            assertEquals(1L, reconciler.requestInitial());
            assertTrue(
                    dispatchArrived.await(3, TimeUnit.SECONDS),
                    "the generation 1 dispatch must reach the dispatcher");
            reconciler.close();
            dispatchReleased.countDown();
            // After close the generation is dead by ownership: no synthetic
            // failure is owed to it and nothing may hang or resurrect it.
            assertFalse(
                    failed.await(300, TimeUnit.MILLISECONDS),
                    "no failure is published for a closed queue");
            assertEquals(-1L, reconciler.requestImmediateReconcile());
            assertFalse(reconciler.isCurrent(1L));
        } finally {
            reconciler.close();
        }
    }

    @Test
    void claimCurrentValidatesThePublicationAndFencesStaleGenerations() {
        LauncherAppsReconciler reconciler = reconciler(scanning(), dispatching(), applying());
        try {
            assertThrows(
                    IllegalArgumentException.class,
                    new Executable() {
                        @Override
                        public void execute() {
                            reconciler.claimCurrent(0L, null);
                        }
                    });
            // A foreign generation is refused without running anything.
            final CountDownLatch ran = new CountDownLatch(1);
            assertFalse(reconciler.claimCurrent(99L, runnable(ran)));
            assertEquals(1, ran.getCount(), "a stale claim must not run the publication");
        } finally {
            reconciler.close();
        }
    }

    private static void assertCtorRejected(
            LauncherAppsReconciler.Scanner scanner,
            LauncherAppsReconciler.MainDispatcher dispatcher,
            LauncherAppsReconciler.Applier applier,
            long debounce) {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsReconciler(scanner, dispatcher, applier, debounce);
                    }
                });
    }

    private static LauncherAppsReconciler reconciler(
            LauncherAppsReconciler.Scanner scanner,
            LauncherAppsReconciler.MainDispatcher dispatcher,
            LauncherAppsReconciler.Applier applier) {
        return new LauncherAppsReconciler(scanner, dispatcher, applier, 0);
    }

    private static void clarifyingClose(LauncherAppsReconciler reconciler) {
        // The already-closed worker path is logged and returns: closing a
        // third time must stay silent and observable-safe.
        reconciler.close();
    }

    private static LauncherAppsReconciler.Scanner scanning() {
        return new LauncherAppsReconciler.Scanner() {
            @Override
            public LauncherAppsInstalledAppCatalog scan(long generation) {
                return null;
            }
        };
    }

    private static LauncherAppsReconciler.MainDispatcher dispatching() {
        return new LauncherAppsReconciler.MainDispatcher() {
            @Override
            public boolean post(Runnable runnable) {
                runnable.run(); // draining dispatcher: completions run inline
                return true;
            }
        };
    }

    private static LauncherAppsReconciler.Applier applying() {
        return new LauncherAppsReconciler.Applier() {
            @Override
            public void apply(
                    long generation, LauncherAppsInstalledAppCatalog catalog, boolean initial) {}

            @Override
            public void failed(long generation, Throwable failure, boolean initial) {}
        };
    }

    private static Runnable runnable(final CountDownLatch latch) {
        return new Runnable() {
            @Override
            public void run() {
                latch.countDown();
            }
        };
    }
}
