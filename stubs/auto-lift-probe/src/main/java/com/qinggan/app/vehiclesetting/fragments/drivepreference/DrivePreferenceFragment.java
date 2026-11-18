package com.qinggan.app.vehiclesetting.fragments.drivepreference;

import android.view.View;

import com.qinggan.app.basevehiclesetting.widgets.HintSwitchClickListener;
import com.qinggan.app.vehiclesetting.databinding.FragmentDrivePreferenceBinding;
import com.qinggan.canbus.CanBusManager;
import com.qinggan.canbus.VehicleState;

public final class DrivePreferenceFragment implements HintSwitchClickListener {
    private FragmentDrivePreferenceBinding binding;
    private CanBusManager canBusManager;
    public boolean resumed = true;
    public boolean hidden;
    public View view;

    public boolean isResumed() {
        return resumed;
    }

    public boolean isHidden() {
        return hidden;
    }

    public View getView() {
        return view;
    }

    public void onResume() {}

    protected void clearFragmentData() {}

    @Override
    public void onHintSwitchClick(VehicleState state, int value) {}
}
