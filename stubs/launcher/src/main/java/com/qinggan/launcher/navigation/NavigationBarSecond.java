package com.qinggan.launcher.navigation;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;

/** Exact split-family passenger-view fields consumed by the lowered-dock adapter. */
public class NavigationBarSecond {
    private final int mScreenId = 1;
    private final View mScreenDownView;
    private final View mScreenDownRadioGroup;
    private final RadioButton mScreenUpHomeView;
    private final RadioButton mScreenUpAirView;
    private final RadioButton mScreenUpSeatView;
    private final RadioButton mScreenUpAllAppView;

    public NavigationBarSecond(Context context) {
        FrameLayout down = new FrameLayout(context);
        mScreenDownView = down;
        mScreenDownRadioGroup = new LinearLayout(context);
        down.addView(mScreenDownRadioGroup);
        mScreenUpHomeView = button(context);
        mScreenUpAirView = button(context);
        mScreenUpSeatView = button(context);
        mScreenUpAllAppView = button(context);
        initScreenDownViews();
    }

    private static RadioButton button(Context context) {
        RadioButton button = new RadioButton(context);
        button.setBackgroundColor(0xff555555);
        return button;
    }

    private void initScreenDownViews() {}
}
