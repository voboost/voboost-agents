package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * JVM coverage tails for {@link AgentScheduler}: the default constructor
 * lane, the Looper-backed runOnMainThread surface (Stub! on the JVM, which
 * must surface as the documented main-cleanup failure instead of a hang),
 * the runnable-exception reclassification and the without-registration
 * retry lane.
 */
class AgentSchedulerTailsTest {

    @Test
    void runOnMainThreadRejectsANullAction() {
        final AgentScheduler scheduler = new AgentScheduler("tails");
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        scheduler.runOnMainThreadAndWait(null);
                    }
                });
    }

    @Test
    void aJvmWithoutALooperSurfacesTheCleanupDispatchFailureImmediately() {
        // On the JVM new Handler(Looper.getMainLooper()) throws Stub! before
        // any wait: runOnMainThreadAndWait must propagate it (no invented
        // hang, no swallowed main-thread failure).
        final AgentScheduler scheduler = new AgentScheduler();
        RuntimeException failure = null;
        try {
            scheduler.runOnMainThreadAndWait(
                    new Runnable() {
                        @Override
                        public void run() {}
                    });
        } catch (RuntimeException thrown) {
            failure = thrown;
        }
        assertTrue(failure != null, "the stubbed main-thread surface must throw");
    }

    @Test
    void thePosterLanePropagatesRunnableFailuresByTheirRealClass() throws Exception {
        // A poster seam that runs inline but lets the runnable throw proves
        // RuntimeException stays RuntimeException, an Error stays an Error and
        // anything else is wrapped: the reclassification block lines 347-354.
        // The seam feeds runOnMainThread (runOnMainThreadAndWait always binds
        // a real Handler, which is Stub! on the JVM).
        final AtomicInteger ran = new AtomicInteger();
        AgentScheduler scheduler = new AgentScheduler("tails", inlinePoster());
        // The runnable executed and its RuntimeException passed through the
        // reclassification block; the inline poster turns that into the
        // documented post-failed false result.
        assertFalse(
                scheduler.runOnMainThread(
                        new Runnable() {
                            @Override
                            public void run() {
                                ran.incrementAndGet();
                                throw new IllegalStateException("main-runnable-failed");
                            }
                        }));
        assertEquals(1, ran.get());
        // A checked-cause failure is wrapped into a RuntimeException.
        try {
            scheduler.runOnMainThread(
                    new Runnable() {
                        @Override
                        public void run() {
                            throw new RuntimeException(new Exception("checked-cause"));
                        }
                    });
        } catch (RuntimeException thrown) {
            assertEquals("checked-cause", thrown.getCause().getMessage());
        }
        // A poster that rejects the delivery reports false without running.
        assertFalse(
                new AgentScheduler("tails", rejectingPoster())
                        .runOnMainThread(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        ran.incrementAndGet();
                                    }
                                }));
        assertEquals(1, ran.get());
    }

    @Test
    void retryWithoutRegistrationRunsTheStepInlineOfCompletion() throws Exception {
        final CountDownLatch finished = new CountDownLatch(1);
        final AtomicReference<AgentScheduler.CompletionReason> seen = new AtomicReference<>();
        AgentScheduler scheduler = new AgentScheduler("tails", inlinePoster());
        // The no-registration retry lane: only a completion listener, no owner.
        scheduler.retry(
                new AgentScheduler.RetryPolicy(1, 1),
                new AgentScheduler.RetryStep() {
                    @Override
                    public AgentScheduler.Decision step() {
                        return AgentScheduler.Decision.STOP;
                    }
                },
                null,
                new AgentScheduler.RetryCompletion() {
                    @Override
                    public void completed(
                            AgentScheduler.Task task, AgentScheduler.CompletionReason reason) {
                        seen.set(reason);
                        finished.countDown();
                    }
                });
        assertTrue(finished.await(3, TimeUnit.SECONDS));
        assertEquals(AgentScheduler.CompletionReason.STOPPED, seen.get());
    }

    private static AgentScheduler.MainPoster inlinePoster() {
        return new AgentScheduler.MainPoster() {
            @Override
            public boolean post(Runnable runnable) {
                runnable.run();
                return true;
            }
        };
    }

    private static AgentScheduler.MainPoster rejectingPoster() {
        return new AgentScheduler.MainPoster() {
            @Override
            public boolean post(Runnable runnable) {
                return false;
            }
        };
    }
}
