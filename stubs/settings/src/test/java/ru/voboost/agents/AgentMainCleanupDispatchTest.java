package ru.voboost.agents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicReference;

import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/** Cleanup dispatch must wait for the real main queue and preserve the action's failure. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public final class AgentMainCleanupDispatchTest {
    @Test
    public void backgroundCleanupRunsOnMainBeforeTheCallerReturns() throws Exception {
        final AtomicReference<Looper> executed = new AtomicReference<>();
        Throwable result = dispatch(new Runnable() {
            @Override
            public void run() {
                executed.set(Looper.myLooper());
            }
        });
        assertEquals(null, result);
        assertSame(Looper.getMainLooper(), executed.get());
    }

    @Test
    public void backgroundCleanupPreservesRuntimeAndErrorIdentity() throws Exception {
        final RuntimeException runtime = new IllegalStateException("cleanup-runtime");
        assertSame(runtime, dispatch(new Runnable() {
            @Override
            public void run() {
                throw runtime;
            }
        }));
        final AssertionError error = new AssertionError("cleanup-error");
        assertSame(error, dispatch(new Runnable() {
            @Override
            public void run() {
                throw error;
            }
        }));
    }

    @Test
    public void checkedCleanupFailureRetainsItsOriginalCause() throws Exception {
        final Exception cause = new Exception("cleanup-checked");
        Throwable failure = dispatch(new Runnable() {
            @Override
            public void run() {
                AgentMainCleanupDispatchTest.<RuntimeException>throwUnchecked(cause);
            }
        });
        assertEquals("main-cleanup-failed", failure.getMessage());
        assertSame(cause, failure.getCause());
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void throwUnchecked(Throwable failure) throws T {
        throw (T) failure;
    }

    @Test
    public void interruptedWaitRetainsTheInterruptionAndFailsObservably() throws Exception {
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final AtomicReference<Boolean> interrupted = new AtomicReference<>();
        Thread caller = new Thread(new Runnable() {
            @Override
            public void run() {
                Thread.currentThread().interrupt();
                try {
                    new AgentScheduler("cleanup").runOnMainThreadAndWait(new Runnable() {
                        @Override
                        public void run() {}
                    });
                } catch (Throwable value) {
                    failure.set(value);
                    interrupted.set(Thread.currentThread().isInterrupted());
                }
            }
        });
        caller.start();
        caller.join(3000);
        assertTrue("interrupted caller must terminate", !caller.isAlive());
        assertEquals("main-cleanup-interrupted", failure.get().getMessage());
        assertEquals(Boolean.TRUE, interrupted.get());
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static Throwable dispatch(final Runnable action) throws Exception {
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread caller = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    new AgentScheduler("cleanup").runOnMainThreadAndWait(action);
                } catch (Throwable value) {
                    failure.set(value);
                }
            }
        });
        caller.start();
        long deadline = System.nanoTime() + 3_000_000_000L;
        while (caller.getState() != Thread.State.TIMED_WAITING && caller.isAlive()) {
            assertTrue("caller must reach the main-queue wait", System.nanoTime() < deadline);
            Thread.yield();
        }
        assertTrue("caller must wait until main executes cleanup", caller.isAlive());
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        caller.join(3000);
        assertTrue("caller must terminate after cleanup", !caller.isAlive());
        return failure.get();
    }
}
