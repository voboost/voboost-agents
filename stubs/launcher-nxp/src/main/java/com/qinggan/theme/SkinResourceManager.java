package com.qinggan.theme;

import android.content.Context;
import android.graphics.drawable.Drawable;

/** Exact retained NXP native theme drawable seam. */
public final class SkinResourceManager {
    private final Context context;
    private SkinResourceManager(Context context) { this.context = context; }
    public static SkinResourceManager getInstance(Context context) { return new SkinResourceManager(context); }
    public int getColor(int resource) { return context.getColor(resource); }
    public Drawable getDrawable(int resource) { return context.getResources().getDrawable(resource); }
}
