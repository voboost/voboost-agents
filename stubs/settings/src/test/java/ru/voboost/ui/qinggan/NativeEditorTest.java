package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import android.app.Activity;
import android.app.Dialog;
import android.os.Looper;
import android.view.View;
import com.pateo.material.widgets.QGRadioGroup;
import com.qinggan.app.setting.R;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import ru.voboost.ui.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeEditorTest {
    private Panel panel() {
        return Panel.of().section(SectionSpec.of("outing")
            .radio(radio("exit-target")).radio(radio("above-speed"))
            .button(ButtonSpec.of("save", Lang.of("en", "Save")))
            .button(ButtonSpec.of("cancel", Lang.of("en", "Cancel")).secondary(true)));
    }
    private RadioSpec radio(String key) {
        return RadioSpec.of(key).option("a", Lang.of("en", "A"))
            .option("b", Lang.of("en", "B")).selected("a");
    }
    @Test public void weightedNativeChildrenRetainSliderAndPairWidth() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View content = Screen.compose(activity, "en", "native-editor-test", panel());
        content.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, 1920, 720);
        QGRadioGroup first = content.findViewById(R.id.rg_steering_wheel);
        QGRadioGroup second = content.findViewById(R.id.rg_drive_control);
        assertEquals(first.getWidth(), second.getWidth());
        assertEquals(2, second.getChildCount());
        for (QGRadioGroup group : new QGRadioGroup[]{first, second}) {
            int slider = group.sliderWidth();
            assertTrue(slider > 0);
            assertEquals(0, group.getChildAt(1).getLayoutParams().width);
            group.getChildAt(1).performClick();
            assertEquals(slider, group.sliderWidth());
            assertEquals(group.getChildAt(0).getWidth(), group.getChildAt(1).getWidth());
        }
    }
    @Test public void oldProgrammaticDismissCannotCancelNewDraft() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        String owner = "vehicle-drive-outing";
        Registration publication = ru.voboost.agents.vehicle.drive.outing.VehicleDriveOutingUiPublication.publish(
                AgentUi.forOwner(owner),
                ru.voboost.agents.vehicle.drive.outing.VehicleDriveOutingPolicyConfig.original(),
                (key, value) -> {});
        ScreenHost.Session next = null;
        try {
            Panel original = State.get().latest().get(0).panel();
            ScreenHost.Session old = ScreenHost.open(activity, owner, original);
            old.close();
            Events.get().emit(owner, "exit-target", "previous");
            Panel drafted = State.get().latest().get(0).panel();
            next = ScreenHost.open(activity, owner, drafted);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            RadioSpec after = (RadioSpec) State.get().latest().get(0).panel().sections().get(0).fields().get(0);
            assertEquals("previous", after.selected());
            assertTrue(ShadowDialog.getLatestDialog().isShowing());
        } finally {
            if (next != null) next.close();
            publication.close();
        }
    }
    @Test public void saveDoesNotAlsoCancelAndBackCancelsOnce() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AtomicInteger cancels = new AtomicInteger();
        Registration events = Events.get().on("native-editor-test", "cancel", v -> cancels.incrementAndGet());
        ScreenHost.Session session = ScreenHost.open(activity, "native-editor-test", panel());
        Events.get().emit("native-editor-test", "save", "click");
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, cancels.get());
        session = ScreenHost.open(activity, "native-editor-test", panel());
        Dialog dialog = ShadowDialog.getLatestDialog();
        dialog.cancel();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, cancels.get());
        session.close(); events.close();
    }
}
