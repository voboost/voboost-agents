package com.qinggan.launcher.base.utils;

import android.content.Context;
import android.content.Intent;

/** Exact screen-aware OEM package launch seam. */
public final class AppLauncher {
    public static Intent lastIntent;
    public static int lastScreenId = -1;

    private AppLauncher() {}

    public static void startApp(Context context, Intent intent, int screenId) {
        lastIntent = intent;
        lastScreenId = screenId;
    }
}
