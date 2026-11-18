package com.qinggan.app.vehiclesetting.databinding;

import com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceData;

/** Data-binding facade the Outing editor capability walks before the mode read. */
public class FragmentDrivePreferenceBinding {

    private final DrivePreferenceData driveData;

    public FragmentDrivePreferenceBinding(DrivePreferenceData driveData) {
        this.driveData = driveData;
    }

    /** Real OEM seam: the bound drive-preference row. */
    public DrivePreferenceData getDriveData() {
        System.out.println("[FragmentDrivePreferenceBinding] getDriveData");
        return driveData;
    }
}
