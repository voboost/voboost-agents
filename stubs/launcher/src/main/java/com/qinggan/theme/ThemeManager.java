package com.qinggan.theme;
import android.content.Context;
/** Retained default-theme readiness seam for the prewarm fixture. */
public final class ThemeManager {
    public static String title="default";
    public static boolean failTitle;
    public static int titleReads;
    private static final ThemeManager INSTANCE = new ThemeManager();
    public static ThemeManager getInstance(Context context) { return INSTANCE; }
    public String getCurrentThemeTitle() {
        titleReads++;
        if (failTitle) throw new IllegalStateException("theme-provider-unavailable-after-preparation");
        return title;
    }
}
