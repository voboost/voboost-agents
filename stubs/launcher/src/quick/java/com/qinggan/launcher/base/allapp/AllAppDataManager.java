package com.qinggan.launcher.base.allapp;

import android.content.SharedPreferences;
import com.qinggan.launcher.base.bean.AppBean;
import com.qinggan.launcher.base.manager.AccountManager;
import com.qinggan.launcher.base.utils.AppUtils;
import java.util.ArrayList;
import java.util.List;

/** Exact A11-style manager family with a complete selected-app manager surface. */
public final class AllAppDataManager {
    private static final AllAppDataManager INSTANCE = new AllAppDataManager();

    private List<AppBean> mMainAllApps = new ArrayList<>();
    private List<AppBean> mSecondAllApps = new ArrayList<>();
    private List<AppBean> mSelectedAllApps = new ArrayList<>();
    private SharedPreferences mPreferences;

    private AllAppDataManager() {
        loadData();
    }

    private synchronized void loadData() {
        mPreferences = AccountManager.getAccountSharedPreferences();
        if (mPreferences == null) return;
        readOrder(0, "all_apps");
        readOrder(1, "second_all_apps");
    }

    private synchronized void loadSelectedAppData() {
        mSelectedAllApps = new ArrayList<AppBean>(mSelectedAllApps);
    }

    public static void reload() {
        INSTANCE.loadData();
    }

    public static int getAllAppsCalls;

    public static List<AppBean> getAllApps(int screenId) {
        getAllAppsCalls++;
        return screenId == 0 ? INSTANCE.mMainAllApps : INSTANCE.mSecondAllApps;
    }

    public static int swapCalls;

    public static void swapApp(int screenId, int from, int to) {
        swapCalls++;
        List<AppBean> apps = screenId == 0 ? INSTANCE.mMainAllApps : INSTANCE.mSecondAllApps;
        apps.add(to, apps.remove(from));
        StringBuilder order = new StringBuilder();
        for (AppBean app : apps) {
            if (order.length() > 0) order.append(',');
            order.append(app.getSubType());
        }
        INSTANCE.mPreferences.edit()
                .putString(screenId == 0 ? "all_apps" : "second_all_apps", order.toString())
                .commit();
    }

    private void readOrder(int screenId, String key) {
        String order = mPreferences.getString(key, null);
        if (order == null || order.isEmpty()) return;
        List<AppBean> apps = screenId == 0 ? mMainAllApps : mSecondAllApps;
        apps.clear();
        for (String token : order.split(",")) {
            AppBean bean = AppUtils.generateApp(token, screenId);
            if (bean != null) apps.add(bean);
        }
    }

    public static List<AppBean> getSelectedApps() {
        return INSTANCE.mSelectedAllApps;
    }

    public static void updateSelectedApps(List<AppBean> apps) {
        INSTANCE.mSelectedAllApps = apps;
    }
}
