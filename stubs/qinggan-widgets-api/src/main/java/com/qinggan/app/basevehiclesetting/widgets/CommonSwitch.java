package com.qinggan.app.basevehiclesetting.widgets;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.RelativeLayout;

import com.qinggan.canbus.VehicleState;

/**
 * Compile-only API surface resolved from the host VehicleSetting process at runtime.
 *
 * Confirmed OEM ABI (VehicleSetting-61ad44db4672, 6.0.3):
 *   public CommonSwitch(Context)
 *   public void setChecked(boolean)
 *   public void setEnabled(boolean)
 *   public void setControlVehicle(VehicleState)  — control-bound: click dispatch
 *     requires a control vehicle plus on/off values
 *   public void setOnValue(int) / setOffValue(int)
 *   public void setSwitchClickListener(CommonSwitchClickListener)
 */
public class CommonSwitch extends RelativeLayout {
    public CommonSwitch(Context context) {
        super(context);
    }

    public CommonSwitch(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    public CommonSwitch(Context context, AttributeSet attributeSet, int i) {
        super(context, attributeSet, i);
    }

    public void setChecked(boolean z) {}

    public VehicleState getControlVehicle() {
        return null;
    }

    public void setControlVehicle(VehicleState vehicleState) {}

    public int getOnValue() {
        return 0;
    }

    public void setOnValue(int i) {}

    public int getOffValue() {
        return 0;
    }

    public void setOffValue(int i) {}

    @Override
    public void setEnabled(boolean z) {}

    public void setSwitchClickListener(CommonSwitchClickListener commonSwitchClickListener) {}
}
