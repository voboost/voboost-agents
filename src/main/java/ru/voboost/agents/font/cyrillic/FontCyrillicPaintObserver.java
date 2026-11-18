package ru.voboost.agents.font.cyrillic;

import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicLong;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentDiagnostics;

/** Passive, scoped focused-view diagnostics. No Activity enumeration or rendering mutation. */
final class FontCyrillicPaintObserver implements Application.ActivityLifecycleCallbacks {
    interface ContextSource {
        Context get();
    }

    interface Sink {
        void emit(String event, String outcome, Object... fields);
    }

    private static final AtomicLong EPOCHS = new AtomicLong();
    private static final String[] SAMPLE_IDS = {"cyrillic", "yo", "latin"};
    private static final String[] SAMPLES = {"Привет Мир", "Ёё", "Hello World"};
    private final long epoch = EPOCHS.incrementAndGet();
    private final Handler main;
    private final ContextSource source;
    private final Sink sink;
    private final String packageName;
    private volatile boolean active = true;
    private Application application;
    private WeakReference<Activity> activity = new WeakReference<>(null);
    private WeakReference<View> decor = new WeakReference<>(null);
    private WeakReference<TextView> editor = new WeakReference<>(null);
    private ViewTreeObserver focusObserver;
    private ViewTreeObserver drawObserver;
    private int attempts;
    private int captures;
    private boolean pendingDraw;

