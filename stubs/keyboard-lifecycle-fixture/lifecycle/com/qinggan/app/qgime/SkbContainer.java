package com.qinggan.app.qgime;

/**
 * Stage-062 (059b) DECLARED SHELL for the origin UI-heavy
 * {@code com.qinggan.app.qgime.SkbContainer} (an 1759-line ViewFlipper
 * subclass with balloons, gestures and popup keyboards —
 * artifacts-task-062/dexdump-d-SkbContainer-a09.txt). The contracts bind
 * ONLY updateInputMode()/updateSkbLayout() on it; both are carried as
 * fail-closed shells so the origin ABI resolves, with the real UI behavior
 * explicitly NOT claimed. NOT the origin field surface.
 */
public class SkbContainer {

    private int mInputMode;

    public int getInputMode() {
        return mInputMode;
    }

    /**
     * Origin accessor (DEX method@1976) — declared shell: no real Display
     * is attached in the slice, so this always returns null and the origin
     * getCurrentDisplayId null-guard takes the fallback branch.
     */
    public android.view.Display getDisplay() {
        return null;
    }

    /**
     * Origin inherited View.isShown — declared shell: the slice never
     * attaches the container to a window, so this returns false and the
     * origin requestHideSelf popup branch is skipped.
     */
    public boolean isShown() {
        return false;
    }

    /** Origin accessor — declared shell: no popups are carried. */
    public void dismissPopups() {
        throw new UnsupportedOperationException(
                "oem-skb-container-unsupported: dismissPopups UI pipeline "
                        + "not carried by the 059b shell");
    }

    public void updateInputMode() {
        throw new UnsupportedOperationException(
                "oem-skb-container-unsupported: updateInputMode UI pipeline "
                        + "not carried by the 059b shell");
    }

    public void updateSkbLayout() {
        throw new UnsupportedOperationException(
                "oem-skb-container-unsupported: updateSkbLayout UI pipeline "
                        + "not carried by the 059b shell");
    }
}
