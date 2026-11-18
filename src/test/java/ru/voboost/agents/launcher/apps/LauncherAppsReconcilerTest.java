package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

class LauncherAppsReconcilerTest {
    @Test
    void ordinaryScannerFailureDispatchesTheExactCurrentFailureOnMain() throws Exception {
        final IllegalStateException failure = new IllegalStateException("scan-failed");
        final QueuedDispatcher dispatcher = new QueuedDispatcher();
        final AtomicReference<Throwable> published = new AtomicReference<>();
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        new LauncherAppsReconciler.Scanner() {
                            @Override
                            public LauncherAppsInstalledAppCatalog scan(long generation) {
                                throw failure;
                            }
                        },
                        dispatcher,
                        new LauncherAppsReconciler.Applier() {
                            @Override
                            public void apply(
                                    long generation,
                                    LauncherAppsInstalledAppCatalog catalog,
                                    boolean initial) {
                                throw new AssertionError("failure must not apply a catalog");
                            }

                            @Override
                            public void failed(long generation, Throwable value, boolean initial) {
                                assertEquals(1L, generation);
                                assertTrue(initial);
                                published.set(value);
                            }
                        },
                        0);
        try {
            assertEquals(1L, reconciler.requestInitial());
            assertTrue(dispatcher.posted.await(2, TimeUnit.SECONDS));

            dispatcher.runAll();

            assertSame(failure, published.get());
        } finally {
            reconciler.close();
        }
    }

    @Test
    void workerFatalEscapesWithoutPublishingOrdinaryFailure() throws Exception {
        final ThreadDeath fatal = new ThreadDeath();
        final CountDownLatch uncaught = new CountDownLatch(1);
        final AtomicReference<Throwable> escaped = new AtomicReference<>();
        final AtomicInteger failures = new AtomicInteger();
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        new LauncherAppsReconciler.Scanner() {
                            @Override
                            public LauncherAppsInstalledAppCatalog scan(long generation) {
                                throw fatal;
                            }
                        },
                        new QueuedDispatcher(),
                        new LauncherAppsReconciler.Applier() {
                            @Override
                            public void apply(
                                    long generation,
                                    LauncherAppsInstalledAppCatalog catalog,
                                    boolean initial) {}

                            @Override
                            public void failed(
                                    long generation, Throwable failure, boolean initial) {
                                failures.incrementAndGet();
                            }
                        },
                        0);
        java.lang.reflect.Field workerField =
                LauncherAppsReconciler.class.getDeclaredField("worker");
        workerField.setAccessible(true);
        Thread worker = (Thread) workerField.get(reconciler);
        worker.setUncaughtExceptionHandler(
                new Thread.UncaughtExceptionHandler() {
                    @Override
                    public void uncaughtException(Thread thread, Throwable failure) {
                        escaped.set(failure);
                        uncaught.countDown();
                    }
                });

        reconciler.requestInitial();

        assertTrue(uncaught.await(2, TimeUnit.SECONDS));
        assertSame(fatal, escaped.get());
        assertEquals(0, failures.get());
        reconciler.close();
    }

    @Test
    void applyFatalEscapesAfterReleasingApplyQueue() throws Exception {
        final ThreadDeath fatal = new ThreadDeath();
        final AtomicInteger failures = new AtomicInteger();
        QueuedDispatcher dispatcher = new QueuedDispatcher();
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        new LauncherAppsReconciler.Scanner() {
                            @Override
                            public LauncherAppsInstalledAppCatalog scan(long generation) {
                                return catalog(generation);
                            }
                        },
                        dispatcher,
                        new LauncherAppsReconciler.Applier() {
                            @Override
                            public void apply(
                                    long generation,
                                    LauncherAppsInstalledAppCatalog catalog,
                                    boolean initial) {
                                throw fatal;
                            }

                            @Override
                            public void failed(
                                    long generation, Throwable failure, boolean initial) {
                                failures.incrementAndGet();
                            }
                        },
                        0);
        try {
            reconciler.requestInitial();
            assertTrue(dispatcher.posted.await(2, TimeUnit.SECONDS));

            ThreadDeath escaped =
                    assertThrows(
                            ThreadDeath.class,
                            new org.junit.jupiter.api.function.Executable() {
                                @Override
                                public void execute() {
                                    dispatcher.runAll();
                                }
                            });

            assertSame(fatal, escaped);
            assertEquals(0, failures.get());
            assertEquals(2, reconciler.requestImmediateReconcile());
        } finally {
            reconciler.close();
        }
    }

    @Test
    void staleWorkerResultNeverReachesMainApply() throws Exception {
        final CountDownLatch firstStarted = new CountDownLatch(1);
        final CountDownLatch releaseFirst = new CountDownLatch(1);
        final AtomicInteger scans = new AtomicInteger();
        final QueuedDispatcher dispatcher = new QueuedDispatcher();
        final List<Long> applied = new ArrayList<>();
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        new LauncherAppsReconciler.Scanner() {
                            @Override
                            public LauncherAppsInstalledAppCatalog scan(long generation)
                                    throws Throwable {
                                if (scans.incrementAndGet() == 1) {
                                    firstStarted.countDown();
                                    assertTrue(releaseFirst.await(2, TimeUnit.SECONDS));
                                }
                                return catalog(generation);
                            }
                        },
                        dispatcher,
                        applier(applied),
                        0);
        try {
            assertEquals(1, reconciler.requestInitial());
            assertTrue(firstStarted.await(2, TimeUnit.SECONDS));
            assertEquals(2, reconciler.requestPackageReconcile());
            releaseFirst.countDown();
            assertTrue(dispatcher.posted.await(2, TimeUnit.SECONDS));

            dispatcher.runAll();

            assertEquals(Collections.singletonList(2L), applied);
            assertEquals(2, scans.get());
        } finally {
            reconciler.close();
        }
    }

    @Test
    void closeFencesAlreadyPostedMainCompletion() throws Exception {
        QueuedDispatcher dispatcher = new QueuedDispatcher();
        final List<Long> applied = new ArrayList<>();
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        new LauncherAppsReconciler.Scanner() {
                            @Override
                            public LauncherAppsInstalledAppCatalog scan(long generation) {
                                return catalog(generation);
                            }
                        },
                        dispatcher,
                        applier(applied),
                        0);
        reconciler.requestInitial();
        assertTrue(dispatcher.posted.await(2, TimeUnit.SECONDS));

        reconciler.close();
        dispatcher.runAll();

        assertTrue(applied.isEmpty());
    }

    @Test
    void packageBurstCoalescesToNewestGeneration() throws Exception {
        final AtomicInteger scans = new AtomicInteger();
        QueuedDispatcher dispatcher = new QueuedDispatcher();
        final List<Long> applied = new ArrayList<>();
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        new LauncherAppsReconciler.Scanner() {
                            @Override
                            public LauncherAppsInstalledAppCatalog scan(long generation) {
                                scans.incrementAndGet();
                                return catalog(generation);
                            }
                        },
                        dispatcher,
                        applier(applied),
                        40);
        try {
            reconciler.requestPackageReconcile();
            reconciler.requestPackageReconcile();
            assertEquals(3, reconciler.requestPackageReconcile());
            assertTrue(dispatcher.posted.await(2, TimeUnit.SECONDS));

            dispatcher.runAll();

            assertEquals(1, scans.get());
            assertEquals(Collections.singletonList(3L), applied);
        } finally {
            reconciler.close();
        }
    }

    @Test
    void currentGenerationClaimFencesConcurrentRequestUntilPublicationCompletes() throws Exception {
        QueuedDispatcher dispatcher = new QueuedDispatcher();
        LauncherAppsReconciler reconciler =
                new LauncherAppsReconciler(
                        new LauncherAppsReconciler.Scanner() {
                            @Override
                            public LauncherAppsInstalledAppCatalog scan(long generation) {
                                return catalog(generation);
                            }
                        },
                        dispatcher,
                        applier(new ArrayList<Long>()),
                        0);
        try {
            final long generation = reconciler.requestInitial();
            final CountDownLatch publicationEntered = new CountDownLatch(1);
            final CountDownLatch releasePublication = new CountDownLatch(1);
            final CountDownLatch requestCompleted = new CountDownLatch(1);
            Thread claim =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    reconciler.claimCurrent(
                                            generation,
                                            new Runnable() {
                                                @Override
                                                public void run() {
                                                    publicationEntered.countDown();
                                                    try {
                                                        assertTrue(
                                                                releasePublication.await(
                                                                        2, TimeUnit.SECONDS));
                                                    } catch (InterruptedException failure) {
                                                        Thread.currentThread().interrupt();
                                                        throw new AssertionError(failure);
                                                    }
                                                }
                                            });
                                }
                            });
            claim.start();
            assertTrue(publicationEntered.await(2, TimeUnit.SECONDS));
            Thread request =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    reconciler.requestImmediateReconcile();
                                    requestCompleted.countDown();
                                }
                            });
            request.start();

            assertEquals(1L, requestCompleted.getCount());
            releasePublication.countDown();
            claim.join();
            request.join();

            assertEquals(0L, requestCompleted.getCount());
            assertEquals(generation + 1, reconciler.requestedGeneration());
        } finally {
            reconciler.close();
        }
    }

    private static LauncherAppsReconciler.Applier applier(final List<Long> applied) {
        return new LauncherAppsReconciler.Applier() {
            @Override
            public void apply(
                    long generation, LauncherAppsInstalledAppCatalog catalog, boolean initial) {
                applied.add(generation);
            }

            @Override
            public void failed(long generation, Throwable failure, boolean initial) {
                throw new AssertionError(failure);
            }
        };
    }

    private static LauncherAppsInstalledAppCatalog catalog(long generation) {
        return LauncherAppsInstalledAppCatalog.create(
                generation,
                Collections.<LauncherAppsInstalledAppDescriptor>emptyList(),
                Locale.ROOT);
    }

    private static final class QueuedDispatcher implements LauncherAppsReconciler.MainDispatcher {
        final CountDownLatch posted = new CountDownLatch(1);
        final List<Runnable> pending = new ArrayList<>();

        @Override
        public synchronized boolean post(Runnable runnable) {
            pending.add(runnable);
            posted.countDown();
            return true;
        }

        synchronized void runAll() {
            List<Runnable> copy = new ArrayList<>(pending);
            pending.clear();
            for (Runnable runnable : copy) runnable.run();
        }
    }
}
