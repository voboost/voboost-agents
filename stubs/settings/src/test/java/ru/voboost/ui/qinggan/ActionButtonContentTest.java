package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import android.content.Context;
import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Button;
import android.widget.TextView;

import com.qinggan.app.setting.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Events;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Registration;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = {28, 30})
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class ActionButtonContentTest {
    @Test
    public void labelledBusyActionKeepsTextBesideNativeSpinnerAndRestoresPadding() throws Exception {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class)
                .setup().visible().get();
        android.widget.FrameLayout parent = new android.widget.FrameLayout(activity);
        activity.setContentView(parent);
        ru.voboost.ui.qinggan.Button.ActionButton button =
                new ru.voboost.ui.qinggan.Button.ActionButton(activity, 0);
        button.setPaddingRelative(17, 3, 19, 5);
        parent.addView(button);
        ButtonSpec spec = ButtonSpec.of("loading", Lang.of("en", "Loading applications…"))
                .busy(true).busyText(true);
        ru.voboost.ui.qinggan.Button.refresh(button, "en", spec);
        parent.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
        parent.layout(0, 0, 1000, 1000);
        java.lang.reflect.Field field = button.getClass().getDeclaredField("progress");
        field.setAccessible(true);
        OemActionProgress progress = (OemActionProgress) field.get(button);
        int[] insets = OemActionProgress.textInsets(activity);
        assertEquals(button.getLeft() + insets[0], progress.view.getLeft());
        assertTrue(button.getPaddingStart() > insets[0] + progress.width);
        assertEquals(insets[1], button.getPaddingEnd());
        assertEquals("Loading applications…", button.getText().toString());
        assertFalse(button.isEnabled());
        ru.voboost.ui.qinggan.Button.refresh(button, "en", spec.busy(false));
        assertEquals(17, button.getPaddingStart());
        assertEquals(19, button.getPaddingEnd());
        assertTrue(button.isEnabled());
        assertNull(field.get(button));
        activity.finish();
    }
    @Test
    public void busyActionKeepsCaptionGeometryAndUsesNativeViewLifecycleOnRetryAndDetach() throws Exception {
        com.qinggan.theme.SkinResourceManager.enabled = true;
        try {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().visible().get();
        android.widget.FrameLayout parent = new android.widget.FrameLayout(activity);
        activity.setContentView(parent);
        int style = activity.getResources().getIdentifier("btn_size_28_bg", "style", activity.getPackageName());
        OemActionStyle.Action action = new OemActionStyle.Action(
                new LinearLayout.LayoutParams(-1, 140), new LinearLayout.LayoutParams(240, 70), style);
        ButtonSpec spec = ButtonSpec.of("uninstall", Lang.of("ru", "Удалить Voboost"));
        ru.voboost.ui.qinggan.Button.ActionButton button = (ru.voboost.ui.qinggan.Button.ActionButton)
                ru.voboost.ui.qinggan.Button.compose(activity, "ru", "owner", spec, action);
        parent.addView(button);
        int widthSpec = View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST);
        button.measure(widthSpec, heightSpec);
        int width = button.getMeasuredWidth(), height = button.getMeasuredHeight();
        ru.voboost.ui.qinggan.Button.refresh(button, "ru", spec.busy(true));
        button.measure(widthSpec, heightSpec);
        assertEquals(width, button.getMeasuredWidth());
        assertEquals(height, button.getMeasuredHeight());
        assertFalse(button.isEnabled());
        assertEquals("Удалить Voboost", button.getText().toString());
        java.lang.reflect.Field field = button.getClass().getDeclaredField("progress");
        field.setAccessible(true);
        OemActionProgress progress = (OemActionProgress) field.get(button);
        com.qinggan.setting.netlib.widget.LoadingView nativeView =
                (com.qinggan.setting.netlib.widget.LoadingView) progress.view;
        assertTrue(nativeView.running);
        assertTrue(nativeView.isAttachedToWindow());
        assertEquals(6, nativeView.startRadius);
        assertEquals(2, nativeView.endRadius);
        parent.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
        parent.layout(0, 0, 1000, 1000);
        assertEquals(button.getLeft() + (button.getWidth() - progress.width) / 2, nativeView.getLeft());
        assertEquals(button.getTop() + (button.getHeight() - progress.height) / 2, nativeView.getTop());
        assertEquals(progress.width, nativeView.getWidth());
        assertEquals(progress.height, nativeView.getHeight());
        int themes = nativeView.themes;
        Theme.apply(button);
        assertSame(progress, field.get(button));
        assertEquals(themes + 1, nativeView.themes);
        assertEquals(activity.getResources().getIdentifier("color_loading", "color", activity.getPackageName()), nativeView.themeColor);
        assertTrue(nativeView.running);
        ru.voboost.ui.qinggan.Button.refresh(button, "ru", spec.busy(false));
        assertTrue(button.isEnabled());
        assertFalse(nativeView.running);
        assertFalse(nativeView.isAttachedToWindow());
        assertNull(field.get(button));
        ru.voboost.ui.qinggan.Button.refresh(button, "ru", spec.busy(true));
        OemActionProgress retry = (OemActionProgress) field.get(button);
        nativeView = (com.qinggan.setting.netlib.widget.LoadingView) retry.view;
        assertNotSame(progress.view, nativeView);
        parent.removeView(button);
        assertFalse(nativeView.running);
        assertFalse(nativeView.isAttachedToWindow());
        assertNull(field.get(button));
        parent.addView(button);
        assertTrue(((com.qinggan.setting.netlib.widget.LoadingView)
                ((OemActionProgress) field.get(button)).view).running);
        ru.voboost.ui.qinggan.Button.refresh(button, "ru", spec.busy(false));
        activity.finish();
        } finally { com.qinggan.theme.SkinResourceManager.enabled = false; }
    }

    @Test
    public void nativeCapabilityFailureRestoresCaptionAndRetry() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        ru.voboost.ui.qinggan.Button.ActionButton button =
                new ru.voboost.ui.qinggan.Button.ActionButton(context, 0);
        button.setText("Uninstall Voboost");
        com.qinggan.setting.netlib.widget.LoadingView.failTheme = true;
        try {
            try {
                button.setBusy(true);
                fail("missing native capability must reject busy rendering");
            } catch (IllegalStateException expected) {
                assertEquals("oem-action-progress-capability-missing", expected.getMessage());
            }
            assertTrue(button.isEnabled());
            assertEquals("Uninstall Voboost", button.getText().toString());
            java.lang.reflect.Field field = button.getClass().getDeclaredField("progress");
            field.setAccessible(true);
            assertNull(field.get(button));
            com.qinggan.setting.netlib.widget.LoadingView.failTheme = false;
            button.setBusy(true);
            assertFalse(button.isEnabled());
            assertNotNull(field.get(button));
            button.setBusy(false);
            assertTrue(button.isEnabled());
        } finally {
            com.qinggan.setting.netlib.widget.LoadingView.failTheme = false;
        }
    }

    @Test
    public void nativeMinimumWidthRemainsVisibleWithAShortCaption() {
        Context context = RuntimeEnvironment.getApplication();
        Button button = new Button(context);
        button.setText("OK");
        button.setMinWidth(240);
        button.setMinimumWidth(240);
        ru.voboost.ui.qinggan.Button.fitContent(button, ComponentSpacing.BUTTON_HEIGHT);
        button.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST));
        assertTrue("native minimum must survive content fitting", button.getMeasuredWidth() >= 240);
    }

    @Test
    public void owningFixedSlotBecomesAMinimumAndLongCaptionsCanGrow() {
        Context context = RuntimeEnvironment.getApplication();
        int style = context.getResources().getIdentifier("btn_size_28_bg", "style", context.getPackageName());
        OemActionStyle.Action action = new OemActionStyle.Action(
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 140),
                new LinearLayout.LayoutParams(240, 70), style);
        Button button = (Button) ru.voboost.ui.qinggan.Button.compose(context, "en", "owner",
                ButtonSpec.of("action", Lang.of("en", "OK")), action);
        button.measure(View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
        assertEquals(LinearLayout.LayoutParams.WRAP_CONTENT, button.getLayoutParams().width);
        int shortWidth = button.getMeasuredWidth();
        assertTrue("the owning default slot is the minimum", shortWidth >= 240);
        button.setText("Uninstall Voboost and restore the original vehicle applications");
        button.measure(View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
        assertTrue("translated content may exceed the minimum: " + shortWidth + " -> " + button.getMeasuredWidth(),
                button.getMeasuredWidth() > shortWidth);
    }

    @Test
    public void sourceDefaultPaddingAddsMeasuredSpaceForEnglishRussianAndChinese() {
        Context context = RuntimeEnvironment.getApplication();
        for (String caption : new String[] {"Uninstall Voboost", "Удалить Voboost", "卸载 Voboost"}) {
            Button button = new Button(context);
            button.setText(caption);
            button.setPadding(0, 7, 0, 11);
            ru.voboost.ui.qinggan.Button.fitContent(button, ComponentSpacing.BUTTON_HEIGHT);
            button.measure(View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
            assertEquals(ComponentSpacing.BUTTON_HORIZONTAL_PADDING, button.getPaddingLeft());
            assertEquals(ComponentSpacing.BUTTON_HORIZONTAL_PADDING, button.getPaddingRight());
            assertEquals(7, button.getPaddingTop());
            assertEquals(11, button.getPaddingBottom());
            assertTrue(button.getMeasuredWidth() >= Math.ceil(button.getPaint().measureText(caption)) + 2 * ComponentSpacing.BUTTON_HORIZONTAL_PADDING);
        }
    }

    @Test
    public void inheritedFixedWidthCannotClipTranslatedCaptionsAndClicksRemainOwned() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        int style = context.getResources().getIdentifier("btn_size_28_bg", "style", context.getPackageName());
        String[] labels = {
            "卸载 Voboost 并恢复车辆原有应用程序",
            "Uninstall Voboost and restore the original vehicle applications",
            "Удалить Voboost и восстановить штатные приложения автомобиля",
            "Удалить Voboost и восстановить штатные приложения автомобиля. Удалить Voboost и восстановить штатные приложения автомобиля."
        };
        final java.util.concurrent.atomic.AtomicReference<String> clicked = new java.util.concurrent.atomic.AtomicReference<>();
        Registration registration = Events.get().on("owner", "uninstall", new java.util.function.Consumer<String>() {
            public void accept(String value) { clicked.set(value); }
        });
        try {
            for (String label : labels) {
                LinearLayout parent = new LinearLayout(context);
                OemActionStyle.Action action = new OemActionStyle.Action(
                        new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 140),
                        new LinearLayout.LayoutParams(200, 70), style);
                Button button = (Button) ru.voboost.ui.qinggan.Button.compose(context, "ru", "owner",
                        ButtonSpec.of("uninstall", Lang.of("ru", label)), action);
                int left = button.getCompoundPaddingLeft();
                int right = button.getCompoundPaddingRight();
                parent.addView(button);
                parent.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(10000, View.MeasureSpec.AT_MOST));
                parent.layout(0, 0, parent.getMeasuredWidth(), parent.getMeasuredHeight());
                assertEquals(LinearLayout.LayoutParams.WRAP_CONTENT, button.getLayoutParams().width);
                assertTrue(button.getWidth() <= parent.getWidth());
                assertEquals(label, button.getText().toString());
                assertNotNull(button.getLayout());
                assertEquals(label.length(), button.getLayout().getLineEnd(button.getLayout().getLineCount() - 1));
                for (int line = 0; line < button.getLayout().getLineCount(); line++)
                    assertEquals(0, button.getLayout().getEllipsisCount(line));
                assertTrue(button.getHeight() >= button.getLayout().getHeight()
                        + button.getCompoundPaddingTop() + button.getCompoundPaddingBottom());
                assertEquals(left, button.getCompoundPaddingLeft());
                assertEquals(right, button.getCompoundPaddingRight());
                assertTrue(button.performClick());
                assertEquals("click", clicked.get());
            }
        } finally { registration.close(); }
    }
    @Test
    public void editorActionsKeepTheNativeIndividualPositionsAndDispatchTheirOwnClicks() {
        Context context = RuntimeEnvironment.getApplication();
        ru.voboost.ui.Panel panel = ru.voboost.ui.Panel.of().section(
                ru.voboost.ui.SectionSpec.of("actions").title(Lang.of("ru", "Режим Outing"))
                        .button(ButtonSpec.of("save", Lang.of("ru", "Сохранить")))
                        .button(ButtonSpec.of("cancel", Lang.of("ru", "Отмена")).secondary(true)));
        ViewGroup stock = (ViewGroup) LayoutInflater.from(context)
                .inflate(R.layout.activity_individal_edit, null, false);
        ViewGroup editor = (ViewGroup) Screen.compose(context, "ru", "editor-actions", panel);
        for (ViewGroup root : new ViewGroup[] {stock, editor}) {
            root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
        }
        java.util.List<String> clicks = new java.util.ArrayList<>();
        Registration save = Events.get().on("editor-actions", "save", value -> clicks.add("save"));
        Registration cancel = Events.get().on("editor-actions", "cancel", value -> clicks.add("cancel"));
        try {
            int[] ids = {R.id.save_settings, R.id.cancel_settings};
            String[] captions = {"Сохранить", "Отмена"};
            for (int index = 0; index < ids.length; index++) {
                TextView original = stock.findViewById(ids[index]);
                TextView action = editor.findViewById(ids[index]);
                Rect originalBounds = new Rect();
                original.getDrawingRect(originalBounds);
                stock.offsetDescendantRectToMyCoords(original, originalBounds);
                Rect actualBounds = new Rect();
                action.getDrawingRect(actualBounds);
                editor.offsetDescendantRectToMyCoords(action, actualBounds);
                assertEquals(originalBounds, actualBounds);
                assertEquals(captions[index], action.getText().toString());
                assertEquals(captions[index].length(),
                        action.getLayout().getLineEnd(action.getLayout().getLineCount() - 1));
                assertTrue(action.performClick());
            }
            assertEquals(java.util.List.of("save", "cancel"), clicks);
        } finally {
            cancel.close();
            save.close();
        }
    }

}
