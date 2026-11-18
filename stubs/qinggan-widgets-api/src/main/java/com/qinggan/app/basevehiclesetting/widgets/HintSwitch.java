package com.qinggan.app.basevehiclesetting.widgets;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.RelativeLayout;

import com.qinggan.canbus.VehicleState;

/**
 * Compile-only API surface resolved from the host VehicleSetting process at runtime.
 *
 * Confirmed OEM ABI (VehicleSetting-61ad44db4672, 6.0.3):
 *   public HintSwitch(Context)
 *   public void setHintContent(String)
 *   public void setChecked(boolean)
 *   public void setEnabled(boolean)
 *   public void setMarginTop(int)
 *   public void setOnValue(int) / setOffValue(int)
 *   public void setControlVehicle(VehicleState)
 *   public void setSwitchClickListener(HintSwitchClickListener)
 */
public class HintSwitch extends RelativeLayout {
    public HintSwitch(Context context) {
        super(context);
    }

    public HintSwitch(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    public HintSwitch(Context context, AttributeSet attributeSet, int i) {
        super(context, attributeSet, i);
    }

    public void setHintContent(String str) {}

    public void setEnabled(boolean z) {}

    public void setChecked(boolean z) {}

    public VehicleState getControlVehicle() {
        return null;
    }

    public void setControlVehicle(VehicleState vehicleState) {}

    public void setMarginTop(int i) {}

    public int getOnValue() {
        return 0;
    }

    public void setOnValue(int i) {}

    public int getOffValue() {
        return 0;
    }

    public void setOffValue(int i) {}

    public void setSwitchClickListener(HintSwitchClickListener hintSwitchClickListener) {}
}