    private final Runnable registration =
            new Runnable() {
                @Override
                public void run() {
                    if (!active) return;
                    try {
                        Context context = source.get();
                        if (context instanceof Application) {
                            if (!packageName.equals(context.getPackageName())) {
                                status("unsupported-package");
                                return;
                            }
                            application = (Application) context;
                            application.registerActivityLifecycleCallbacks(
                                    FontCyrillicPaintObserver.this);
                            status("awaiting-resume");
                            return;
                        }
                        if (++attempts < 50) {
                            if (attempts == 1) status("pending-application");
                            main.postDelayed(this, 100);
                        } else status("unsupported-application");
                    } catch (Throwable failure) {
                        failed(failure);
                    }
                }
            };
    private final ViewTreeObserver.OnGlobalFocusChangeListener focusListener =
            new ViewTreeObserver.OnGlobalFocusChangeListener() {
                @Override
                public void onGlobalFocusChanged(View oldFocus, View newFocus) {
                    if (active) {
                        try {
                            select(newFocus);
                        } catch (Throwable failure) {
                            failed(failure);
                        }
                    }
                }
            };
    private final TextWatcher textWatcher =
            new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence text, int start, int before, int count) {
                    schedule();
                }

                @Override
                public void afterTextChanged(Editable text) {}
            };
    private final View.OnAttachStateChangeListener attachListener =
            new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {}

                @Override
                public void onViewDetachedFromWindow(View view) {
                    clearEditor();
                }
            };
    private final Runnable arm =
            new Runnable() {
                @Override
                public void run() {
                    if (!active || captures >= 64) return;
                    TextView view = editor.get();
                    if (!valid(view)) return;
                    cancelDraw();
                    if (!view.isLayoutRequested()
                            && view.getLayout() != null
                            && view.getWidth() > 0
                            && view.getHeight() > 0) {
                        try {
                            capture(view);
                        } catch (Throwable failure) {
                            failed(failure);
                        }
                        return;
                    }
                    drawObserver = view.getViewTreeObserver();
                    if (!drawObserver.isAlive()) return;
                    pendingDraw = true;
                    drawObserver.addOnPreDrawListener(drawListener);
                    main.postDelayed(timeout, 1000);
                }
            };
    private final Runnable timeout =
            new Runnable() {
                @Override
                public void run() {
                    cancelDraw();
                }
            };
    private final ViewTreeObserver.OnPreDrawListener drawListener =
            new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    cancelDraw();
                    TextView view = editor.get();
                    if (active
                            && valid(view)
                            && view.getLayout() != null
                            && view.getWidth() > 0
                            && view.getHeight() > 0) {
                        try {
                            capture(view);
                        } catch (Throwable failure) {
                            failed(failure);
                        }
                    }
                    return true;
                }
            };

    static FontCyrillicPaintObserver start(final AgentContext context) {
        try {
            FontCyrillicPaintObserver observer =
                    new FontCyrillicPaintObserver(
                            new Handler(Looper.getMainLooper()),
                            new ContextSource() {
                                @Override
                                public Context get() {
                                    return context.androidContext();
                                }
                            },
                            "com.pateonavi.naviapp",
                            new Sink() {
                                @Override
                                public void emit(String event, String outcome, Object... fields) {
                                    AgentDiagnostics.info(
                                            FontCyrillicAgent.AGENT_ID, event, outcome, fields);
                                }
                            });
            observer.main.post(observer.registration);
            return observer;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.info(
                    FontCyrillicAgent.AGENT_ID, "font.visual.lifecycle", "unsupported-main");
            return null;
        }
    }

    FontCyrillicPaintObserver(Handler main, ContextSource source, String packageName, Sink sink) {
        this.main = main;
        this.source = source;
        this.packageName = packageName;
        this.sink = sink;
    }

    void start() {
        main.post(registration);
    }

    void stop() {
        active = false;
        main.removeCallbacksAndMessages(null);
        if (Looper.myLooper() == main.getLooper()) cleanup();
        else
            main.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            cleanup();
                        }
                    });
    }

    private void cleanup() {
        clearActivity();
        if (application != null) application.unregisterActivityLifecycleCallbacks(this);
        application = null;
    }

    private void emit(String event, String outcome, Object... fields) {
        if (active) sink.emit(event, outcome, fields);
    }

    private void status(String outcome) {
        emit("font.visual.lifecycle", outcome, "epoch", epoch);
    }

    private void failed(Throwable failure) {
        AgentContractFailures.rethrowIfFatal(failure);
        emit(
                "font.visual.lifecycle",
                "unsupported",
                "epoch",
                epoch,
                "error_type",
                failure.getClass().getName());
        stop();
    }

    @Override
    public void onActivityResumed(Activity resumed) {
        if (!active || application == null || !packageName.equals(resumed.getPackageName())) return;
        try {
            clearActivity();
            View root = resumed.getWindow().getDecorView();
            activity = new WeakReference<>(resumed);
            decor = new WeakReference<>(root);
            focusObserver = root.getViewTreeObserver();
            if (focusObserver.isAlive())
                focusObserver.addOnGlobalFocusChangeListener(focusListener);
            select(root.findFocus());
        } catch (Throwable failure) {
            failed(failure);
        }
    }

    private void select(View focused) {
        clearEditor();
        View root = decor.get();
        if (!(focused instanceof TextView)
                || root == null
                || focused.getRootView() != root.getRootView()
                || !focused.hasFocus()) return;
        TextView view = (TextView) focused;
        editor = new WeakReference<>(view);
        view.addTextChangedListener(textWatcher);
        view.addOnAttachStateChangeListener(attachListener);
        schedule();
    }

    private boolean valid(TextView view) {
        View root = decor.get();
        return view != null
                && root != null
                && activity.get() != null
                && view.isAttachedToWindow()
                && view.isShown()
                && view.hasFocus()
                && root.findFocus() == view
                && view.getRootView() == root.getRootView();
    }

    private void schedule() {
        if (!active || captures >= 64) return;
        main.removeCallbacks(arm);
        cancelDraw();
        main.postDelayed(arm, 200);
    }

    private void cancelDraw() {
        if (pendingDraw && drawObserver != null && drawObserver.isAlive()) {
            drawObserver.removeOnPreDrawListener(drawListener);
        }
        pendingDraw = false;
        drawObserver = null;
        main.removeCallbacks(timeout);
    }

    private void clearEditor() {
        main.removeCallbacks(arm);
        cancelDraw();
        TextView view = editor.get();
        if (view != null) {
            view.removeTextChangedListener(textWatcher);
            view.removeOnAttachStateChangeListener(attachListener);
        }
        editor.clear();
    }

    private void clearActivity() {
        clearEditor();
        if (focusObserver != null && focusObserver.isAlive()) {
            focusObserver.removeOnGlobalFocusChangeListener(focusListener);
        }
        focusObserver = null;
        activity.clear();
        decor.clear();
    }

    private void capture(TextView view) {
        String id = epoch + ":" + (++captures);
        CharSequence text = view.getText();
        boolean cyrillic = false;
        for (int i = 0; i < Math.min(text.length(), 4096); i++) {
            char ch = text.charAt(i);
            if (ch >= '\u0400' && ch <= '\u052f') cyrillic = true;
        }
        String resource = "unknown";
        if (view.getId() != View.NO_ID) {
            try {
                resource = view.getResources().getResourceName(view.getId());
            } catch (android.content.res.Resources.NotFoundException unavailable) {
                // A dynamic ID has no symbolic resource name.
            }
        }
        emit(
                "font.visual.view",
                "captured",
                "capture_id",
                id,
                "epoch",
                epoch,
                "activity_class",
                activity.get().getClass().getName(),
                "view_class",
                view.getClass().getName(),
                "view_id",
                resource,
                "text_length",
                text.length(),
                "script",
                cyrillic ? "cyrillic" : text.length() > 4096 ? "unknown-truncated" : "non-cyrillic",
                "attached",
                view.isAttachedToWindow(),
                "focused",
                view.hasFocus(),
                "layout_width",
                view.getWidth(),
                "layout_height",
                view.getHeight(),
                "spanned",
                text instanceof Spanned);
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        int ellipsis = 0;
        int lines = view.getLayout().getLineCount();
        for (int line = 0; line < Math.min(lines, 256); line++) {
            ellipsis += view.getLayout().getEllipsisCount(line);
        }
        emit(
                "font.visual.layout",
                "captured",
                "capture_id",
                id,
                "epoch",
                epoch,
                "screen_x",
                location[0],
                "screen_y",
                location[1],
                "width",
                view.getWidth(),
                "height",
                view.getHeight(),
                "line_count",
                lines,
                "ellipsis_count",
                ellipsis,
                "ellipsis_scan_complete",
                lines <= 256,
                "accessibility_class",
                view.getAccessibilityClassName().toString());
        Paint paint = view.getPaint();
        FontCyrillicTypefaceRegistry.Entry entry =
                FontCyrillicTypefaceRegistry.find(paint.getTypeface());
        emit(
                "font.visual.paint",
                "captured",
                "capture_id",
                id,
                "epoch",
                epoch,
                "provenance",
                entry == null ? "unknown" : "corrected",
                "loader",
                entry == null ? "unknown" : entry.loader,
                "source_sha256",
                entry == null ? "unknown" : entry.sourceSha,
                "output_sha256",
                entry == null ? "unknown" : entry.outputSha,
                "text_size",
                paint.getTextSize(),
                "scale_x",
                paint.getTextScaleX(),
                "letter_spacing",
                paint.getLetterSpacing(),
                "skew_x",
                paint.getTextSkewX(),
                "fake_bold",
                paint.isFakeBoldText());
        for (int i = 0; i < SAMPLES.length; i++) {
            Rect bounds = new Rect();
            paint.getTextBounds(SAMPLES[i], 0, SAMPLES[i].length(), bounds);
            emit(
                    "font.visual.sample",
                    "captured",
                    "capture_id",
                    id,
                    "epoch",
                    epoch,
                    "sample_id",
                    SAMPLE_IDS[i],
                    "width",
                    paint.measureText(SAMPLES[i]),
                    "bounds_left",
                    bounds.left,
                    "bounds_right",
                    bounds.right,
                    "bounds_top",
                    bounds.top,
                    "bounds_bottom",
                    bounds.bottom);
        }
    }

    @Override
    public void onActivityPaused(Activity value) {
        if (activity.get() == value) clearActivity();
    }

    @Override
    public void onActivityStopped(Activity value) {
        if (activity.get() == value) clearActivity();
    }

    @Override
    public void onActivityDestroyed(Activity value) {
        if (activity.get() == value) clearActivity();
    }

    @Override
    public void onActivityCreated(Activity value, Bundle state) {}

    @Override
    public void onActivityStarted(Activity value) {}

    @Override
    public void onActivitySaveInstanceState(Activity value, Bundle state) {}
}
