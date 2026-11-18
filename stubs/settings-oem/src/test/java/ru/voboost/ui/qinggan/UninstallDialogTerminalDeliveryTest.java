package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;

import android.app.Activity;

/**
 * Remediation 2026-10-04 R6: the passive OEM dialog close (Back, outside
 * touch, focus change — the retained factory sets setCanceledOnTouchOutside
 * and dismiss-by-focus-change) must deliver the same terminal outcome the
 * buttons deliver, exactly once, so the uninstall one-shot gate never stays
 * busy. Driven through the production {@link Dialog#show} composition over
 * the real framework dialog plumbing.
 */
@RunWith(RobolectricTestRunner.class)
public class UninstallDialogTerminalDeliveryTest {

    private static final class Outcomes implements Dialog.Listener {
        final List<String> delivered = new ArrayList<>();

        @Override
        public void onConfirmed() {
            delivered.add("confirmed");
        }

        @Override
        public void onCancelled() {
            delivered.add("cancelled");
        }
    }

    @Test
    public void passiveCloseDeliversCancelledExactlyOnce() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.setup().get();
        Outcomes outcomes = new Outcomes();

        Dialog.show(activity, "message", "Remove", "Cancel", outcomes);

        android.app.Dialog dialog = ShadowDialog.getLatestDialog();
        assertTrue("the production show must attach a dialog", dialog != null);

        // The first passive close (Back / outside touch / focus change) is
        // the cancel terminal.
        dialog.dismiss();
        assertEquals(java.util.Collections.singletonList("cancelled"), outcomes.delivered);

        // Repeated passive closes must not re-deliver: exactly-once.
        dialog.dismiss();
        ShadowDialog.getLatestDialog().dismiss();
        assertEquals(java.util.Collections.singletonList("cancelled"), outcomes.delivered);
    }

    @Test
    public void confirmButtonOwnsTheTerminalAndSilencesThePassiveDismiss() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.setup().get();
        Outcomes outcomes = new Outcomes();

        Dialog.show(activity, "message", "Remove", "Cancel", outcomes);

        com.pateo.material.dialog.QGVoyahDialog dialog =
                (com.pateo.material.dialog.QGVoyahDialog) ShadowDialog.getLatestDialog();
        dialog.performButton1Click();

        assertEquals(
                "the confirm button delivers its own terminal exactly once",
                java.util.Collections.singletonList("confirmed"),
                outcomes.delivered);

        // The dismiss caused by the button (and any later passive close) must
        // not add a second terminal delivery.
        dialog.dismiss();
        assertEquals(
                java.util.Collections.singletonList("confirmed"),
                outcomes.delivered);
    }

    @Test
    public void cancelButtonOwnsTheTerminalAndSilencesThePassiveDismiss() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.setup().get();
        Outcomes outcomes = new Outcomes();

        Dialog.show(activity, "message", "Remove", "Cancel", outcomes);

        com.pateo.material.dialog.QGVoyahDialog dialog =
                (com.pateo.material.dialog.QGVoyahDialog) ShadowDialog.getLatestDialog();
        dialog.performButton2Click();

        assertEquals(
                java.util.Collections.singletonList("cancelled"),
                outcomes.delivered);
    }
}
