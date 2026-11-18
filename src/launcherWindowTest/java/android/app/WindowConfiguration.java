package android.app;

import android.graphics.Rect;

public class WindowConfiguration {
    private Rect bounds = new Rect(), appBounds = new Rect();

    public Rect getBounds() {
        return bounds;
    }

    public Rect getAppBounds() {
        return appBounds;
    }

    public void setBounds(Rect r) {
        bounds = r == null ? new Rect() : new Rect(r);
    }

    public void setAppBounds(Rect r) {
        appBounds = r == null ? null : new Rect(r);
    }
}
