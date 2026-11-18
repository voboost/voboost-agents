package com.qinggan.theme;

import android.content.Context;

/**
 * Stage-062 (059b) DECLARED MINIMAL face of
 * {@code com.qinggan.theme.ThemeManager} (the skb loader calls
 * getInstance(context).getCurrentThemeTitle() inside loadSkbTemplate —
 * artifacts-task-062/dexdump-d-XmlKeyboardLoader-a09.txt 1416b8). The three
 * origin PUBLIC STATIC FINAL constants are carried verbatim
 * ("default"/"simple"/"golden"); the slice theme is PINNED to
 * DEFAULT_THEME_TITLE2 ("simple") so loadSkbTemplate takes the simple
 * branch. The real theme store/settings pipeline is NOT carried.
 */
public class ThemeManager {
    public static final String DEFAULT_THEME_TITLE = "default";
    public static final String DEFAULT_THEME_TITLE2 = "simple";
    public static final String DEFAULT_THEME_TITLE3 = "golden";

    private static ThemeManager sInstance;

    private String mCurrentThemeTitle = DEFAULT_THEME_TITLE2;

    private ThemeManager() {}

    public static ThemeManager getInstance(Context context) {
        if (sInstance == null) {
            sInstance = new ThemeManager();
        }
        return sInstance;
    }

    public String getCurrentThemeTitle() {
        return mCurrentThemeTitle;
    }
}
