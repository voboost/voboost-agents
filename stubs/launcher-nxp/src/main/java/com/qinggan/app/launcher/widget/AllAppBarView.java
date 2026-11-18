package com.qinggan.app.launcher.widget;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import com.qinggan.app.launcher.bean.AppBean;
import com.qinggan.app.launcher.utils.AppLauncher;
import java.util.ArrayList;
import java.util.List;

/** NXP all-app bar carrying its own beans, preferences and screen id. */
public class AllAppBarView extends View {
    private final List<AppBean> mAppBeans = new ArrayList<>();
    private SharedPreferences mPreferences;
    private int mScreenId;

    public AllAppBarView(Context context) {
        super(context);
    }

    public void initApps(int screenId) {
        mScreenId = screenId;
    }

    public void reLoad(int screenId) {
        mScreenId = screenId;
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

    public void setPreferences(SharedPreferences preferences) {
        this.mPreferences = preferences;
    }

    public List<AppBean> appBeans() {
        return mAppBeans;
    }
}
