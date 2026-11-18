package com.qinggan.app.qgime;

/** Test-only mirror of the OEM soft key. */
public class SoftKey {
    private int mKeyCode;

    public int getKeyCode() {
        return mKeyCode;
    }

    public void changeCase(boolean upper) {}

    public void setKeyAttribute(int code, String label, boolean repeat, boolean balloon) {}

    public void setPopupSkbId(int id) {}

    public void setKeyType(
            SoftKeyType keyType,
            android.graphics.drawable.Drawable icon,
            android.graphics.drawable.Drawable iconPopup) {}

    public void setKeyDimensions(float a, float b, float c, float d) {}

    public void setSkbCoreSize(int width, int height) {}

    void keyCodeFixture(int code) {
        this.mKeyCode = code;
    }
}
