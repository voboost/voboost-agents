package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.pateo.material.widgets.QGRadioGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import ru.voboost.ui.Lang;
import ru.voboost.ui.RadioSpec;

@RunWith(RobolectricTestRunner.class)
public final class RadioHostSurfaceTest {
    @Test public void pendingRadioDisablesEveryNativeOptionAndRefreshReenablesIt() {
        RadioSpec pending = options().enabled(false);
        LinearLayout row = (LinearLayout) Radio.compose(RuntimeEnvironment.getApplication(), "en", "launcher", pending);
        QGRadioGroup group = (QGRadioGroup) row.getChildAt(0);
        assertFalse(group.isEnabled());
        for (int i = 0; i < group.getChildCount(); i++) assertFalse(group.getChildAt(i).isEnabled());
        group.check(2);
        assertEquals("one", pending.selected());
        RadioSpec complete = options().selected("two");
        Radio.refresh(row, "en", complete);
        assertTrue(group.isEnabled());
        for (int i = 0; i < group.getChildCount(); i++) assertTrue(group.getChildAt(i).isEnabled());
        Radio.bindHostGroup("en", "launcher", pending, group);
        assertFalse(group.isEnabled());
        for (int i = 0; i < group.getChildCount(); i++) assertFalse(group.getChildAt(i).isEnabled());
    }
    @Test public void settingAndVehicleSettingKeepTheirOwnNativeSliders() {
        assertEquals("radio_button_height_checked", Radio.sliderDrawable("com.qinggan.app.setting"));
        assertEquals("radio_button_height_70_checked", Radio.sliderDrawable("com.qinggan.app.vehiclesetting"));
    }

    @Test public void applicationHintIsBesideWithoutDescriptionBottomGap() {
        RadioSpec spec = options().descriptionBeside(Lang.of("en", "Scale"));
        LinearLayout row = (LinearLayout) Radio.compose(RuntimeEnvironment.getApplication(), "en", "launcher", spec);
        assertEquals(LinearLayout.HORIZONTAL, row.getOrientation());
        assertTrue(row.getChildAt(0) instanceof QGRadioGroup);
        TextView hint = (TextView) row.getChildAt(1);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) hint.getLayoutParams();
        assertEquals(0, params.topMargin);
        assertEquals(0, params.bottomMargin);
        assertEquals(ComponentSpacing.BUTTON_DESCRIPTION_GAP, params.getMarginStart());
        assertEquals(ComponentSpacing.RADIO_TITLE_START, params.getMarginEnd());
        assertEquals(1f, params.weight, 0f);
        Radio.refresh(row, "en", options().descriptionBeside(Lang.of("en", "Display mode")));
        assertEquals("Display mode", hint.getText().toString());
    }

    @Test public void startupDescriptionRemainsBelowTheControl() {
        LinearLayout row = (LinearLayout) Radio.compose(RuntimeEnvironment.getApplication(), "en", "settings",
                options().description(Lang.of("en", "Starts with the car")));
        assertEquals(LinearLayout.VERTICAL, row.getOrientation());
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) row.getChildAt(1).getLayoutParams();
        assertEquals(ComponentSpacing.RADIO_DESCRIPTION_TOP, params.topMargin);
        assertEquals(ComponentSpacing.RADIO_DESCRIPTION_BOTTOM, params.bottomMargin);
    }

    @Test public void besideDescriptionRejectsVerticalOnlyContentInBothBuilderOrders() {
        try {
            options().title(Lang.of("en", "Title")).descriptionBeside(Lang.of("en", "Hint"));
            fail("title cannot share a single horizontal row");
        } catch (IllegalArgumentException expected) { }
        try {
            options().descriptionBeside(Lang.of("en", "Hint")).title(Lang.of("en", "Title"));
            fail("late title cannot share a single horizontal row");
        } catch (IllegalArgumentException expected) { }
        try {
            options().descriptionAbove(Lang.of("en", "Above")).descriptionBeside(Lang.of("en", "Hint"));
            fail("above hint cannot share a single horizontal row");
        } catch (IllegalArgumentException expected) { }
        try {
            options().descriptionBeside(Lang.of("en", "Hint")).descriptionAbove(Lang.of("en", "Above"));
            fail("late above hint cannot share a single horizontal row");
        } catch (IllegalArgumentException expected) { }
        assertFalse(options().descriptionBeside(Lang.of("en", "Hint"))
                .description(Lang.of("en", "Below")).hasDescriptionBeside());
    }

    @Test public void descriptionAboveUsesComponentTitlePresenceDefault() {
        LinearLayout row = (LinearLayout) Radio.compose(RuntimeEnvironment.getApplication(), "en", "launcher",
                options().descriptionAbove(Lang.of("en", "Explanation")));
        assertEquals(ComponentSpacing.RADIO_TITLELESS_DESCRIPTION_TOP,
                ((LinearLayout.LayoutParams) row.getChildAt(0).getLayoutParams()).topMargin);
        row = (LinearLayout) Radio.compose(RuntimeEnvironment.getApplication(), "en", "launcher",
                options().title(Lang.of("en", "Title")).descriptionAbove(Lang.of("en", "Explanation")));
        assertEquals(ComponentSpacing.RADIO_TITLE_GAP,
                ((LinearLayout.LayoutParams) row.getChildAt(1).getLayoutParams()).topMargin);
    }

    @Test public void hostSliderBindingSurvivesThemeRebinding() {
        boolean enabled = com.qinggan.theme.SkinResourceManager.enabled;
        boolean light = com.qinggan.theme.SkinResourceManager.light;
        try {
            com.qinggan.theme.SkinResourceManager.enabled = true;
            com.qinggan.theme.SkinResourceManager.light = false;
            LinearLayout row = (LinearLayout) Radio.compose(RuntimeEnvironment.getApplication(), "en", "settings", options());
            QGRadioGroup group = (QGRadioGroup) row.getChildAt(0);
            assertNotNull(group.sliderDrawable());
            assertEquals(0xff2781dd, ((android.graphics.drawable.ColorDrawable) group.sliderDrawable()).getColor());
            com.qinggan.theme.SkinResourceManager.light = true;
            Theme.apply(row);
            assertEquals(0xff79bbfd, ((android.graphics.drawable.ColorDrawable) group.sliderDrawable()).getColor());
        } finally {
            com.qinggan.theme.SkinResourceManager.enabled = enabled;
            com.qinggan.theme.SkinResourceManager.light = light;
        }
    }

    private static RadioSpec options() {
        return RadioSpec.of("mode").option("one", Lang.of("en", "One"))
                .option("two", Lang.of("en", "Two")).selected("one");
    }
}
