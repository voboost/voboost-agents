package com.qinggan.app.basevehiclesetting.widgets;

import com.qinggan.canbus.VehicleState;

/**
 * Compile-only API surface resolved from the host VehicleSetting process at runtime.
 *
 * Confirmed OEM ABI (VehicleSetting-61ad44db4672, 6.0.3):
 *   default void onHintInfoBookClick(VehicleState)
 *   void onHintSwitchClick(VehicleState, int)
 */
public interface HintSwitchClickListener {
    default void onHintInfoBookClick(VehicleState vehicleState) {
    }

    void onHintSwitchClick(VehicleState vehicleState, int i);
}
