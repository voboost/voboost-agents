package com.qinggan.app.launcher.homecard;

import android.view.View;
import com.qinggan.launcher.base.bean.AppBean;

/** Deliberately wrong static modifier proves partial optional families fail closed. */
public final class HomeAppCardView {
    private HomeAppCardView() {}

    public static void onAppClick(View view, AppBean bean, int screenId) {}
}
