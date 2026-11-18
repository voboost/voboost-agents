package com.qinggan.theme;
import android.content.Context;
import android.content.res.Resources;
/** Retained themed Resources readiness seam. */
public final class SkinPackageManager {
    public static boolean loaded=true;
    public Resources mResources;
    private SkinPackageManager(Context context) { mResources=loaded?context.getResources():null; }
    public static SkinPackageManager getInstance(Context context) { return new SkinPackageManager(context); }
}
