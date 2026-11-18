package com.qinggan.app.qgime;

import android.graphics.drawable.Drawable;

/**
 * Stage-062 (059b) DEX-verified {@code com.qinggan.app.qgime.SoftKey}
 * (artifacts-task-062/dexdump-d-SoftKey-a09.txt): the exact origin field
 * surface (mLeftF/mTopF/mRightF/mBottomF F, mLeft/mTop/mRight/mBottom I,
 * mKeyCode I, mKeyLabel String, mKeyIcon/mKeyIconPopup Drawable,
 * mKeyType SoftKeyType, mKeyMask I, mPopupSkbId I) and the member surface
 * the loader and the contracts bind. Change-case semantics (changeCase(Z)
 * shifts the label's letter case via the origin case table) are carried as a
 * declared minimal translation: labels outside a single letter are kept
 * unchanged — the origin upper/lower mapping for non-letters is NOT claimed.
 */
public class SoftKey {
    protected float mLeftF;
    protected float mTopF;
    protected float mRightF;
    protected float mBottomF;
    protected int mLeft;
    protected int mTop;
    protected int mRight;
    protected int mBottom;
    protected int mKeyCode;
    protected String mKeyLabel;
    protected Drawable mKeyIcon;
    protected Drawable mKeyIconPopup;
    protected SoftKeyType mKeyType;
    protected int mKeyMask;
    protected int mPopupSkbId;

    public SoftKey() {}

    /** Copy-constructor surface the template default-key flow relies on. */
    protected SoftKey(SoftKey other) {
        this.mLeftF = other.mLeftF;
        this.mTopF = other.mTopF;
        this.mRightF = other.mRightF;
        this.mBottomF = other.mBottomF;
        this.mLeft = other.mLeft;
        this.mTop = other.mTop;
        this.mRight = other.mRight;
        this.mBottom = other.mBottom;
        this.mKeyCode = other.mKeyCode;
        this.mKeyLabel = other.mKeyLabel;
        this.mKeyIcon = other.mKeyIcon;
        this.mKeyIconPopup = other.mKeyIconPopup;
        this.mKeyType = other.mKeyType;
        this.mKeyMask = other.mKeyMask;
        this.mPopupSkbId = other.mPopupSkbId;
    }

    public void setKeyAttribute(int keyCode, String label, boolean isRepeatable,
            boolean isToggleable) {
        this.mKeyCode = keyCode;
        this.mKeyLabel = label;
    }

    public void setKeyDimensions(float leftF, float topF, float widthF, float heightF) {
        this.mLeftF = leftF;
        this.mTopF = topF;
        this.mRightF = leftF + widthF;
        this.mBottomF = topF + heightF;
    }

    public void setKeyType(SoftKeyType keyType, Drawable icon, Drawable iconPopup) {
        this.mKeyType = keyType;
        this.mKeyIcon = icon;
        this.mKeyIconPopup = iconPopup;
    }

    public void setKeyMargins(float xMargin, float yMargin) {
        this.mLeftF += xMargin;
        this.mTopF += yMargin;
        this.mRightF -= xMargin;
        this.mBottomF -= yMargin;
    }

    public void setPopupSkbId(int popupSkbId) {
        this.mPopupSkbId = popupSkbId;
    }

    public void setSkbCoreSize(int skbCoreWidth, int skbCoreHeight) {
        this.mLeft = Math.round(mLeftF * skbCoreWidth);
        this.mTop = Math.round(mTopF * skbCoreHeight);
        this.mRight = Math.round(mRightF * skbCoreWidth);
        this.mBottom = Math.round(mBottomF * skbCoreHeight);
    }

    public int getKeyCode() {
        return mKeyCode;
    }

    /**
     * Declared minimal translation of the origin {@code isUserDefKey()Z}
     * (remediation 2026-10-04 R15): the OEM user-defined mode keys carry
     * negative codes (the language -2 / symbol -3 / voice -10 entries of the
     * retained template XML and the retained switchModeForUserKey dispatch),
     * so the slice classifies exactly the negative codes. The origin
     * key-type table behind the predicate is not carried.
     */
    public boolean isUserDefKey() {
        return mKeyCode < 0;
    }

    /** Test/inspection seam for the carried icon state (declared additive). */
    public Drawable getKeyIcon() {
        return mKeyIcon;
    }

    public String getKeyLabel() {
        return mKeyLabel;
    }

    /**
     * Declared minimal translation of the origin change case: a single
     * letter label flips its case; anything else is unchanged.
     */
    public void changeCase(boolean upperCase) {
        if (mKeyLabel == null || mKeyLabel.length() != 1) {
            return;
        }
        char ch = mKeyLabel.charAt(0);
        mKeyLabel = String.valueOf(
                upperCase ? Character.toUpperCase(ch) : Character.toLowerCase(ch));
    }
}
