package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import android.animation.ValueAnimator;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import com.pateo.material.widgets.QGRadioGroup;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.ui.Lang;
import ru.voboost.ui.RadioSpec;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(shadows = RadioTransitionTest.Diagnostics.class)
public class RadioTransitionTest {
    @Implements(value = AgentDiagnostics.class, isInAndroidSdk = false)
    public static class Diagnostics {
        static final List<Map<String, Object>> frames = new ArrayList<>();
        static final List<Map<String, Object>> traces = new ArrayList<>();
        @Implementation public static void info(String agent, String event, String outcome, Object... fields) {
            if (!"radio.frame".equals(event) && !"radio.trace".equals(event)) return;
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i=0; i<fields.length; i+=2) row.put((String) fields[i], fields[i+1]);
            if ("radio.frame".equals(event)) frames.add(row);
            else { row.put("outcome",outcome); traces.add(row); }
        }
    }
    @Test public void actualRadioCallbackRegistersDrawObserverAndTracksOemPosition() throws Exception {
        Diagnostics.frames.clear();
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        try {
            RadioSpec spec = RadioSpec.of("language").option("en", Lang.of("en", "English"))
                .option("ru", Lang.of("en", "Russian")).selected("en");
            LinearLayout row = (LinearLayout) Radio.compose(activity,"en","settings",spec);
            activity.setContentView(row);
            row.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));
            row.layout(0,0,1920,720);
            QGRadioGroup group = (QGRadioGroup) row.getChildAt(0);
            float initial = (Float) field(group,"startDistance");
            ((RadioButton) group.getChildAt(1)).performClick();
            ValueAnimator animator = (ValueAnimator) field(group,"valueAnimator");
            group.getViewTreeObserver().dispatchOnDraw();
            animator.setCurrentPlayTime(100L);
            group.getViewTreeObserver().dispatchOnDraw();
            animator.end();
            group.getViewTreeObserver().dispatchOnDraw();
            assertEquals(3,Diagnostics.frames.size());
            float middle = ((Number) Diagnostics.frames.get(1).get("position")).floatValue();
            assertNotEquals(initial,middle,.01f);
            assertNotEquals(((Number) Diagnostics.frames.get(2).get("position")).floatValue(),middle,.01f);
            for (Map<String,Object> frame : Diagnostics.frames) {
                assertEquals(System.identityHashCode(group),frame.get("group"));
                assertEquals(400L,frame.get("duration"));
            }
        } finally { activity.finish(); }
    }
    @Test public void staleConfirmationCannotClaimCaptionLatency() throws Exception {
        QGRadioGroup group = new QGRadioGroup(org.robolectric.RuntimeEnvironment.getApplication());
        RadioTransition trace = RadioTransition.begin(group, "language", "ru");
        assertNotNull(trace);
        RadioTransition.requested(trace, "en", "en");
        RadioTransition.applied(trace);
        assertEquals(-1L, field(trace, "requested"));
        assertEquals(-1L, field(trace, "applied"));
        RadioTransition.requested(trace, "ru", "ru");
        RadioTransition.applied(trace);
        assertTrue((Long) field(trace, "requested") >= 0);
        assertTrue((Long) field(trace, "applied") >= 0);
    }

    @Test public void confirmedFinalVisibleDrawClosesBeforeNoneDetaches() throws Exception {
        Diagnostics.frames.clear();
        Diagnostics.traces.clear();
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().visible().windowFocusChanged(true).get();
        try {
            RadioSpec spec = RadioSpec.of("startup").option("interface", Lang.of("en", "Normally"))
                .option("none", Lang.of("en", "Do not start")).selected("interface");
            LinearLayout row = (LinearLayout) Radio.compose(activity,"en","settings",spec);
            activity.setContentView(row);
            row.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));
            row.layout(0,0,1920,720);
            QGRadioGroup group = (QGRadioGroup) row.getChildAt(0);
            ((RadioButton) group.getChildAt(1)).performClick();
            RadioTransition trace = (RadioTransition) field(row.getTag(),"transition");
            RadioTransition.requested(trace, "en", "none");
            ValueAnimator animator = (ValueAnimator) field(group,"valueAnimator");
            group.getViewTreeObserver().dispatchOnDraw();
            animator.setCurrentPlayTime(100L);
            group.getViewTreeObserver().dispatchOnDraw();
            animator.end();
            group.getViewTreeObserver().dispatchOnDraw();
            assertFalse("Without confirmed captions even a final OEM draw is incomplete", (Boolean) field(trace,"closed"));
            RadioTransition.applied(trace);
            group.setVisibility(View.INVISIBLE);
            group.getViewTreeObserver().dispatchOnDraw();
            assertFalse("Invisible target draw cannot finish observation", (Boolean) field(trace,"closed"));
            group.setVisibility(View.VISIBLE);
            group.getViewTreeObserver().dispatchOnDraw();
            assertTrue("Confirmed final visible OEM draw must flush before None can retire the surface", (Boolean) field(trace,"closed"));
            assertEquals(1,Diagnostics.traces.size());
            assertEquals("drawn-end",Diagnostics.traces.get(0).get("outcome"));
            assertEquals(true,Diagnostics.traces.get(0).get("attached"));
            assertEquals(true,Diagnostics.frames.get(Diagnostics.frames.size()-1).get("visible"));
            activity.setContentView(new View(activity));
            assertEquals("Detach must not overwrite completed trace",1,Diagnostics.traces.size());
            assertTrue((Boolean) field(trace,"closed"));
        } finally { activity.finish(); }
    }

    private static Object field(Object instance,String key) throws Exception {
        Field f=instance.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(instance);
    }
}
