package com.qinggan.app.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.qinggan.mainlauncher.navigation.NavigationBar;

/** Exact launcher-model seams used by navbar and lowered-dock agents. */
public class LauncherModel extends BroadcastReceiver {
    private NavigationBar mMainScreenNavigationBar;
    private NavigationBar mSecondScreenNavigationBar;

    public void initNavigationBar() {}

    public void doScreenLift(int type) {}

    public void updateMainNavigationBar(String packageName, String activityName, boolean visible) {}

    public void updateSecondNavigationBar(
            String packageName, String activityName, boolean visible) {}

    @Override
    public void onReceive(Context context, Intent intent) {}
}
