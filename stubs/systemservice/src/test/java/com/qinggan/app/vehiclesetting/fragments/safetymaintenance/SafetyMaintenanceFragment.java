package com.qinggan.app.vehiclesetting.fragments.safetymaintenance;

import com.qinggan.canbus.VehicleState;

/** Exact original A9/A11 UI endpoint shape; originalCalls detects unsuppressed handling. */
public final class SafetyMaintenanceFragment {
    public int originalCalls;

    public void onHintSwitchClick(VehicleState state, int value) {
        originalCalls++;
    }
}
