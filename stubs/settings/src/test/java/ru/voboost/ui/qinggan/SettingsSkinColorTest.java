package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;

import android.graphics.drawable.ColorDrawable;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import com.pateo.material.widgets.QGRadioGroup;
import com.qinggan.theme.SkinResourceManager;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Lang;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.SectionSpec;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
public class SettingsSkinColorTest {
    @After public void reset() { SkinResourceManager.enabled = false; SkinResourceManager.light = false; }

    @Test public void checkboxSectionRetainsThemeBindingAlongsideNativeMotionAndContent() {
        SkinResourceManager.enabled = true;
        android.content.Context context = RuntimeEnvironment.getApplication();
        SectionSpec spec = SectionSpec.of("apps").title(Lang.of("en", "Applications"))
                .headerCheckbox(ru.voboost.ui.CheckboxSpec.of("all", Lang.of("en", "All")).checked(true))
                .checkbox(ru.voboost.ui.CheckboxSpec.of("app", Lang.of("en", "App")).checked(true));
        android.view.View module = Section.compose(context, "en", "launcher", spec);
        // The native animation adapter owns the unkeyed tag when its contract is available.
        module.setTag(new Object());
        Object tag = module.getTag();
        Object params = module.getLayoutParams();
        int dark = ((ColorDrawable) module.getBackground()).getColor();
        SkinResourceManager.light = true;
        Theme.apply(module);
        assertNotEquals(dark, ((ColorDrawable) module.getBackground()).getColor());
        assertSame(tag, module.getTag());
        assertSame(params, module.getLayoutParams());
        Section.refresh(module, "en", "launcher", spec);
        SkinResourceManager.light = false;
        Theme.apply(module);
        assertEquals(dark, ((ColorDrawable) module.getBackground()).getColor());
    }

    @Test public void activeSkinChangesRadioSelectorsAndSliderWithoutChangingSelectionOrGeometry() throws Exception {
        SkinResourceManager.enabled = true;
        RadioSpec spec = RadioSpec.of("mode").option("a", Lang.of("en", "A"))
                .option("b", Lang.of("en", "B")).selected("a");
        LinearLayout row = (LinearLayout) Radio.compose(RuntimeEnvironment.getApplication(), "en", "settings", spec);
        QGRadioGroup group = (QGRadioGroup) row.getChildAt(0);
        RadioButton selected = (RadioButton) group.getChildAt(0);
        RadioButton other = (RadioButton) group.getChildAt(1);
        Object params = other.getLayoutParams();
        int width = other.getLayoutParams().width;
        assertEquals(0xffcacaca, other.getCurrentTextColor());
        SkinResourceManager.light = true;
        Theme.apply(row);
        assertEquals(0xffffffff, selected.getCurrentTextColor());
        assertEquals(0xff2d3442, other.getCurrentTextColor());
        other.setPressed(true);
        other.setEnabled(false);
        assertEquals("OEM radio selector depends on checked state only", 0xff2d3442, other.getCurrentTextColor());
        other.setEnabled(true);
        other.setPressed(false);
        assertSame(params, other.getLayoutParams());
        assertEquals(width, other.getLayoutParams().width);
        assertEquals(selected.getId(), group.getCheckedRadioButtonId());
        assertEquals(0xffffffff, ((ColorDrawable) group.getBackground()).getColor());
        java.lang.reflect.Field drawable = QGRadioGroup.class.getDeclaredField("drawable");
        drawable.setAccessible(true);
        assertEquals(0xff79bbfd, ((ColorDrawable) drawable.get(group)).getColor());
        android.graphics.Rect bounds = new android.graphics.Rect(((ColorDrawable) drawable.get(group)).getBounds());
        SkinResourceManager.light = false;
        Theme.apply(row);
        assertEquals(0xffcacaca, other.getCurrentTextColor());
        assertEquals(0xffffffff, selected.getCurrentTextColor());
        assertEquals(bounds, ((ColorDrawable) drawable.get(group)).getBounds());
        assertEquals(selected.getId(), group.getCheckedRadioButtonId());
    }

