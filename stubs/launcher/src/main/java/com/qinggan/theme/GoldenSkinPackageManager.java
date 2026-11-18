package com.qinggan.theme;
import android.content.Context;
import android.content.res.Resources;
/** Retained themed Resources readiness seam. */
public final class GoldenSkinPackageManager {
    public static boolean loaded=true;
    public Resources mGoldenResources;
    private GoldenSkinPackageManager(Context context) { mGoldenResources=loaded?context.getResources():null; }
    public static GoldenSkinPackageManager getInstance(Context context) { return new GoldenSkinPackageManager(context); }
}
