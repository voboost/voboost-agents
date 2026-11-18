package com.qinggan.app.qgime;

import android.graphics.drawable.Drawable;

/**
 * Stage-062 (059b) DEX-verified {@code com.qinggan.app.qgime.SoftKeyType}
 * (artifacts-task-062/dexdump-d-SoftKeyType-a09.txt): KEYTYPE_ID_NORMAL_KEY
 * PUBLIC STATIC FINAL, and the PUBLIC fields mColor/mColorBalloon/mColorHl
 * (int), mKeyBg/mKeyHlBg (Drawable), mKeyTypeId (int). Created by
 * SkbTemplate.createKeyType(I, Drawable, Drawable) — no behavior claimed.
 */
public class SoftKeyType {
    public static final int KEYTYPE_ID_NORMAL_KEY = 0;

    public int mColor;
    public int mColorBalloon;
    public int mColorHl;
    public Drawable mKeyBg;
    public Drawable mKeyHlBg;
    public int mKeyTypeId;

    SoftKeyType(int id, Drawable bg, Drawable hlBg) {
        this.mKeyTypeId = id;
        this.mKeyBg = bg;
        this.mKeyHlBg = hlBg;
    }
}