    @Test public void actionKeepsIndependentBackgroundTextStatesAndSectionHintBindings() {
        SkinResourceManager.enabled = true;
        android.content.Context context = RuntimeEnvironment.getApplication();
        android.widget.Button action = (android.widget.Button) Button.compose(context, "en", "settings",
                ButtonSpec.of("delete", Lang.of("en", "Delete")), OemActionStyle.resolve(context));
        TextView hint = (TextView) Section.descriptionHint(context, "en",
                SectionSpec.of("hint").description(Lang.of("en", "Description")));
        assertEquals(0xffffffff, action.getCurrentTextColor());
        Object params = action.getLayoutParams();
        SkinResourceManager.light = true;
        Theme.apply(action);
        Theme.apply(hint);
        assertSame(params, action.getLayoutParams());
        assertEquals(0xffffffff, ((ColorDrawable) action.getBackground().getCurrent()).getColor());
        assertEquals(0xff2d3442, action.getCurrentTextColor());
        action.setPressed(true);
        assertEquals(0xff2d3442, action.getCurrentTextColor());
        assertEquals(0x80ffffff, ((ColorDrawable) action.getBackground().getCurrent()).getColor());
        action.setEnabled(false);
        assertEquals(0xff2d3442, action.getCurrentTextColor());
        assertEquals(0x80ffffff, ((ColorDrawable) action.getBackground().getCurrent()).getColor());
        action.setPressed(false);
        assertEquals(0xff2d3442, action.getCurrentTextColor());
        assertEquals(0xffffffff, ((ColorDrawable) action.getBackground().getCurrent()).getColor());
        assertEquals(0x802d3442, hint.getCurrentTextColor());
        SkinResourceManager.light = false;
        Theme.apply(action);
        action.setEnabled(true);
        action.setPressed(false);
        assertEquals(0xffffffff, action.getCurrentTextColor());
        assertEquals(0xff373f4a, ((ColorDrawable) action.getBackground().getCurrent()).getColor());
        Theme.apply(hint);
        assertEquals(0x80ffffff, hint.getCurrentTextColor());
    }
    public static class StockCheckbox extends com.qinggan.app.setting.widget.rc4.ItemSwitcherView {
        int updates;
        StockCheckbox(android.content.Context context) { super(context); }
        @Override public void updateTheme() { updates++; }
    }
    public static class StockHeader extends com.qinggan.setting.netlib.widget.TitleSwitcherView {
        int updates;
        StockHeader(android.content.Context context) { super(context); }
        @Override public void updateTheme() { updates++; }
    }

    @Test public void themePassDelegatesStockCheckboxAndHeaderWithoutReplacingThem() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        LinearLayout root = new LinearLayout(context);
        StockCheckbox checkbox = new StockCheckbox(context);
        StockHeader header = new StockHeader(context);
        checkbox.setChecked(true);
        header.setTitleTv("Title");
        root.addView(header);
        root.addView(checkbox);
        for (boolean light : new boolean[] {false, true, false}) {
            SkinResourceManager.light = light;
            Theme.apply(root);
        }
        assertEquals(3, checkbox.updates);
        assertEquals(3, header.updates);
        assertSame(header, root.getChildAt(0));
        assertSame(checkbox, root.getChildAt(1));
        assertTrue(checkbox.toggle().isChecked());
        assertEquals("Title", header.title());
    }

    @Test public void confirmationUsesTheOemDialogWhichOwnsItsTheme() {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        try {
            Dialog.show(activity, "Message", "OK", "Cancel", new Dialog.Listener() {
                public void onConfirmed() {}
                public void onCancelled() {}
            });
            android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertTrue(dialog instanceof com.pateo.material.dialog.QGVoyahDialog);
            assertTrue(dialog.isShowing());
            dialog.dismiss();
        } finally { activity.finish(); }
    }

}
