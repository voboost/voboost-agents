package com.qinggan.app.launcher.homecard;

import android.content.Context;
import android.view.View;
import com.qinggan.launcher.base.bean.AppBean;
import com.qinggan.launcher.base.utils.AppLauncher;

/** Complete exact quick-access click surface. */
public final class HomeAppCardView {
    private final Context context;

    public HomeAppCardView(Context context) {
        this.context = context;
    }

    public void onAppClick(View view, AppBean bean, int screenId) {
        if (bean != null && bean.getPackageName() != null) {
            AppLauncher.startApp(
                    context,
                    context.getPackageManager().getLaunchIntentForPackage(bean.getPackageName()),
                    screenId);
        }
    }
}
