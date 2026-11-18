package com.qinggan.canbus;

/** Exact constructible listener token retained by the OEM manager. */
public class CanBusListener {
    public CanBusListener() {}

    /**
     * OEM power callback: OFF=0 and ON=2, independent of MCU ACC values.
     */
    public void onAccStateChanged(int value) {}

    /** Drive-mode change push shape shared by the ui97 feedback listeners. */
    public void onVehicleStateChanged(VehicleState state, int status) {}
}
