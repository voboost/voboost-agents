package com.qinggan.mainlauncher.navigation;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;

/** Exact field and method surface consumed by the lowered-dock source agent. */
public class NavigationBar {
    private final int mScreenId;
    private final View mScreenDownView;
    private final View mScreenDownRadioGroup;
    private final RadioButton mScreenUpHomeView;
    private final RadioButton mScreenUpItemView1;
    private final RadioButton mScreenUpItemView2;
    private final RadioButton mScreenUpItemView4;
    private final RadioButton mScreenUpAllAppView;
    private final View mScreenUpTemperatureContentView;

    public NavigationBar(Context context, int screenId) {
        mScreenId = screenId;
        FrameLayout down = new FrameLayout(context);
        mScreenDownView = down;
        mScreenDownRadioGroup = new LinearLayout(context);
        down.addView(mScreenDownRadioGroup);
        mScreenUpHomeView = button(context);
        mScreenUpItemView1 = button(context);
        mScreenUpItemView2 = button(context);
        mScreenUpTemperatureContentView = button(context);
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

    public void doScreenLift(int type) {
        mScreenDownView.setVisibility(type == 1 || type == 3 ? View.VISIBLE : View.GONE);
    }

    public void updateSelectedApp(String packageName, String activityName) {}

    public void updateTheme() {}

    public void dismiss() {}

    public void release() {}
}
