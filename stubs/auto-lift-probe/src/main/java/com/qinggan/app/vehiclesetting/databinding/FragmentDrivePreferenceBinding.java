package com.qinggan.app.vehiclesetting.databinding;

import android.view.View;

import com.qinggan.app.basevehiclesetting.widgets.HintSwitch;
import com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceConfigs;
import com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceData;
import com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceFragment;

public class FragmentDrivePreferenceBinding {
    public View fragmentAutoScreenModule;
    public HintSwitch fragmentAutoScreenSwitch;
    public View root;
    public DrivePreferenceFragment fragment;

    public View getRoot() {
        return root;
    }

    public DrivePreferenceFragment getFragment() {
        return fragment;
    }

    public DrivePreferenceConfigs getConfigs() {
        return null;
    }

    public DrivePreferenceData getDriveData() {
        return null;
    }
}
