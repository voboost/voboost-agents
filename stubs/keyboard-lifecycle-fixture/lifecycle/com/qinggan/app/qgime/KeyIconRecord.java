package com.qinggan.app.qgime;

import android.graphics.drawable.Drawable;

/**
 * Stage-062 (059b) DEX-derived holder for {@link SkbTemplate}
 * {@code mKeyIconRecords}: the per-keyCode default icon pair
 * (addDefaultKeyIcons(I, Drawable, Drawable) — artifacts-task-062).
 */
public class KeyIconRecord {
    public int keyCode;
    public Drawable keyIcon;
    public Drawable keyIconPopup;

    public KeyIconRecord() {}
}
