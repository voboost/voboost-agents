package com.qinggan.app.launcher.activity;

import android.app.Activity;

import com.qinggan.app.launcher.fragment.HomeCardFragment;

/** Exact reflected HOME fragment ownership seam from the live A9 Launcher. */
public class MainActivity extends Activity {
    private HomeCardFragment mHomeCardFragment;

    @Override
    protected void onResume() {
        super.onResume();
    }
}
