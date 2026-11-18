package com.qinggan.theme;
import android.content.Context;
import android.content.res.Resources;
/** Retained themed Resources readiness seam. */
public final class SportSkinPackageManager {
    public static boolean loaded=true;
    public Resources mSportResources;
    private SportSkinPackageManager(Context context) { mSportResources=loaded?context.getResources():null; }
    public static SportSkinPackageManager getInstance(Context context) { return new SportSkinPackageManager(context); }
}
