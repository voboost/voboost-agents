package com.qinggan.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;

/** Test-only skin seam. Scalar/selector colors follow pinned Free09 OEM authority;
 * slider ColorDrawables remain sentinel stand-ins for the OEM bitmap resources. */
public class SkinResourceManager {
    public static boolean enabled;
    public static boolean light;
    private static final SkinResourceManager INSTANCE = new SkinResourceManager();
    public static synchronized SkinResourceManager getInstance(Context context) {
        return enabled ? INSTANCE : null;
    }
    private static String name(int id) {
        return org.robolectric.RuntimeEnvironment.getApplication().getResources().getResourceEntryName(id);
    }
    public int getColor(int id) {
        String name = name(id);
        if ("theme_title".equals(name)) return light ? 0xff2d3442 : 0xffffffff;
        if ("theme_80_title".equals(name)) return light ? 0x802d3442 : 0x80ffffff;
        if ("btn_text_common_selector".equals(name)) return light ? 0xff2d3442 : 0xffffffff;
        throw new AssertionError("Unexpected skin color: " + name);
    }
    public Drawable getDrawable(int id) {
        String name = name(id);
        if ("fragment_setting_module_bg".equals(name)) return new ColorDrawable(light ? 0xffffffff : 0xff373f4a);
        if ("radio_group_height_70_bg".equals(name)) return new ColorDrawable(light ? 0xffffffff : 0xff373f4a);
        if ("radio_button_height_70_checked".equals(name) || "radio_button_height_checked".equals(name)) return new ColorDrawable(light ? 0xff79bbfd : 0xff2781dd);
        if ("btn_common_selector".equals(name)) {
            android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
            states.addState(new int[] {android.R.attr.state_pressed}, new ColorDrawable(light ? 0x80ffffff : 0x80373f4a));
            states.addState(new int[] {}, new ColorDrawable(light ? 0xffffffff : 0xff373f4a));
            return states;
        }
        throw new AssertionError("Unexpected skin drawable: " + name);
    }
    public ColorStateList convertToColorStateList(Resources resources, int id) {
        String name = resources.getResourceEntryName(id);
        if ("radio_button_text_color_selector".equals(name)) return new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}},
                new int[] {0xffffffff, light ? 0xff2d3442 : 0xffcacaca});
        throw new AssertionError("Unexpected skin selector: " + name);
    }
    public int getDimensionPixelOffset(int id) { return 0; }
    public float getDimension(int id) { return 0; }
    public boolean getBoolean(int id) { return false; }
}
