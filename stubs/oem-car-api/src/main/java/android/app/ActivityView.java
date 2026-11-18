package android.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.ViewGroup;

/**
 * Compile-only Android 11 hidden-API fixture.
 *
 * <p>The target implementation is supplied by {@code framework.jar}. This source must never be
 * packaged in the agents DEX.
 */
public class ActivityView extends ViewGroup {
    public ActivityView(Context context) {
        super(context);
    }

    public abstract static class StateCallback {
        public abstract void onActivityViewReady(ActivityView view);

        public abstract void onActivityViewDestroyed(ActivityView view);

        public void onTaskCreated(int taskId, ComponentName componentName) {}

        public void onTaskMovedToFront(int taskId) {}

        public void onTaskRemovalStarted(int taskId) {}
    }

    public void setCallback(StateCallback callback) {}

    public void startActivity(Intent intent) {}

    public void release() {}

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {}
}
