package ru.voboost.ui.qinggan;

import android.content.Context;

/** Retained OEM fixed-table/editor geometry; Settings content widths use each rendered option paint. */
final class RadioGeometry {
    static final int GROUP_WIDTH_DP = 677;
    static final int GROUP_HEIGHT_DP = 70;
    static final int GROUP_PADDING_HORIZONTAL_DP = 16;

    private RadioGeometry() {}

    /** Fixed mode: slider/item width in px for N equal options. */
    static int fixedItemWidth(Context context, int optionCount) {
        float contentDp = GROUP_WIDTH_DP - 2 * GROUP_PADDING_HORIZONTAL_DP;
        return Resource.dp(context, Math.round(contentDp / optionCount));
    }

    /** Group LayoutParams width in px for the fixed mode. */
    static int fixedGroupWidth(Context context) {
        return Resource.dp(context, GROUP_WIDTH_DP);
    }

    /** Group LayoutParams height in px. */
    static int groupHeight(Context context) {
        return Resource.dp(context, GROUP_HEIGHT_DP);
    }

    /**
     * Historical equal-item sizing oracle. The Settings renderer does not use this helper.
     */
    static int contentItemWidth(float widestLabelPx) {
        return Math.max(120, Math.round(widestLabelPx) + 2 * 26);
    }
}
