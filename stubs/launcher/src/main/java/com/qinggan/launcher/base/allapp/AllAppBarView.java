package com.qinggan.launcher.base.allapp;

import android.content.Context;
import android.view.View;
import com.qinggan.launcher.base.bean.AppBean;
import com.qinggan.launcher.base.utils.AppLauncher;

/** Base launcher click surface carrying the exact current screen id. */
public class AllAppBarView extends View {
    private int mScreenId;
    private java.util.List<AppBean> mAppBeans;
    private java.util.List<Object> quickAppItems;
    private com.qinggan.launcher.base.adapter.AllAppAdapter mAllAppAdapter;

    private void initApps(int screenId) {
        mScreenId = screenId;
        mAppBeans = AllAppDataManager.getAllApps(screenId);
    }

    public void mountForTest(int screenId) {
        initApps(screenId);
        mAllAppAdapter = new com.qinggan.launcher.base.adapter.AllAppAdapter(mAppBeans);
    }

    public com.qinggan.launcher.base.adapter.AllAppAdapter mountedAdapter() { return mAllAppAdapter; }

    public void onAppReload() {
        initApps(mScreenId);
        if (mAllAppAdapter != null) mAllAppAdapter.notifyDataSetChanged();
    }

    public AllAppBarView(Context context) {
        super(context);
    }

    public void onClick(View view) {
        Object tag = view.getTag();
        if (tag instanceof AppBean) {
            AppBean bean = (AppBean) tag;
            if (bean.getPackageName() != null) {
                AppLauncher.startApp(
                        getContext(),
                        getContext().getPackageManager().getLaunchIntentForPackage(bean.getPackageName()),
                        mScreenId);
            }
        }
    }
}
