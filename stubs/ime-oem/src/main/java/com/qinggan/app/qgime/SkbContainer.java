package com.qinggan.app.qgime;

import android.content.Context;

/**
 * Stage-062 (059b) DECLARED SHELL for the origin UI-heavy
 * {@code com.qinggan.app.qgime.SkbContainer} (an 1759-line ViewFlipper
 * subclass with balloons, gestures and popup keyboards —
 * artifacts-task-062/dexdump-d-SkbContainer-a09.txt), extended by the
 * remediation 2026-10-04 (R15) branch-limited dispatch transfer: the
 * production keyboard-ru chain response-after → updateInputMode →
 * updateSkbLayout → SkbPool must be drivable on the host without manual pool
 * invocation.
 *
 * <p><b>Carried by the R15 transfer (retained A09 DEX, updateInputMode
 * 13d32c and updateSkbLayout 13d534):</b></p>
 * <ul>
 *   <li>{@link #updateInputMode()} — the layout reload guard DEX
 *       00bc..00d1: resolve {@code switcher.getSkbLayout()}, bail on -1,
 *       reload through {@link #updateSkbLayout()} only when the cached
 *       {@code mSkbLayout}/{@code mInputMode} pair differs from the
 *       switcher state; the production hook consult (SkbContainerUpdateHookAdapter)
 *       sits in front exactly like LSPlant on the device.</li>
 *   <li>{@link #updateSkbLayout()} — the QWERTY case DEX 00df..00f3 +
 *       01c3..01c5: one {@code SkbPool.getSoftKeyboard(xml, xml, width,
 *       height, context)} and the resolved keyboard becomes the visible one
 *       (recorded on the declared {@code mMajorView.setSoftKeyboard} seam).
 *       Every other layout branch (symbol/number/phone/handwrite/smiley/
 *       ivoka/plate) and the whole ViewFlipper/balloon/candidate UI pipeline
 *       stay declared omissions and fail CLOSED.</li>
 * </ul>
 *
 * <p>NOT the origin field surface: the switcher/context/skb-height wiring is
 * a declared test adaptation (the origin View resolves them in its
 * constructor against the real environment). The visible-keyboard record is
 * the declared test observable for the origin {@code mMajorView} assignment;
 * no rendering is claimed.</p>
 */
public class SkbContainer {

    /** DEX 0081 constant: the fixed slice screen width used for pool loads. */
    public static final int SLICE_SCREEN_WIDTH = 1920;

    /**
     * Declared test adaptation of {@code mEnvironment.getHeightForCandidates}:
     * the Environment collaborator is not carried, so the slice uses the same
     * fixed keyboard height the committed chain tests have always loaded with.
     */
    public static final int SLICE_SKB_HEIGHT = 240;

    /** Origin ABI field (DEX field@0e22 mSkbLayout). */
    private int mSkbLayout;

    /** Origin ABI field (DEX field@0e15 mInputMode). */
    private int mInputMode;

    /** Origin ABI field (DEX field@0e16 mInputModeSwitcher) — attached by tests. */
    private InputModeSwitcher mInputModeSwitcher;

    /** Declared test adaptation of the origin context field (DEX field@0e11). */
    private Context mContext;

    /**
     * Declared test observable for the origin DEX 01c3..01c5
     * {@code mMajorView.setSoftKeyboard(v1)} assignment — the keyboard the
     * last {@link #updateSkbLayout()} resolved from the pool. No rendering.
     */
    private SoftKeyboard mVisibleKeyboard;

    /** Origin accessor (DEX method@1976) — declared shell: no real Display. */
    public android.view.Display getDisplay() {
        return null;
    }

    /** Origin inherited View.isShown — declared shell: never attached. */
    public boolean isShown() {
        return false;
    }

    /** Origin accessor — declared shell: no popups are carried. */
    public void dismissPopups() {
        throw new UnsupportedOperationException(
                "oem-skb-container-unsupported: dismissPopups UI pipeline "
                        + "not carried by the 059b shell");
    }

    /**
     * Declared test wiring for the slice: the origin constructor resolves the
     * switcher/context against the real environment; the slice takes them
     * explicitly so the dispatch transfer can run on the host.
     */
    public void attachEnvironment(InputModeSwitcher switcher, Context context) {
        this.mInputModeSwitcher = switcher;
        this.mContext = context;
    }

    /** Declared test observable: the keyboard the last layout update made visible. */
    public SoftKeyboard getVisibleSoftKeyboard() {
        return mVisibleKeyboard;
    }

    public int getInputMode() {
        return mInputMode;
    }

    /**
     * Branch-limited DEX translation of the origin member
     * {@code SkbContainer.updateInputMode()V} (DEX 13d32c): the production
     * hook consult, then the carried layout reload guard; the handwrite /
     * number height branches, the candidate-window tail and the toggle-state
     * invalidate of the origin body are declared omissions.
     */
    public void updateInputMode() {
        SkbContainerUpdateHookAdapter.Outcome hooked =
                SkbContainerUpdateHookAdapter.interceptDispatch(this);
        if (hooked.throwable != null) {
            throw new IllegalStateException(
                    "oem-skb-container-hook-dispatch-failed", hooked.throwable);
        }
        if (hooked.dispatched) {
            return;
        }
        updateInputModeStock();
    }

    void updateInputModeStock() {
        if (mInputModeSwitcher == null) {
            throw new UnsupportedOperationException(
                    "oem-skb-container-unsupported: switcher not attached — the declared "
                            + "test wiring (attachEnvironment) is required for the dispatch");
        }
        int layout = mInputModeSwitcher.getSkbLayout();
        if (layout == -1) {
            return;
        }
        if (mSkbLayout != layout || mInputMode != mInputModeSwitcher.getInputMode()) {
            mSkbLayout = layout;
            mInputMode = mInputModeSwitcher.getInputMode();
            updateSkbLayout();
        }
    }

    /**
     * Branch-limited DEX translation of the origin PRIVATE member
     * {@code SkbContainer.updateSkbLayout()V} (DEX 13d534), QWERTY case only:
     * one pool load for the cached layout and the visible-keyboard assignment.
     * The production contract binds this member by name/descriptor; the
     * public widening is the slice's declared deviation.
     */
    public void updateSkbLayout() {
        if (mContext == null) {
            throw new UnsupportedOperationException(
                    "oem-skb-container-unsupported: context not attached — the declared "
                            + "test wiring (attachEnvironment) is required for the dispatch");
        }
        if (mSkbLayout != R.xml.skb_qwerty) {
            throw new UnsupportedOperationException(
                    "oem-skb-container-unsupported: layout " + mSkbLayout
                            + " branch not carried by the 059b shell");
        }
        SoftKeyboard keyboard =
                SkbPool.getInstance()
                        .getSoftKeyboard(
                                mSkbLayout, mSkbLayout, SLICE_SCREEN_WIDTH, SLICE_SKB_HEIGHT,
                                mContext);
        mVisibleKeyboard = keyboard;
    }
}
