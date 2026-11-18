package com.qinggan.launcher.navigation;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;

/** Exact split-family main-view fields consumed by the lowered-dock adapter. */
public class NavigationBarMain {
    private final int mScreenId = 0;
    private final View mScreenDownView;
    private final View mScreenDownRadioGroup;
    private final RadioButton mScreenUpHomeView;
    private final RadioButton mScreenUpItemView1;
    private final RadioButton mScreenUpItemView2;
    private final RadioButton mScreenUpItemView3;
    private final RadioButton mScreenUpItemView4;
    private final RadioButton mScreenUpAllAppView;

    public NavigationBarMain(Context context) {
        FrameLayout down = new FrameLayout(context);
        mScreenDownView = down;
        mScreenDownRadioGroup = new LinearLayout(context);
        down.addView(mScreenDownRadioGroup);
        mScreenUpHomeView = button(context);
        mScreenUpItemView1 = button(context);
        mScreenUpItemView2 = button(context);
        mScreenUpItemView3 = button(context);
        mScreenUpItemView4 = button(context);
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
