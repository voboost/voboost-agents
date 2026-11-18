package com.qinggan.app.qgime;

/** Test-only mirror of the OEM keyboard template. */
public class SkbTemplate {
    public SoftKey getDefaultKey(int id) {
        return null;
    }

    public SoftKeyType getKeyType(int id) {
        return new SoftKeyType();
    }

    public android.graphics.drawable.Drawable getDefaultKeyIcon(int keyCode) {
        return null;
    }

    public android.graphics.drawable.Drawable getDefaultKeyIconPopup(int keyCode) {
        return null;
    }
}
