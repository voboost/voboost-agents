package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import android.app.Activity;

import com.pateo.material.dialog.QGVoyahDialog;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowDialog;

/** Exercises expiry inside the actual production OEM show and listener calls. */
@RunWith(RobolectricTestRunner.class)
@Config(
        sdk = {28, 30},
        shadows = UninstallDialogAttachLifecycleTest.ControlledShow.class)
public class UninstallDialogAttachLifecycleTest {
    private static final int FAST = 0;
    private static final int TIMEOUT = 1;
    private static final int INTERRUPT = 2;
    private static final int CONFIRM = 3;
    private static final int FAIL = 4;

    private static volatile Thread caller;
    private static volatile int mode;
    private static volatile boolean enteredShow;

    @Implements(android.app.Dialog.class)
    public static class ControlledShow extends ShadowDialog {
        @Implementation
        protected void show() {
            enteredShow = true;
            if (mode == TIMEOUT || mode == INTERRUPT) {
                if (mode == INTERRUPT) caller.interrupt();
                joinCaller();
                super.show();
            } else {
                super.show();
                if (mode == CONFIRM) {
                    ((QGVoyahDialog) ShadowDialog.getLatestDialog()).performButton1Click();
                    joinCaller();
                }
                if (mode == FAIL) throw new IllegalStateException("fixture-show-failure");
            }
        }

        private void joinCaller() {
            try {
                caller.join(5000L);
            } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
            }
            assertFalse("the waiting caller must finish", caller.isAlive());
        }
    }

    public static class HoldingActivity extends Activity {
        final CopyOnWriteArrayList<Runnable> queued = new CopyOnWriteArrayList<>();

        @Override
        public Executor getMainExecutor() {
            return new Executor() {
                @Override
                public void execute(Runnable task) {
                    queued.add(task);
                }
            };
        }
    }

    private ActivityController<HoldingActivity> controller;
    private final AtomicInteger confirmed = new AtomicInteger();
    private final AtomicInteger cancelled = new AtomicInteger();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private final AtomicBoolean interrupted = new AtomicBoolean();

    private HoldingActivity start(int selectedMode) {
        mode = selectedMode;
        enteredShow = false;
        controller = Robolectric.buildActivity(HoldingActivity.class);
        final HoldingActivity activity = controller.setup().get();
        caller =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    Dialog.show(
                                            activity,
                                            "Uninstall?",
                                            "Remove",
                                            "Cancel",
                                            new Dialog.Listener() {
                                                @Override
                                                public void onConfirmed() {
                                                    confirmed.incrementAndGet();
                                                }

                                                @Override
                                                public void onCancelled() {
                                                    cancelled.incrementAndGet();
                                                }
                                            },
                                            selectedMode == FAST || selectedMode == FAIL
                                                    ? 5000L
                                                    : 500L);
                                } catch (Throwable caught) {
                                    failure.set(caught);
                                } finally {
                                    interrupted.set(Thread.currentThread().isInterrupted());
                                }
                            }
                        });
        caller.start();
        long deadline = System.nanoTime() + 1000000000L;
        while (activity.queued.isEmpty() && System.nanoTime() < deadline) Thread.yield();
        assertFalse("production must queue the attach task", activity.queued.isEmpty());
        return activity;
    }

    private QGVoyahDialog runAttach(HoldingActivity activity) throws Exception {
        activity.queued.remove(0).run();
        caller.join(5000L);
        assertFalse(caller.isAlive());
        while (!activity.queued.isEmpty()) activity.queued.remove(0).run();
        Shadows.shadowOf(activity.getMainLooper()).idle();
        assertTrue("production must reach OEM show", enteredShow);
        return (QGVoyahDialog) ShadowDialog.getLatestDialog();
    }

    private void assertExpired(QGVoyahDialog dialog, String reason) {
        assertNotNull(failure.get());
        assertEquals(reason, failure.get().getMessage());
        assertNotNull(dialog);
        assertFalse("expiry must close a late attached window", dialog.isShowing());
        dialog.performButton1Click();
        dialog.performButton2Click();
        dialog.dismiss();
        assertEquals("expiry must fence retained confirmation callbacks", 0, confirmed.get());
        assertEquals("cleanup must not deliver cancellation", 0, cancelled.get());
    }

    @Test
    public void timeoutDuringShowClosesTheExpiredDialog() throws Exception {
        assertExpired(runAttach(start(TIMEOUT)), "dialog-show-attach-timeout");
    }

    @Test
    public void interruptionDuringShowClosesTheExpiredDialog() throws Exception {
        assertExpired(runAttach(start(INTERRUPT)), "dialog-show-attach-interrupted");
        assertTrue("the worker must retain its interrupted status", interrupted.get());
    }

    @Test
    public void confirmationBeforeWaitExpiryWinsOnce() throws Exception {
        QGVoyahDialog dialog = runAttach(start(CONFIRM));
        assertNull("a delivered confirmation must not also become unavailable", failure.get());
        dialog.performButton1Click();
        dialog.performButton2Click();
        dialog.dismiss();
        assertEquals(1, confirmed.get());
        assertEquals(0, cancelled.get());
    }

    @Test
    public void fastAsyncShowStillConfirmsOnce() throws Exception {
        QGVoyahDialog dialog = runAttach(start(FAST));
        assertNull(failure.get());
        assertTrue(dialog.isShowing());
        dialog.performButton1Click();
        dialog.performButton1Click();
        assertEquals(1, confirmed.get());
        assertEquals(0, cancelled.get());
    }

    @Test
    public void failureAfterAttachClosesWithoutDeliveringAnOutcome() throws Exception {
        assertExpired(runAttach(start(FAIL)), "fixture-show-failure");
    }

    @Test
    public void queuedInterruptionCannotAttachOrDeliverLater() throws Exception {
        HoldingActivity activity = start(FAST);
        caller.interrupt();
        caller.join(5000L);
        assertFalse(caller.isAlive());
        assertEquals("dialog-show-attach-interrupted", failure.get().getMessage());
        assertTrue(interrupted.get());
        while (!activity.queued.isEmpty()) activity.queued.remove(0).run();
        Shadows.shadowOf(activity.getMainLooper()).idle();
        assertFalse(enteredShow);
        assertEquals(0, confirmed.get());
        assertEquals(0, cancelled.get());
    }

    @After
    public void cleanup() throws Exception {
        if (caller != null && caller.isAlive()) {
            caller.interrupt();
            caller.join(5000L);
        }
        android.app.Dialog dialog = ShadowDialog.getLatestDialog();
        if (dialog != null) dialog.dismiss();
        if (controller != null) controller.destroy();
        caller = null;
        mode = FAST;
    }
}
