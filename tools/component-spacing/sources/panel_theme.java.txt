package ru.voboost.components.panel;

import android.graphics.Color;

import ru.voboost.components.theme.Theme;

/**
 * Theme constants for the Panel component.
 *
 * <p>Panel is designed as an INVISIBLE container — all visual styling
 * (background, border) is handled by child Section components. Therefore, the
 * visual constants CORNER_RADIUS, PADDING, ELEVATION and BORDER_WIDTH are 0,
 * and every background/border color is TRANSPARENT by design.
 *
 * <p>Panel is NOT a scrolling container: vertical scrolling is provided by the
 * surrounding ScreenView in Screen. Panel only stacks Section children.
 *
 * <p>Beyond the zeroed visual constants, Panel defines nonzero layout
 * constants used by compact mode and the optional background image:
 * IMAGE_WIDTH, IMAGE_MARGIN_RIGHT, COMPACT_TOP_MARGIN, PADDING_BOTTOM.
 *
 * <p>Contains constants for:
 * <ul>
 *   <li>Visual dimensions (CORNER_RADIUS/PADDING/ELEVATION/BORDER_WIDTH = 0) and
 *       nonzero layout constants (image width/margin, compact top margin, bottom padding)</li>
 *   <li>Colors for each theme variant (all TRANSPARENT by design)</li>
 * </ul>
 */
public final class PanelTheme {

    private PanelTheme() {
        // Prevent instantiation
    }

    // ============================================================
    // DIMENSIONS (all values in PIXELS)
    // ============================================================

    /** Corner radius for the panel */
    public static final int CORNER_RADIUS = 0;

    /** Padding inside the panel */
    public static final int PADDING = 0;

    /** Shadow elevation */
    public static final int ELEVATION = 0;

    /** Border width */
    public static final int BORDER_WIDTH = 0;

    /** Background image width (px) */
    public static final int IMAGE_WIDTH = 800;

    /** Background image right margin (negative = extends beyond edge) */
    public static final int IMAGE_MARGIN_RIGHT = -30;

    /** Top margin (px) applied to the Panel itself when compact mode is enabled */
    public static final int COMPACT_TOP_MARGIN = 50;

    /** Bottom padding inside the Panel (px) — space after the last section */
    public static final int PADDING_BOTTOM = 25;

    // ============================================================
    // COLORS - FREE LIGHT THEME
    // ============================================================

    /** Background color for the panel - Free Light */
    public static final int FREE_LIGHT_BACKGROUND = Color.TRANSPARENT;

    /** Border color for the panel - Free Light */
    public static final int FREE_LIGHT_BORDER = Color.TRANSPARENT;

    // ============================================================
    // COLORS - FREE DARK THEME
    // ============================================================

    /** Background color for the panel - Free Dark */
    public static final int FREE_DARK_BACKGROUND = Color.TRANSPARENT;

    /** Border color for the panel - Free Dark */
    public static final int FREE_DARK_BORDER = Color.TRANSPARENT;

    // ============================================================
    // COLORS - DREAMER LIGHT THEME
    // ============================================================

    /** Background color for the panel - Dreamer Light */
    public static final int DREAMER_LIGHT_BACKGROUND = Color.TRANSPARENT;

    /** Border color for the panel - Dreamer Light */
    public static final int DREAMER_LIGHT_BORDER = Color.TRANSPARENT;

    // ============================================================
    // COLORS - DREAMER DARK THEME
    // ============================================================

    /** Background color for the panel - Dreamer Dark */
    public static final int DREAMER_DARK_BACKGROUND = Color.TRANSPARENT;

    /** Border color for the panel - Dreamer Dark */
    public static final int DREAMER_DARK_BORDER = Color.TRANSPARENT;

    // ============================================================
    // COLOR GETTERS
    // ============================================================

    /**
     * Returns the background color for the specified theme.
     *
     * @param theme the current theme
     * @return the background color
     */
    public static int getBackground(Theme theme) {
        switch (theme) {
            case FREE_LIGHT:
                return FREE_LIGHT_BACKGROUND;
            case FREE_DARK:
                return FREE_DARK_BACKGROUND;
            case DREAMER_LIGHT:
                return DREAMER_LIGHT_BACKGROUND;
            case DREAMER_DARK:
                return DREAMER_DARK_BACKGROUND;
        }
        // All enum cases are covered above - this should never be reached
        throw new IllegalArgumentException("Unknown theme: " + theme);
    }

    /**
     * Returns the border color for the specified theme.
     *
     * @param theme the current theme
     * @return the border color
     */
    public static int getBorder(Theme theme) {
        switch (theme) {
            case FREE_LIGHT:
                return FREE_LIGHT_BORDER;
            case FREE_DARK:
                return FREE_DARK_BORDER;
            case DREAMER_LIGHT:
                return DREAMER_LIGHT_BORDER;
            case DREAMER_DARK:
                return DREAMER_DARK_BORDER;
        }
        // All enum cases are covered above - this should never be reached
        throw new IllegalArgumentException("Unknown theme: " + theme);
    }
}
