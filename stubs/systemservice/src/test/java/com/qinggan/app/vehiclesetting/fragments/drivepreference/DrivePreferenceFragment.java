package com.qinggan.app.vehiclesetting.fragments.drivepreference;

import com.qinggan.canbus.VehicleState;

/** Test-only input method boundary; no UI or invented vehicle feedback. */
public final class DrivePreferenceFragment {
    public Runnable originalAction;
    public int originalCalls;
    public void onHintSwitchClick(VehicleState state, int value) {
        originalCalls++;
        if (originalAction != null) originalAction.run();
    }
}
