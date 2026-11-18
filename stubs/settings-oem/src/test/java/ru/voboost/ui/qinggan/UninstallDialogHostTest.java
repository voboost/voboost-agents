package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Remediation review round 2 regressions for the production dialog host.
 *
 * <p>R2: {@link CurrentActivity#resolve()} must read the live Activity from
 * the platform {@code ActivityThread.mActivities} record even though
 * {@code ActivityClientRecord.activity} is package-private on API28/API30
 * (the public {@code getField} lookup misses it and returned null while the
 * Activity was registered and alive).</p>
 *
 * <p>R17: an async show whose caller already timed out must never attach the
 * queued dialog later — the flow has already published its retryable outcome
 * and reset the one-shot gate.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
public class UninstallDialogHostTest {

    /** Captures the queued attach task instead of running it immediately. */
    public static class HoldingActivity extends Activity {
        Runnable queued;

        @Override
        public Executor getMainExecutor() {
            return new Executor() {
                @Override
                public void execute(Runnable task) {
                    queued = task;
                }
            };
        }
    }

    @Test
    public void resolverFindsTheRegisteredLiveActivity() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.setup().get();
        try {
            assertSame(
                    "the production resolver must read the live record's activity field",
                    activity,
                    CurrentActivity.resolve());
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void resolverSkipsAFinishedActivity() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.setup().get();
        ActivityController<Activity> background = Robolectric.buildActivity(Activity.class);
        background.setup().get();
        background.destroy();
        try {
            assertSame(
                    "a finished record must not win the foreground selection",
                    activity,
                    CurrentActivity.resolve());
        } finally {
            controller.destroy();
        }
        assertNull(
                "with no live Activity left the resolver must fail closed",
                CurrentActivity.resolve());
    }

    @Test
    public void timedOutShowMustNotAttachALateDialog() throws Exception {
        ActivityController<HoldingActivity> controller =
                Robolectric.buildActivity(HoldingActivity.class);
        HoldingActivity activity = controller.setup().get();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread caller =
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
                                                public void onConfirmed() {}

                                                @Override
                                                public void onCancelled() {}
                                            },
                                            150L);
                                } catch (Throwable caught) {
                                    failure.set(caught);
                                }
                            }
                        });
        caller.start();
        caller.join(5000L);
        assertTrue("the short-timeout caller must return", !caller.isAlive());
        assertTrue("the caller must observe the attach timeout", failure.get() != null);
        assertTrue(
                String.valueOf(failure.get()),
                failure.get() instanceof IllegalStateException
                        && "dialog-show-attach-timeout"
                                .equals(((IllegalStateException) failure.get()).getMessage()));
        assertTrue("the attach task must have been queued", activity.queued != null);

        // The caller already published its retryable failure; the queued task
        // must now be a no-op — no dialog, no terminal delivery.
        Runnable lateTask = activity.queued;
        lateTask.run();
        android.app.Dialog lateDialog = ShadowDialog.getLatestDialog();
        try {
            assertTrue(
                    "an expired show task must not attach a late dialog",
                    lateDialog == null || !lateDialog.isShowing());
        } finally {
            if (lateDialog != null) {
                lateDialog.dismiss();
            }
        }
    }

    @Test
    public void synchronousShowStillAttachesTheDialog() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.setup().get();
        final int[] outcomes = {0};
        Dialog.show(
                activity,
                "Uninstall?",
                "Remove",
                "Cancel",
                new Dialog.Listener() {
                    @Override
                    public void onConfirmed() {
                        outcomes[0]++;
                    }

                    @Override
                    public void onCancelled() {
                        outcomes[0] += 2;
                    }
                });
        android.app.Dialog dialog = ShadowDialog.getLatestDialog();
        assertTrue("the main-thread show must attach a dialog", dialog != null);
        dialog.dismiss();
        assertTrue("the passive close must deliver cancellation exactly once",
                outcomes[0] == 2);
        dialog.dismiss();
        try {
            assertTrue(outcomes[0] == 2);
        } finally {
            controller.destroy();
        }
    }
}
