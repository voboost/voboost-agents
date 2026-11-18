package ru.voboost.agents.font.cyrillic;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/** Real API28 Application lifecycle and focused TextView; no target rendering claim. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public final class FontCyrillicPaintObserverTest {
    private Application app;
    private FontCyrillicPaintObserver observer;
    private ActivityController<? extends Activity> controller;
    private final List<Record> records = new ArrayList<>();

    @Before
    public void before() {
        app = RuntimeEnvironment.getApplication();
        FontCyrillicTypefaceRegistry.clear();
    }

    @After
    public void after() {
        if (observer != null) observer.stop();
        if (controller != null) controller.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idle();
        FontCyrillicTypefaceRegistry.clear();
    }

    private void start(FontCyrillicPaintObserver.ContextSource source) {
        observer = new FontCyrillicPaintObserver(new Handler(Looper.getMainLooper()), source,
                app.getPackageName(), new FontCyrillicPaintObserver.Sink() {
                    @Override
                    public void emit(String event, String outcome, Object... fields) {
                        assertTrue("native ABI field budget", fields.length <= 24);
                        records.add(new Record(event, outcome, fields));
                    }
                });
        observer.start();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void start() {
        start(new FontCyrillicPaintObserver.ContextSource() {
            @Override
            public Context get() {
                return app;
            }
        });
    }

    private EditText editor() {
        return editor(Activity.class);
    }

    private EditText editor(Class<? extends Activity> activityType) {
        controller = Robolectric.buildActivity(activityType).create().start();
        Activity activity = controller.get();
        LinearLayout root = new LinearLayout(activity);
        EditText edit = new EditText(activity);
        edit.setId(android.R.id.edit);
        root.addView(edit, new LinearLayout.LayoutParams(500, 100));
        activity.setContentView(root);
        controller.resume().visible();
        edit.requestFocus();
        shadowOf(Looper.getMainLooper()).idle();
        layout(edit);
        return edit;
    }

    private void layout(EditText edit) {
        android.view.View root = edit.getRootView();
        root.measure(android.view.View.MeasureSpec.makeMeasureSpec(800, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(480, android.view.View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 480);
    }

    private void settle(EditText edit) {
        layout(edit);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
        edit.getViewTreeObserver().dispatchOnPreDraw();
    }

    private List<Record> events(String event) {
        List<Record> found = new ArrayList<>();
        for (Record record : records) if (event.equals(record.event)) found.add(record);
        return found;
    }

    @Test
    public void lifecycleFocusAndCoalescedTextCaptureUseActualPaintAndFinalLength() {
        start();
        EditText edit = editor();
        Typeface face = Typeface.create("serif", Typeface.BOLD);
        FontCyrillicTypefaceRegistry.remember(face, "test-qualified", "source", "output");
        edit.setTypeface(face);
        edit.setTextSize(27);
        edit.setTextScaleX(1.25f);
        edit.setLetterSpacing(0.125f);
        edit.setText("Пр");
        edit.setText("Привет");
        settle(edit);
        assertEquals(1, events("font.visual.view").size());
        Record view = events("font.visual.view").get(0);
        assertEquals(6, view.fields.get("text_length"));
        assertEquals("android:id/edit", view.fields.get("view_id"));
        Record paint = events("font.visual.paint").get(0);
        assertEquals("corrected", paint.fields.get("provenance"));
        assertEquals(edit.getPaint().getTextSize(), (Float) paint.fields.get("text_size"), 0f);
        assertEquals(1.25f, (Float) paint.fields.get("scale_x"), 0f);
        assertEquals(0.125f, (Float) paint.fields.get("letter_spacing"), 0f);
        assertEquals(3, events("font.visual.sample").size());
        assertEquals(edit.getPaint().measureText("Привет Мир"),
                (Float) events("font.visual.sample").get(0).fields.get("width"), 0f);
        for (Record record : records) {
            assertFalse(record.fields.toString().contains("Привет"));
            for (String key : record.fields.keySet()) assertFalse(key.contains("text_sha"));
        }
        // Same focus and same Paint still capture a later final input.
        edit.setText("Привет Мир");
        settle(edit);
        assertEquals(2, events("font.visual.view").size());
        assertEquals(10, events("font.visual.view").get(1).fields.get("text_length"));
        assertNotEquals(view.fields.get("capture_id"), events("font.visual.view").get(1).fields.get("capture_id"));
    }

    @Test
    public void unknownTypefaceAndPauseDestroyCleanupStayHonest() {
        start();
        EditText edit = editor();
        settle(edit);
        assertEquals("unknown", events("font.visual.paint").get(0).fields.get("provenance"));
        int captured = events("font.visual.view").size();
        controller.pause();
        edit.setText("Private address");
        settle(edit);
        assertEquals(captured, events("font.visual.view").size());
        controller.stop().destroy();
        controller = null;
        edit.setText("More private text");
        settle(edit);
        assertEquals(captured, events("font.visual.view").size());
    }

    @Test
    public void stopCancelsPendingRegistrationCaptureAndOldEpoch() {
        final int[] calls = {0};
        start(new FontCyrillicPaintObserver.ContextSource() {
            @Override
            public Context get() {
                calls[0]++;
                return null;
            }
        });
        assertEquals(1, calls[0]);
        observer.stop();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertEquals(1, calls[0]);
        records.clear();
        start();
        EditText edit = editor();
        edit.setText("pending");
        observer.stop();
        settle(edit);
        assertTrue(events("font.visual.view").isEmpty());
    }

    @Test
    public void lateRegistrationDoesNotInventExistingActivityAndRetriesAreBounded() {
        EditText edit = editor();
        start();
        settle(edit);
        assertTrue(events("font.visual.view").isEmpty());
        controller.pause().resume();
        edit.requestFocus();
        settle(edit);
        assertEquals(1, events("font.visual.view").size());
        observer.stop();
        records.clear();
        final int[] attempts = {0};
        start(new FontCyrillicPaintObserver.ContextSource() {
            @Override
            public Context get() {
                attempts[0]++;
                return null;
            }
        });
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertEquals(50, attempts[0]);
        assertEquals("unsupported-application", records.get(records.size() - 1).outcome);
    }

    @Test
    public void focusSwitchDetachesOldTextWatcherAndReplacementEpochCannotEmitStaleCapture() {
        start();
        EditText first = editor();
        settle(first);
        Record original = events("font.visual.view").get(0);
        LinearLayout parent = (LinearLayout) first.getParent();
        EditText second = new EditText(controller.get());
        second.setId(android.R.id.input);
        parent.addView(second, new LinearLayout.LayoutParams(500, 100));
        second.requestFocus();
        second.setText("Новое");
        settle(second);
        assertEquals(2, events("font.visual.view").size());
        assertEquals("android:id/input", events("font.visual.view").get(1).fields.get("view_id"));
        first.setText("Ignored old field");
        settle(second);
        assertEquals(2, events("font.visual.view").size());
        second.setText("Cancelled old capture");
        observer.stop();
        start();
        controller.pause().resume();
        second.requestFocus();
        second.setText("Новый");
        settle(second);
        assertEquals(3, events("font.visual.view").size());
        assertNotEquals(original.fields.get("epoch"), events("font.visual.view").get(2).fields.get("epoch"));
        assertEquals(5, events("font.visual.view").get(2).fields.get("text_length"));
    }

    @Test
    public void stopRemovesOneShotPreDrawAndNeverCapturesItsLaterDispatch() {
        start();
        controller = Robolectric.buildActivity(Activity.class).create().start();
        PendingEditText edit = new PendingEditText(controller.get());
        edit.setId(android.R.id.edit);
        controller.get().setContentView(edit);
        controller.resume().visible();
        edit.requestFocus();
        layout(edit);
        edit.awaitingLayout = true;
        edit.setText("Pending frame");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
        assertTrue(events("font.visual.view").isEmpty());
        observer.stop();
        edit.awaitingLayout = false;
        layout(edit);
        edit.getViewTreeObserver().dispatchOnPreDraw();
        assertTrue(events("font.visual.view").isEmpty());
    }

    @Test
    public void actualDerivedEditorKeepsJavaClassAndAccessibilityClassDistinct() {
        start();
        controller = Robolectric.buildActivity(Activity.class).create().start();
        PendingEditText edit = new PendingEditText(controller.get());
        edit.setId(android.R.id.edit);
        controller.get().setContentView(edit);
        controller.resume().visible();
        edit.requestFocus();
        edit.setText("Привет");
        settle(edit);
        assertEquals(1, events("font.visual.view").size());
        Record view = events("font.visual.view").get(0);
        Record layout = events("font.visual.layout").get(0);
        assertEquals(PendingEditText.class.getName(), view.fields.get("view_class"));
        assertEquals("android.widget.EditText", edit.getAccessibilityClassName().toString());
        assertEquals(edit.getAccessibilityClassName().toString(), layout.fields.get("accessibility_class"));
        assertNotEquals(view.fields.get("view_class"), layout.fields.get("accessibility_class"));
        assertEquals(view.fields.get("capture_id"), layout.fields.get("capture_id"));
        observer.stop();
        edit.setText("Cancelled");
        settle(edit);
        assertEquals(1, events("font.visual.view").size());
    }

    @Test
    @Config(packageName = "com.pateonavi.naviapp", application = TrackingApplication.class, shadows = NativeLogBoundary.class)
    public void productionContextSinkAndOffMainStopDeliverAndRevokeRealFocusedPaint() throws Exception {
        assertEquals("com.pateonavi.naviapp", app.getPackageName());
        ru.voboost.agents.AgentContext context = ru.voboost.agents.AgentFixtureContexts.create(
                "font-cyrillic", new org.json.JSONObject(),
                ru.voboost.agents.AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                app, getClass().getClassLoader(), app.getPackageName());
        observer = FontCyrillicPaintObserver.start(context);
        assertNotNull(observer);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, ((TrackingApplication) app).registered);
        EditText edit = editor(TrackingActivity.class);
        edit.setTextSize(31);
        edit.setText("Привет");
        settle(edit);
        List<org.json.JSONObject> emitted = NativeLogBoundary.visualRecords();
        org.json.JSONObject actualPaint = null;
        org.json.JSONObject actualView = null;
        for (org.json.JSONObject item : emitted) {
            if ("font.visual.paint".equals(item.getString("event"))) actualPaint = item;
            if ("font.visual.view".equals(item.getString("event"))) actualView = item;
        }
        assertNotNull(actualPaint);
        assertNotNull(actualView);
        assertEquals("unknown", actualPaint.getJSONObject("fields").getString("provenance"));
        assertEquals(edit.getPaint().getTextSize(),
                actualPaint.getJSONObject("fields").getDouble("text_size"), 0d);
        assertEquals(edit.length(), actualView.getJSONObject("fields").getInt("text_length"));
        assertEquals(actualView.getJSONObject("fields").getString("capture_id"),
                actualPaint.getJSONObject("fields").getString("capture_id"));
        int count = emitted.size();
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                observer.stop();
            }
        });
        worker.start();
        worker.join(5000);
        assertFalse(worker.isAlive());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, ((TrackingApplication) app).unregistered);
        edit.setText("Cancelled private content");
        controller.pause().resume();
        edit.requestFocus();
        settle(edit);
        assertEquals(count, NativeLogBoundary.visualRecords().size());
        for (org.json.JSONObject item : emitted) {
            assertFalse(item.toString().contains("Привет"));
            assertFalse(item.toString().contains("Cancelled private content"));
        }
    }

    public static final class TrackingActivity extends Activity {
        @Override
        public String getPackageName() {
            return "com.pateonavi.naviapp";
        }
    }

    public static final class TrackingApplication extends Application {
        int registered;
        int unregistered;

        @Override
        public String getPackageName() {
            // AGP binary resources retain the stub manifest package despite Config.packageName.
            return "com.pateonavi.naviapp";
        }

        @Override
        public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) {
            super.registerActivityLifecycleCallbacks(callback);
            registered++;
        }

        @Override
        public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) {
            super.unregisterActivityLifecycleCallbacks(callback);
            unregistered++;
        }
    }

    /** Captures the existing native-call boundary; no JNI transport claim. */
    @org.robolectric.annotation.Implements(value = ru.voboost.agents.AgentLog.class, isInAndroidSdk = false)
    public static final class NativeLogBoundary {
        private static final List<String> messages = new ArrayList<>();

        @org.robolectric.annotation.Implementation
        protected static synchronized void log(long timestamp, int level, String source, String message) {
            if (message.startsWith("VOBDBG1 ")) {
                assertEquals(ru.voboost.agents.AgentLog.INFO, level);
                messages.add(message.substring("VOBDBG1 ".length()));
            }
        }

        static synchronized List<org.json.JSONObject> visualRecords() throws Exception {
            List<org.json.JSONObject> result = new ArrayList<>();
            for (String message : messages) {
                org.json.JSONObject item = new org.json.JSONObject(message);
                if (item.getString("event").startsWith("font.visual.")) {
                    assertTrue(item.getJSONObject("fields").length() <= 12);
                    result.add(item);
                }
            }
            return result;
        }

        @org.robolectric.annotation.Resetter
        public static synchronized void reset() {
            messages.clear();
        }
    }

    public static final class PendingEditText extends EditText {
        boolean awaitingLayout;

        public PendingEditText(Context context) {
            super(context);
        }

        @Override
        public boolean isLayoutRequested() {
            return awaitingLayout || super.isLayoutRequested();
        }
    }

    private static final class Record {
        final String event;
        final String outcome;
        final Map<String, Object> fields = new HashMap<>();

        Record(String event, String outcome, Object[] pairs) {
            this.event = event;
            this.outcome = outcome;
            for (int i = 0; i < pairs.length; i += 2) fields.put((String) pairs[i], pairs[i + 1]);
        }
    }
}
