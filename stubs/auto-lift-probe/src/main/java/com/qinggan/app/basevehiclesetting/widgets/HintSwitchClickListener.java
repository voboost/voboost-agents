package com.qinggan.app.basevehiclesetting.widgets;

import com.qinggan.canbus.VehicleState;

public interface HintSwitchClickListener {
    void onHintSwitchClick(VehicleState state, int value);

    default void onHintInfoBookClick(VehicleState state) {}
}
