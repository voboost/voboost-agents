package com.qinggan.app.basevehiclesetting;

import com.qinggan.app.vehiclesetting.databinding.FragmentDrivePreferenceBinding;

public final class CacheBinding {
    public static FragmentDrivePreferenceBinding binding;

    public static FragmentDrivePreferenceBinding getBinding(String key) {
        return "DrivePreferenceFragment".equals(key) ? binding : null;
    }
}
