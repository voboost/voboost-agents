package com.qinggan.theme;

import android.content.Context;
import android.graphics.drawable.Drawable;

/** Exact retained getInstance/getDrawable theme seam; overrides model a current native theme. */
public final class SkinResourceManager {
    public static int labelColorReads;
    public static Integer labelColorOverride;
    public static Drawable musicOverride;
    public static String unavailableResource;
    public static boolean returnNull;
    public static boolean fatal;
    public static Drawable frameOverride;
    private final Context context;

    private SkinResourceManager(Context context) {
        this.context = context;
    }

    public static SkinResourceManager getInstance(Context context) {
        return new SkinResourceManager(context);
    }

    public int getColor(int resource) {
        labelColorReads++;
        if (labelColorOverride != null
                && "bubble_text_color"
                        .equals(context.getResources().getResourceEntryName(resource)))
            return labelColorOverride;
        return context.getResources().getColor(resource);
    }

    public Drawable getDrawable(int resource) {
        if (context.getResources().getResourceEntryName(resource).equals(unavailableResource)) {
            if (fatal) throw new VirtualMachineError("native-resource-fatal") {};
            if (returnNull) return null;
            throw new IllegalStateException("native-resource-unavailable");
        }
        if (musicOverride != null
                && "all_app_music".equals(context.getResources().getResourceEntryName(resource))) {
            return musicOverride;
        }
        if (frameOverride != null
                && "folder_hotseat".equals(context.getResources().getResourceEntryName(resource))) {
            return frameOverride;
        }
        return context.getResources().getDrawable(resource);
    }
}
