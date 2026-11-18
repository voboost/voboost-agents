package com.qinggan.canbus;

public final class CanBusManager {
    public int feedback = 1;
    public VehicleState state;
    public int value;
    public int writes;
    public int result;

    public int getVehicleState(VehicleState state) {
        return state == DFVehicleState.SCREEN_AUTO_LIFT_CTRL ? feedback : 0;
    }

    public int setVehicleState(VehicleState state, int value) {
        this.state = state;
        this.value = value;
        writes++;
        return result;
    }
}
