package com.qinggan.app.basevehiclesetting.widgets;

import com.qinggan.canbus.VehicleState;

/**
 * Compile-only API surface resolved from the host VehicleSetting process at runtime.
 *
 * Confirmed OEM ABI (VehicleSetting-61ad44db4672, 6.0.3):
 *   void onCommonSwitchClick(VehicleState, int)
 */
public interface CommonSwitchClickListener {
    void onCommonSwitchClick(VehicleState vehicleState, int i);
}
