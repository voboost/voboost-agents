package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import android.content.Context;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import com.pateo.material.widgets.QGRadioGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import ru.voboost.ui.Lang;
import ru.voboost.ui.RadioSpec;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class RadioContentWidthTest {
    @Test
    public void eachCaptionUsesItsOwnMinimumAndPixelsAtDifferentDensity() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        float density = metrics.density, scaled = metrics.scaledDensity;
        try {
            for (float scale : new float[] {1f, 2f}) {
                metrics.density = scale; metrics.scaledDensity = scale * 1.3f;
                RadioSpec spec = RadioSpec.of("language").title(Lang.of("en", "Language"))
                    .description(Lang.of("en", "Description"))
                    .option("short", Lang.of("en", "EN"))
                    .option("long", Lang.of("en", "Chinese (Simplified)"))
                    .option("third", Lang.of("en", "Russian"))
                    .selected("short");
                LinearLayout row = (LinearLayout) Radio.compose(context, "en", "settings", spec);
                QGRadioGroup group = (QGRadioGroup) row.getChildAt(1);
                int shortWidth = group.getChildAt(0).getLayoutParams().width;
                int longWidth = group.getChildAt(1).getLayoutParams().width;
                assertEquals(ComponentSpacing.RADIO_ITEM_MIN_WIDTH, shortWidth);
                assertTrue(longWidth > shortWidth);
                assertTrue(group.getChildAt(2).getLayoutParams().width < longWidth);
                for (int index=0; index<3; index++) {
                    RadioButton option = (RadioButton) group.getChildAt(index);
                    assertEquals((float) ComponentSpacing.RADIO_TEXT, option.getTextSize(), 0.01f);
                    int needed = (int) Math.ceil(option.getPaint().measureText(option.getText().toString()));
                    assertTrue(option.getLayoutParams().width >= needed + 2*ComponentSpacing.RADIO_ITEM_PADDING);
                }
                assertEquals((float) ComponentSpacing.RADIO_DESCRIPTION_TEXT,
                    ((android.widget.TextView) row.getChildAt(2)).getTextSize(), 0.01f);
                row.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
                group.check(2);
                java.lang.reflect.Field field = QGRadioGroup.class.getDeclaredField("sliderWidth");
                field.setAccessible(true);
                assertEquals(longWidth, field.getInt(group));
                group.check(1);
                assertEquals(shortWidth, field.getInt(group));
            }
        } finally { metrics.density=density; metrics.scaledDensity=scaled; }
    }
}
