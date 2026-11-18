package com.qinggan.QGMskin.manager.loader;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.util.Log;
import java.lang.reflect.Array;

/** Test-only retained Free A9 Settings OEM color converter method extract. */
public final class QGMSkinManager {
    private static final String TAG = "QGMSkinManager";
    private static final QGMSkinManager INSTANCE = new QGMSkinManager();
    public Context context;
    public Resources mResources;
    public String skinPackageName;
    public boolean defaultSkin;

    public static QGMSkinManager getInstance() {
        return INSTANCE;
    }

    public boolean isDefaultSkin() {
        return defaultSkin;
    }

    public ColorStateList convertToColorStateList(int i) {
        boolean z = (this.mResources == null || isDefaultSkin()) ? false : true;
        String resourceEntryName = this.context.getResources().getResourceEntryName(i);
        if (z) {
            int identifier = this.mResources.getIdentifier(resourceEntryName, "color", this.skinPackageName);
            if (identifier == 0) {
                try {
                    return this.context.getResources().getColorStateList(i);
                } catch (Resources.NotFoundException e) {
                    Log.e(TAG, "convertToColorStateList resName = " + resourceEntryName + " NotFoundException : " + e.getMessage());
                }
            } else {
                try {
                    return this.mResources.getColorStateList(identifier);
                } catch (Resources.NotFoundException e2) {
                    Log.w(TAG, "convertToColorStateList resName = " + resourceEntryName + " NotFoundException :" + e2.getMessage());
                }
            }
        } else {
            try {
                return this.context.getResources().getColorStateList(i);
            } catch (Resources.NotFoundException e3) {
                Log.w(TAG, "convertToColorStateList resName = " + resourceEntryName + " NotFoundException :" + e3.getMessage());
            }
        }
        return new ColorStateList((int[][]) Array.newInstance((Class<?>) int.class, 1, 1), new int[]{this.context.getResources().getColor(i)});
    }

}
