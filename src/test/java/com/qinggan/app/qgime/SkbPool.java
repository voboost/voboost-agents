package com.qinggan.app.qgime;

import java.util.Vector;

/** Test-only mirror of the OEM keyboard pool singleton. */
public class SkbPool {
    private static final SkbPool INSTANCE = new SkbPool();
    private final Vector<SoftKeyboard> mSoftKeyboards = new Vector<>();
    private int resets;

    public static SkbPool getInstance() {
        return INSTANCE;
    }

    public void resetCachedSkb() {
        resets++;
    }

    public int resetsFixture() {
        return resets;
    }

    public SoftKeyboard getSoftKeyboard(
            int xmlId, int cacheId, int width, int height, android.content.Context context) {
        return null;
    }

    public SkbTemplate getSkbTemplate(int id, android.content.Context context) {
        return new SkbTemplate();
    }

    Vector<SoftKeyboard> softKeyboardsFixture() {
        return mSoftKeyboards;
    }
}
