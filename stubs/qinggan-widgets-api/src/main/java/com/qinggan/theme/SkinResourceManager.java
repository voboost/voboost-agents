package com.qinggan.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;

/**
 * Compile-only API surface resolved from the host Settings process at runtime.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3):
 *   public static synchronized SkinResourceManager getInstance(Context)
 *   public int getColor(int)
 *   public Drawable getDrawable(int)
 *   public int getDimensionPixelOffset(int)
 *   public float getDimension(int)
 *   public boolean getBoolean(int)
 *
 * The manager resolves the active skin (normal/sport/golden) from the OEM
 * skin packages; ids must be resolved at runtime by resource NAME because
 * numeric ids are unstable across builds.
 */
public class SkinResourceManager {
    public static synchronized SkinResourceManager getInstance(Context context) {
        return null;
    }

    public int getColor(int i) {
        return 0;
    }

    public Drawable getDrawable(int i) {
        return null;
    }

    public ColorStateList convertToColorStateList(Resources resources, int i) {
        return null;
    }

    public int getDimensionPixelOffset(int i) {
        return 0;
    }

    public float getDimension(int i) {
        return 0f;
    }

    public boolean getBoolean(int i) {
        return false;
    }
}
