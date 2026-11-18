package com.qinggan.app.basevehiclesetting.widgets;

import android.view.View;

import com.qinggan.canbus.VehicleState;

public final class HintSwitch extends View {
    private HintSwitchClickListener switchClickListener;

    public HintSwitch() {
        super(null);
    }

    public void setSwitchClickListener(HintSwitchClickListener listener) {
        switchClickListener = listener;
    }

    public void setChecked(boolean value) {}

    public VehicleState getControlVehicle() {
        return null;
    }

    public int getOnValue() {
        return 1;
    }

    public int getOffValue() {
        return 2;
    }
}
