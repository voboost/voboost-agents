package com.qinggan.theme;

/** Test-only mirror of the OEM theme manager probed by the keyboard contracts. */
public class ThemeManager {
    public static final String DEFAULT_THEME_TITLE2 = "simple";

    private static ThemeManager instance;

    private String currentThemeTitle = DEFAULT_THEME_TITLE2;

    public static ThemeManager getInstance(android.content.Context context) {
        if (instance == null) instance = new ThemeManager();
        return instance;
    }

    public String getCurrentThemeTitle() {
        return currentThemeTitle;
    }
}
