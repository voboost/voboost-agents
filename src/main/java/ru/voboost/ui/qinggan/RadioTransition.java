package ru.voboost.ui.qinggan;

import java.lang.reflect.Field;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.ViewTreeObserver;
import android.widget.RadioGroup;

import com.pateo.material.widgets.QGRadioGroup;

import ru.voboost.agents.AgentDiagnostics;

/** Bounded observational trace of real window draw traversals; never drives the animator. */
final class RadioTransition
        implements ViewTreeObserver.OnDrawListener, android.view.View.OnAttachStateChangeListener {
    private static long sequence;
    private final QGRadioGroup group;
    private final String key;
    private final String value;
    private final long id = ++sequence;
    private final long clicked = SystemClock.uptimeMillis();
    private final Field distance;
    private final Field animation;
    private final Field target;
    private final float initial;
    private final int identity;
    private int frames;
    private long requested = -1;
    private long applied = -1;
    private String language = "unknown";
    private boolean closed;

    private RadioTransition(QGRadioGroup group, String key, String value)
            throws ReflectiveOperationException {
        this.group = group;
        this.key = key;
        this.value = value;
        identity = System.identityHashCode(group);
        distance = QGRadioGroup.class.getDeclaredField("startDistance");
        animation = QGRadioGroup.class.getDeclaredField("valueAnimator");
        target = QGRadioGroup.class.getDeclaredField("lastDistance");
        if (distance.getType() != float.class || animation.getType() != ValueAnimator.class)
            throw new IllegalStateException("oem-radio-trace-capability-missing");
        distance.setAccessible(true);
        animation.setAccessible(true);
        target.setAccessible(true);
        initial = distance.getFloat(group);
    }

    static RadioTransition begin(RadioGroup view, String key, String value) {
        if (!(view instanceof QGRadioGroup) || !("language".equals(key) || "startup".equals(key)))
            return null;
        try {
            final RadioTransition trace = new RadioTransition((QGRadioGroup) view, key, value);
            view.getViewTreeObserver().addOnDrawListener(trace);
            view.addOnAttachStateChangeListener(trace);
            view.postDelayed(
                    new Runnable() {
                        @Override
                        public void run() {
                            trace.close("bounded-end");
                        }
                    },
                    2000L);
            return trace;
        } catch (ReflectiveOperationException | IllegalStateException failure) {
            AgentDiagnostics.info(
                    "settings",
                    "radio.trace",
                    "unavailable",
                    "key",
                    key,
                    "reason",
                    failure.getClass().getSimpleName());
            return null;
        }
    }

    static void requested(RadioTransition trace, String language, String selected) {
        if (trace == null
                || trace.closed
                || !trace.value.equals(selected)
                || ("language".equals(trace.key) && !trace.value.equals(language))) return;
        if (trace.requested < 0) trace.requested = SystemClock.uptimeMillis();
        trace.language = language;
    }

    static void applied(RadioTransition trace) {
        if (trace != null && !trace.closed && trace.requested >= 0 && trace.applied < 0)
            trace.applied = SystemClock.uptimeMillis();
    }

    @Override
    public void onDraw() {
        if (closed) return;
        if (++frames > 120) {
            close("frame-bound");
            return;
        }
        try {
            ValueAnimator animator = (ValueAnimator) animation.get(group);
            Rect visible = new Rect();
            boolean eligible =
                    group.isAttachedToWindow()
                            && group.isShown()
                            && group.hasWindowFocus()
                            && group.getGlobalVisibleRect(visible)
                            && visible.width() >= group.getWidth()
                            && visible.height() >= group.getHeight();
            // onDraw is delivered by the real window traversal. The OEM onDraw uses this exact
            // float to translate the selected drawable; isRunning alone is never acceptance.
            AgentDiagnostics.info(
                    "settings",
                    "radio.frame",
                    "observed",
                    "id",
                    id,
                    "key",
                    key,
                    "value",
                    value,
                    "group",
                    identity,
                    "frame",
                    frames,
                    "ms",
                    SystemClock.uptimeMillis() - clicked,
                    "initial",
                    initial,
                    "position",
                    distance.getFloat(group),
                    "visible",
                    eligible,
                    "duration",
                    animator == null ? -1 : animator.getDuration(),
                    "target",
                    target.getInt(group),
                    "caption",
                    applied >= 0);
            // Flush while the original surface and diagnostics pipe still exist. None may
            // retire both before the resource bound; completion still requires a real visible
            // target draw after confirmed captions, not just the animator end callback.
            if (eligible
                    && applied >= 0
                    && animator != null
                    && !animator.isRunning()
                    && Math.abs(distance.getFloat(group) - target.getInt(group)) <= .01f)
                close("drawn-end");
        } catch (IllegalAccessException failure) {
            close("unavailable");
        }
    }

    @Override
    public void onViewAttachedToWindow(android.view.View view) {}

    @Override
    public void onViewDetachedFromWindow(android.view.View view) {
        close("detached");
    }

    private void observeAuthority() {
        ru.voboost.agents.AgentProfile profile = ru.voboost.agents.AgentProfileState.latest();
        try {
            org.json.JSONObject identity = new org.json.JSONObject(profile.snapshotIdentity());
            AgentDiagnostics.info(
                    "settings",
                    "radio.authority",
                    "observed",
                    "id",
                    id,
                    "pid",
                    Integer.toString(android.os.Process.myPid()),
                    "documentGeneration",
                    Long.toString(profile.desiredRevision()),
                    "generationId",
                    identity.getString("generationId"),
                    "catalogSha256",
                    identity.getString("catalogSha256"));
        } catch (org.json.JSONException | NullPointerException failure) {
            AgentDiagnostics.info("settings", "radio.authority", "unavailable", "id", id);
        }
    }

    private void close(String outcome) {
        if (closed) return;
        closed = true;
        group.removeOnAttachStateChangeListener(this);
        // Removing an OnDrawListener during onDraw is forbidden by ViewTreeObserver.
        group.post(
                new Runnable() {
                    @Override
                    public void run() {
                        if (group.getViewTreeObserver().isAlive())
                            group.getViewTreeObserver().removeOnDrawListener(RadioTransition.this);
                    }
                });
        observeAuthority();
        AgentDiagnostics.info(
                "settings",
                "radio.trace",
                outcome,
                "id",
                id,
                "key",
                key,
                "value",
                value,
                "group",
                identity,
                "frames",
                frames,
                "language",
                language,
                "requestMs",
                requested < 0 ? -1 : requested - clicked,
                "captionMs",
                applied < 0 ? -1 : applied - clicked,
                "attached",
                group.isAttachedToWindow());
    }
}
