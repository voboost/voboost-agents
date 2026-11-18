package com.qinggan.app.launcher.allapp;

import android.content.Context;
import android.view.View;
import com.qinggan.app.launcher.bean.AppBean;
import com.qinggan.app.launcher.utils.AppLauncher;

/** NXP click surface with one exact current screen id. */
public class AllAppBar extends View {
    public int mScreenId;

    public AllAppBar(Context context) {
        super(context);
    }

    public void onClick(View view) {
        Object tag = view.getTag();
        if (tag instanceof AppBean) {
            AppBean bean = (AppBean) tag;
            if (bean.getPackageName() != null) {
                AppLauncher.startActivity(
                        getContext(),
                        getContext()
                                .getPackageManager()
                                .getLaunchIntentForPackage(bean.getPackageName()),
                        mScreenId);
            }
        }
    }
}
