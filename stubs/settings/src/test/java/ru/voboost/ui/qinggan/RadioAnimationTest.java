package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;

import android.animation.ValueAnimator;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import com.pateo.material.widgets.QGRadioGroup;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import ru.voboost.ui.Events;
import ru.voboost.ui.Lang;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.Registration;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class RadioAnimationTest {
    @Test public void actualOemCallbackKeepsPriorPositionAndAnimatesToEachCaptionWidth() throws Exception {
        RadioSpec spec = RadioSpec.of("language")
                .title(Lang.of("en", "Language"))
                .option("en", Lang.of("en", "EN"))
                .option("zh", Lang.of("en", "Chinese (Simplified)"))
                .option("ru", Lang.of("en", "Russian"))
                .selected("en");
        List<String> requests = new ArrayList<>();
        Registration registration = Events.get().on("settings", "language", requests::add);
        try {
            LinearLayout row = (LinearLayout) Radio.compose(RuntimeEnvironment.getApplication(), "en", "settings", spec);
            row.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
            QGRadioGroup group = (QGRadioGroup) row.getChildAt(1);
            assertTrue(requests.isEmpty());
            float prior = (Float) field(group, "startDistance");
            RadioButton target = (RadioButton) group.getChildAt(1);
            target.performClick();
            assertEquals(java.util.Arrays.asList("zh"), requests);
            assertEquals("OEM animation starts at the prior option", prior,
                    (Float) field(group, "startDistance"), 0.01f);
            assertEquals(target.getWidth(), group.sliderWidth());
            ValueAnimator animator = (ValueAnimator) field(group, "valueAnimator");
            assertNotNull(animator);
            assertEquals(400L, animator.getDuration());
            animator.setCurrentPlayTime(100L);
            float intermediate = (Float) field(group, "startDistance");
            assertNotEquals(prior, intermediate, 0.01f);
            assertNotEquals(target.getX(), intermediate, 0.01f);
            animator.end();
            assertEquals(target.getX(), (Float) field(group, "startDistance"), 0.01f);
        } finally { registration.close(); }
    }

    @Test public void deferredCaptionsAreFencedByRetirementAndDetachment() throws Exception {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        try {
            for (boolean detach : new boolean[] {false, true}) {
                RadioSpec original = bilingual("en");
                ru.voboost.ui.Panel originalPanel = panel(original);
                Registration previous = ru.voboost.ui.AgentUi.forOwner("settings")
                        .show("settings", "voboost").panel(originalPanel).publish();
                Registration current = null;
                try {
                    LinearLayout root = (LinearLayout) Composer.compose(activity, "en", "settings", originalPanel);
                    activity.setContentView(root);
                    root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
                    root.layout(0, 0, 1920, 720);
                    LinearLayout module = (LinearLayout) root.getChildAt(0);
                    LinearLayout row = (LinearLayout) ((LinearLayout) module.getChildAt(1)).getChildAt(0);
                    QGRadioGroup group = (QGRadioGroup) row.getChildAt(1);
                    RadioButton target = (RadioButton) group.getChildAt(1);
                    target.performClick();
                    ValueAnimator animator = (ValueAnimator) field(group, "valueAnimator");
                    assertTrue(animator.isRunning());
                    ru.voboost.ui.Panel confirmed = panel(bilingual("zh"));
                    current = ru.voboost.ui.AgentUi.forOwner("settings")
                            .show("settings", "voboost").panel(confirmed).publish();
                    assertTrue(Composer.refresh(root, "zh", "settings", confirmed));
                    assertEquals("Chinese (Simplified)", target.getText().toString());
                    if (detach) activity.setContentView(new android.widget.FrameLayout(activity));
                    else current.close();
                    animator.end();
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                    assertEquals("a retired or detached row must not receive deferred captions",
                            "Chinese (Simplified)", target.getText().toString());
                } finally { previous.close(); if (current != null) current.close(); }
            }
        } finally { activity.finish(); }
    }

    @Test public void allLocaleCaptionsChangeTogetherAfterOemAnimationWithoutClipping() throws Exception {
        String[] languages = {"en", "ru", "zh"};
        for (String from : languages) for (String to : languages) {
            if (from.equals(to)) continue;
            android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
            Registration previous = null;
            Registration current = null;
            try {
                RadioSpec original = trilingual(from);
                ru.voboost.ui.Panel before = completePanel(original);
                previous = ru.voboost.ui.AgentUi.forOwner("settings").show("settings", "voboost").panel(before).publish();
                LinearLayout root = (LinearLayout) Composer.compose(activity, from, "settings", before);
                activity.setContentView(root);
                root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, 1920, 720);
                LinearLayout module = (LinearLayout) root.getChildAt(0);
                LinearLayout row = (LinearLayout) ((LinearLayout) module.getChildAt(1)).getChildAt(0);
                QGRadioGroup group = (QGRadioGroup) row.getChildAt(1);
                group.getChildAt(original.options().indexOf(to)).performClick();
                ValueAnimator animator = (ValueAnimator) field(group, "valueAnimator");
                animator.setCurrentPlayTime(100L);
                float distance = (Float) field(group, "startDistance");
                int[] oldWidths = new int[group.getChildCount()];
                for (int i = 0; i < oldWidths.length; i++) oldWidths[i] = group.getChildAt(i).getLayoutParams().width;
                List<String> oldText = texts(root);
                RadioSpec confirmedRadio = trilingual(to);
                ru.voboost.ui.Panel confirmed = completePanel(confirmedRadio);
                current = ru.voboost.ui.AgentUi.forOwner("settings").show("settings", "voboost").panel(confirmed).publish();
                assertTrue(Composer.refresh(root, to, "settings", confirmed));
                assertEquals("all visible captions stay in one language during the native transition", oldText, texts(root));
                assertEquals(original.title().resolve(from), ((android.widget.TextView) row.getChildAt(0)).getText().toString());
                for (int i = 0; i < group.getChildCount(); i++) {
                    assertEquals(from + " -> " + to, original.label(original.options().get(i)).resolve(from), ((RadioButton) group.getChildAt(i)).getText().toString());
                    assertEquals("geometry waits for the native animator", oldWidths[i], group.getChildAt(i).getLayoutParams().width);
                }
                assertSame(animator, field(group, "valueAnimator"));
                assertTrue(animator.isRunning());
                assertEquals(distance, (Float) field(group, "startDistance"), 0.01f);
                animator.end();
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, 1920, 720);
                assertEquals(texts(Composer.compose(activity, to, "settings", confirmed)), texts(root));
                assertEquals(confirmedRadio.title().resolve(to), ((android.widget.TextView) row.getChildAt(0)).getText().toString());
                for (int i = 0; i < group.getChildCount(); i++) {
                    assertEquals(confirmedRadio.label(confirmedRadio.options().get(i)).resolve(to), ((RadioButton) group.getChildAt(i)).getText().toString());
                    assertEquals(expectedWidth(group.getChildAt(i)), group.getChildAt(i).getLayoutParams().width);
                    android.widget.TextView text = (android.widget.TextView) group.getChildAt(i);
                    assertTrue(text.getPaint().measureText(text.getText().toString()) <= text.getWidth() - text.getCompoundPaddingLeft() - text.getCompoundPaddingRight());
                }
            } finally {
                if (previous != null) previous.close();
                if (current != null) current.close();
                activity.finish();
            }
        }
    }

    private static ru.voboost.ui.Panel completePanel(RadioSpec radio) {
        return panel(radio).section(ru.voboost.ui.SectionSpec.of("vehicle")
                .title(Lang.of("en", "Car", "ru", "Автомобиль", "zh", "车辆"))
                .checkbox(ru.voboost.ui.CheckboxSpec.of("vehicle-state", Lang.of("en", "Keep preference", "ru", "Сохранять выбор", "zh", "保存选择"))
                        .description(Lang.of("en", "Restore your choice", "ru", "Восстанавливает ваш выбор", "zh", "恢复您的选择")))
                .button(ru.voboost.ui.ButtonSpec.of("remove", Lang.of("en", "Uninstall", "ru", "Удалить", "zh", "卸载"))
                        .description(Lang.of("en", "Remove Voboost", "ru", "Удаление Voboost", "zh", "删除 Voboost"))));
    }

    private static List<String> texts(View view) {
        List<String> result = new ArrayList<>();
        if (view instanceof android.widget.TextView) result.add(((android.widget.TextView) view).getText().toString());
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) result.addAll(texts(group.getChildAt(index)));
        }
        return result;
    }

    private static RadioSpec trilingual(String selected) {
        return RadioSpec.of("language").title(Lang.of("en", "Language", "ru", "Язык", "zh", "语言"))
                .option("en", Lang.of("en", "English", "ru", "Английский", "zh", "英语"))
                .option("ru", Lang.of("en", "Russian", "ru", "Русский", "zh", "俄语"))
                .option("zh", Lang.of("en", "Chinese", "ru", "Китайский (упрощённый)", "zh", "中文"))
                .selected(selected);
    }

    @Test public void changedOwnerOrOptionTopologyRequiresNewComposition() {
        ru.voboost.ui.Panel before = panel(bilingual("en"));
        View root = Composer.compose(RuntimeEnvironment.getApplication(), "en", "settings", before);
        assertFalse(Composer.refresh(root, "zh", "other", panel(bilingual("zh"))));
        RadioSpec expanded = bilingual("zh").option("ru", Lang.of("en", "Russian"));
        assertFalse(Composer.refresh(root, "zh", "settings", panel(expanded)));
    }

    private static RadioSpec bilingual(String selected) {
        return RadioSpec.of("language").title(Lang.of("en", "Language", "zh", "语言"))
                .option("en", Lang.of("en", "English", "zh", "英语"))
                .option("zh", Lang.of("en", "Chinese (Simplified)", "zh", "简体中文"))
                .selected(selected);
    }
    private static ru.voboost.ui.Panel panel(RadioSpec radio) {
        return ru.voboost.ui.Panel.of().section(ru.voboost.ui.SectionSpec.of("language")
                .title(Lang.of("en", "Version", "zh", "版本")).radio(radio));
    }

    private static int expectedWidth(View option) throws Exception {
        java.lang.reflect.Method method = Radio.class.getDeclaredMethod("itemWidthPx", com.pateo.material.widgets.BoldRadioButton.class);
        method.setAccessible(true);
        return (Integer) method.invoke(null, option);
    }

    private static Object field(QGRadioGroup group, String name) throws Exception {
        Field field = QGRadioGroup.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(group);
    }
}
