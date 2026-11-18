package com.qinggan.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;

/**
 * Runtime-test double with the OEM FQCN and ABI (host
 * Settings process at runtime). The real manager resolves the active skin
 * (normal/sport/golden); this double returns neutral defaults so the
 * production skin lookups stay no-ops offline. Test-only.
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3).
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3):
 * The manager resolves the active skin (normal/sport/golden) from the OEM
 * skin packages; ids must be resolved at runtime by resource NAME because
 * numeric ids are unstable across builds.
 */
public class SkinResourceManager {
    private static SkinResourceManager instance;

    public static synchronized SkinResourceManager getInstance(Context context) {
        if (instance == null) {
            instance = new SkinResourceManager();
        }
        return instance;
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
